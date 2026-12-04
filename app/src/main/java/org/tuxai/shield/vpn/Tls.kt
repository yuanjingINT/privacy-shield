package org.tuxai.shield.vpn

/**
 * 实验用：从 TCP 载荷里读 TLS ClientHello 的 SNI。
 *
 * 只解析握手第一段，不解密、不持有密钥——这正是「按域名断连」能成立的前提：
 * 明文 SNI 本来就在握手里，服务器名之外的内容一概不碰。
 */
object Tls {
    private const val RECORD_HANDSHAKE = 0x16
    private const val HANDSHAKE_CLIENT_HELLO = 0x01
    private const val EXT_SERVER_NAME = 0

    /** 载荷开头是不是一个 TLS 握手记录（可能是分片的，只判断前缀）。 */
    fun looksLikeHandshake(data: ByteArray, length: Int): Boolean =
        length >= 1 && (data[0].toInt() and 0xFF) == RECORD_HANDSHAKE

    /**
     * 解析 SNI。数据不完整（还没收完 ClientHello）返回 [Result.Incomplete]；
     * 不是 ClientHello 或没有 SNI 返回 [Result.NoSni]。
     */
    sealed interface Result {
        data class Sni(val name: String) : Result
        data object Incomplete : Result
        data object NoSni : Result
    }

    fun parseSni(data: ByteArray, length: Int): Result {
        if (length < 5) return Result.Incomplete
        if ((data[0].toInt() and 0xFF) != RECORD_HANDSHAKE) return Result.NoSni
        val recordLen = u16(data, 3)
        if (recordLen <= 0) return Result.NoSni
        if (length < 5 + recordLen) return Result.Incomplete

        var p = 5
        if (length < p + 4) return Result.Incomplete
        if ((data[p].toInt() and 0xFF) != HANDSHAKE_CLIENT_HELLO) return Result.NoSni
        val handshakeLen = u24(data, p + 1)
        if (handshakeLen <= 0) return Result.NoSni
        p += 4
        if (p + handshakeLen > length) return Result.Incomplete
        val end = p + handshakeLen

        // version(2) + random(32)
        p += 34
        if (p + 1 > end) return Result.Incomplete
        val sessionIdLen = data[p].toInt() and 0xFF
        p += 1 + sessionIdLen
        if (p + 2 > end) return Result.Incomplete
        val cipherLen = u16(data, p)
        p += 2 + cipherLen
        if (p + 1 > end) return Result.Incomplete
        val compLen = data[p].toInt() and 0xFF
        p += 1 + compLen
        if (p == end) return Result.NoSni
        if (p + 2 > end) return Result.Incomplete
        val extLen = u16(data, p)
        p += 2
        val extEnd = minOf(end, p + extLen)
        if (p + 2 > extEnd) return Result.NoSni

        while (p + 4 <= extEnd) {
            val type = u16(data, p)
            val len = u16(data, p + 2)
            p += 4
            if (p + len > extEnd) return Result.Incomplete
            if (type == EXT_SERVER_NAME) {
                if (len < 2) return Result.NoSni
                val name = parseServerName(data, p, len)
                return if (name != null) Result.Sni(name) else Result.NoSni
            }
            p += len
        }
        return Result.NoSni
    }

    private fun parseServerName(data: ByteArray, start: Int, len: Int): String? {
        val end = start + len
        var p = start
        if (p + 2 > end) return null
        val listLen = minOf(u16(data, p), end - (p + 2))
        p += 2
        val listEnd = p + listLen
        while (p + 3 <= listEnd) {
            val type = data[p].toInt() and 0xFF
            val nameLen = u16(data, p + 1)
            p += 3
            if (p + nameLen > listEnd) return null
            if (type == 0 && nameLen > 0) {
                return String(data, p, nameLen, Charsets.US_ASCII).lowercase()
            }
            p += nameLen
        }
        return null
    }

    private fun u16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun u24(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 16) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            (data[offset + 2].toInt() and 0xFF)
}
