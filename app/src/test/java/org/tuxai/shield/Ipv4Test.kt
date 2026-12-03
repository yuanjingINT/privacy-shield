package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.tuxai.shield.vpn.Ipv4

class Ipv4Test {
    private fun udpDnsPacket(payload: ByteArray): ByteArray {
        val total = 28 + payload.size
        val packet = ByteArray(total)
        packet[0] = 0x45
        packet[2] = ((total shr 8) and 0xFF).toByte()
        packet[3] = (total and 0xFF).toByte()
        packet[6] = 0x40
        packet[8] = 64
        packet[9] = 17
        packet[12] = 10; packet[13] = 0; packet[14] = 0; packet[15] = 1
        packet[16] = 10; packet[17] = 0; packet[18] = 0; packet[19] = 2
        packet[20] = 0x9C.toByte(); packet[21] = 0x40 // 40000
        packet[22] = 0; packet[23] = 53
        val udpLength = 8 + payload.size
        packet[24] = ((udpLength shr 8) and 0xFF).toByte()
        packet[25] = (udpLength and 0xFF).toByte()
        System.arraycopy(payload, 0, packet, 28, payload.size)
        packet[10] = 0; packet[11] = 0
        val checksum = Ipv4.checksum(packet, 0, 20)
        packet[10] = ((checksum shr 8) and 0xFF).toByte()
        packet[11] = (checksum and 0xFF).toByte()
        return packet
    }

    @Test
    fun parsesDnsUdpPacket() {
        val payload = ByteArray(20) { it.toByte() }
        val parsed = Ipv4.parseUdp(udpDnsPacket(payload), 28 + payload.size)
        assertNotNull(parsed)
        assertEquals(40000, parsed!!.srcPort)
        assertEquals(53, parsed.dstPort)
        assertEquals(20, parsed.payloadLength)
    }

    @Test
    fun buildsSwappedResponseWithValidChecksum() {
        val payload = ByteArray(20) { it.toByte() }
        val packet = udpDnsPacket(payload)
        val parsed = Ipv4.parseUdp(packet, packet.size)!!
        val answer = ByteArray(12) { 0x11 }
        val response = Ipv4.buildResponse(parsed, answer)

        assertEquals(28 + answer.size, response.size)
        assertEquals(10, response[12].toInt())
        assertEquals(0, response[13].toInt())
        assertEquals(1, response[19].toInt())
        assertEquals(53, ((response[20].toInt() and 0xFF) shl 8) or (response[21].toInt() and 0xFF))
        assertEquals(40000, ((response[22].toInt() and 0xFF) shl 8) or (response[23].toInt() and 0xFF))
        assertEquals(0, Ipv4.checksum(response, 0, 20))
    }

    @Test
    fun ignoresNonUdpAndFragments() {
        val packet = udpDnsPacket(ByteArray(10))
        packet[9] = 6
        assertEquals(null, Ipv4.parseUdp(packet, packet.size))

        val fragmented = udpDnsPacket(ByteArray(10))
        fragmented[6] = 0x20
        assertEquals(null, Ipv4.parseUdp(fragmented, fragmented.size))
    }
}
