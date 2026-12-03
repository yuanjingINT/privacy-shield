package org.tuxai.shield.vpn

/**
 * 只处理 IPv4/UDP：解析 tun 里读到的包，并构造交换源/目的后的应答包。
 */
object Ipv4 {
    data class UdpPacket(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val payloadOffset: Int,
        val payloadLength: Int,
        val raw: ByteArray,
        val rawLength: Int,
    )

    fun parseUdp(packet: ByteArray, length: Int): UdpPacket? {
        if (length < 28) return null
        if (packet[0].toInt() and 0xF0 != 0x40) return null
        val headerLength = (packet[0].toInt() and 0x0F) * 4
        if (headerLength < 20 || length < headerLength + 8) return null
        if (packet[9].toInt() and 0xFF != 17) return null
        if (u16(packet, 6) and 0x3FFF != 0) return null // 分片不在本服务处理范围
        val totalLength = u16(packet, 2)
        if (totalLength < headerLength + 8 || totalLength > length) return null
        val udpLength = u16(packet, headerLength + 4)
        val payloadLength = udpLength - 8
        if (payloadLength <= 0 || headerLength + 8 + payloadLength > totalLength) return null
        val copy = packet.copyOf(totalLength)
        return UdpPacket(
            srcIp = copy.copyOfRange(12, 16),
            dstIp = copy.copyOfRange(16, 20),
            srcPort = u16(copy, headerLength),
            dstPort = u16(copy, headerLength + 2),
            payloadOffset = headerLength + 8,
            payloadLength = payloadLength,
            raw = copy,
            rawLength = totalLength,
        )
    }

    fun buildResponse(request: UdpPacket, payload: ByteArray): ByteArray {
        val total = 20 + 8 + payload.size
        val out = ByteArray(total)
        out[0] = 0x45
        putU16(out, 2, total)
        putU16(out, 4, u16(request.raw, 4))
        putU16(out, 6, 0x4000)
        out[8] = 64
        out[9] = 17
        System.arraycopy(request.dstIp, 0, out, 12, 4)
        System.arraycopy(request.srcIp, 0, out, 16, 4)
        putU16(out, 10, 0)
        putU16(out, 10, checksum(out, 0, 20))
        putU16(out, 20, request.dstPort)
        putU16(out, 22, request.srcPort)
        putU16(out, 24, 8 + payload.size)
        putU16(out, 26, 0) // IPv4 下 UDP 校验 0 表示不校验
        System.arraycopy(payload, 0, out, 28, payload.size)
        return out
    }

    fun checksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0
        var index = offset
        val end = offset + length
        while (index + 1 < end) {
            sum += ((data[index].toInt() and 0xFF) shl 8) or (data[index + 1].toInt() and 0xFF)
            index += 2
        }
        if (index < end) sum += (data[index].toInt() and 0xFF) shl 8
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv() and 0xFFFF
    }

    private fun u16(buffer: ByteArray, offset: Int): Int =
        ((buffer[offset].toInt() and 0xFF) shl 8) or (buffer[offset + 1].toInt() and 0xFF)

    private fun putU16(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = ((value shr 8) and 0xFF).toByte()
        buffer[offset + 1] = (value and 0xFF).toByte()
    }
}
