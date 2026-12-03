package org.tuxai.shield.vpn

/**
 * 极简 DNS 线格式处理：只支持标准单问题查询，够用来做拦截与转发。
 */
object DnsWire {
    const val TYPE_A = 1
    const val TYPE_AAAA = 28
    const val TYPE_OPT = 41

    data class Query(
        val id: Int,
        val name: String,
        val type: Int,
        val qclass: Int,
        val recursionDesired: Boolean,
        val question: ByteArray,
        /** 查询里 EDNS0 OPT 记录的 UDP 负载大小；null 表示没有 OPT。 */
        val optPayloadSize: Int?,
    )

    /** 构造一个标准单问题查询（自检用），带 RD 标志。 */
    fun buildQuery(name: String, type: Int = TYPE_A, id: Int = 0x4242): ByteArray {
        val labels = name.trimEnd('.').split('.').filter { it.isNotEmpty() }
        require(labels.isNotEmpty() && labels.all { it.length in 1..63 })
        val size = 12 + labels.sumOf { 1 + it.length } + 1 + 4
        val out = ByteArray(size)
        putU16(out, 0, id and 0xFFFF)
        putU16(out, 2, 0x0100)
        putU16(out, 4, 1)
        var cursor = 12
        labels.forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out[cursor++] = bytes.size.toByte()
            System.arraycopy(bytes, 0, out, cursor, bytes.size)
            cursor += bytes.size
        }
        out[cursor++] = 0
        putU16(out, cursor, type)
        cursor += 2
        putU16(out, cursor, 1)
        return out
    }

    fun parseQuery(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size): Query? {
        if (length < 12 || offset < 0 || offset + length > buffer.size) return null
        val end = offset + length
        val flags = u16(buffer, offset + 2)
        if (flags and 0x8000 != 0) return null
        val questionCount = u16(buffer, offset + 4)
        if (questionCount != 1) return null
        val additionalCount = u16(buffer, offset + 10)

        var cursor = offset + 12
        val name = StringBuilder()
        var labels = 0
        while (true) {
            if (cursor >= end) return null
            val labelLength = buffer[cursor].toInt() and 0xFF
            cursor += 1
            if (labelLength == 0) break
            if (labelLength and 0xC0 != 0) return null
            if (labelLength > 63 || cursor + labelLength > end) return null
            if (labels > 0) name.append('.')
            name.append(String(buffer, cursor, labelLength, Charsets.US_ASCII))
            cursor += labelLength
            if (++labels > 64) return null
        }
        if (labels == 0) return null
        if (cursor + 4 > end) return null
        val type = u16(buffer, cursor)
        val qclass = u16(buffer, cursor + 2)
        val questionEnd = cursor + 4
        val question = buffer.copyOfRange(offset + 12, questionEnd)

        var optPayloadSize: Int? = null
        var recordCursor = questionEnd
        var index = 0
        while (index < additionalCount && recordCursor < end) {
            var ownerGuard = 0
            while (recordCursor < end) {
                val length = buffer[recordCursor].toInt() and 0xFF
                if (length == 0) {
                    recordCursor += 1
                    break
                }
                if (length and 0xC0 == 0xC0) {
                    recordCursor += 2
                    break
                }
                recordCursor += 1 + length
                if (++ownerGuard > 64) break
            }
            if (recordCursor + 10 > end) break
            val recordType = u16(buffer, recordCursor)
            val dataLength = u16(buffer, recordCursor + 8)
            if (recordCursor + 10 + dataLength > end) break
            if (recordType == TYPE_OPT) {
                // class 字段在 OPT 里是请求方的 UDP 负载大小
                optPayloadSize = u16(buffer, recordCursor + 2)
                break
            }
            recordCursor += 10 + dataLength
            index += 1
        }

        return Query(
            id = u16(buffer, offset),
            name = name.toString(),
            type = type,
            qclass = qclass,
            recursionDesired = flags and 0x0100 != 0,
            question = question,
            optPayloadSize = optPayloadSize,
        )
    }

    /** 命中名单时的应答：A 返回 0.0.0.0，其它类型返回空 NOERROR。 */
    fun buildBlockedResponse(query: Query): ByteArray = when (query.type) {
        TYPE_A -> buildAnswer(query, byteArrayOf(0, 0, 0, 0))
        else -> buildEmpty(query, rcode = 0)
    }

    fun buildEmpty(query: Query, rcode: Int): ByteArray {
        val opt = optRecord(query)
        val header = ByteArray(12)
        putU16(header, 0, query.id)
        putU16(header, 2, responseFlags(query, rcode))
        putU16(header, 4, 1)
        putU16(header, 6, 0)
        putU16(header, 8, 0)
        putU16(header, 10, if (opt != null) 1 else 0)
        return concat(header, query.question, opt)
    }

    fun buildAnswer(query: Query, rdata: ByteArray, ttl: Int = 300): ByteArray {
        val opt = optRecord(query)
        val header = ByteArray(12)
        putU16(header, 0, query.id)
        putU16(header, 2, responseFlags(query, rcode = 0))
        putU16(header, 4, 1)
        putU16(header, 6, 1)
        putU16(header, 8, 0)
        putU16(header, 10, if (opt != null) 1 else 0)

        val record = ByteArray(12 + rdata.size)
        record[0] = 0xC0.toByte()
        record[1] = 0x0C
        putU16(record, 2, query.type)
        putU16(record, 4, 1)
        putU32(record, 6, ttl.toLong())
        putU16(record, 10, rdata.size)
        System.arraycopy(rdata, 0, record, 12, rdata.size)
        return concat(header, query.question, record, opt)
    }

    /** 上游应答与查询是否对得上（同 ID、QR=1）。 */
    fun isValidResponse(query: ByteArray, response: ByteArray): Boolean {
        if (query.size < 12 || response.size < 12) return false
        if (u16(query, 0) != u16(response, 0)) return false
        return u16(response, 2) and 0x8000 != 0
    }

    private fun responseFlags(query: Query, rcode: Int): Int {
        var flags = 0x8000 // QR
        if (query.recursionDesired) flags = flags or 0x0100
        flags = flags or 0x0080 // RA
        return flags or (rcode and 0x0F)
    }

    private fun optRecord(query: Query): ByteArray? {
        val payloadSize = query.optPayloadSize ?: return null
        val record = ByteArray(11)
        record[0] = 0
        putU16(record, 1, TYPE_OPT)
        // class 字段在 OPT 里是请求方的 UDP 负载大小，沿用查询里的值
        putU16(record, 3, payloadSize)
        // TTL（ext-rcode/version/flags）与 rdlen 均为 0
        return record
    }

    private fun concat(vararg parts: ByteArray?): ByteArray {
        var total = 0
        parts.forEach { if (it != null) total += it.size }
        val out = ByteArray(total)
        var offset = 0
        parts.forEach { part ->
            if (part != null) {
                System.arraycopy(part, 0, out, offset, part.size)
                offset += part.size
            }
        }
        return out
    }

    private fun u16(buffer: ByteArray, offset: Int): Int =
        ((buffer[offset].toInt() and 0xFF) shl 8) or (buffer[offset + 1].toInt() and 0xFF)

    private fun putU16(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = ((value shr 8) and 0xFF).toByte()
        buffer[offset + 1] = (value and 0xFF).toByte()
    }

    private fun putU32(buffer: ByteArray, offset: Int, value: Long) {
        buffer[offset] = ((value shr 24) and 0xFF).toByte()
        buffer[offset + 1] = ((value shr 16) and 0xFF).toByte()
        buffer[offset + 2] = ((value shr 8) and 0xFF).toByte()
        buffer[offset + 3] = (value and 0xFF).toByte()
    }
}
