package com.openping.app

import com.openping.app.core.protocol.Ipv4UdpCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class Ipv4UdpCodecTest {
    @Test
    fun roundTripsIpv4UdpPacketAndChecksum() {
        val srcIp = byteArrayOf(10, 200.toByte(), 0, 2)
        val dstIp = byteArrayOf(3, 110.toByte(), 166.toByte(), 94)
        val payload = "hello-udp-game".toByteArray(Charsets.UTF_8)

        val raw = Ipv4UdpCodec.buildIpv4Udp(srcIp, dstIp, 54321, 9339, payload)
        assertEquals(0, Ipv4UdpCodec.computeChecksum(raw, 0, 20))

        val parsed = Ipv4UdpCodec.parseIpv4Udp(raw)
        assertNotNull(parsed)
        assertArrayEquals(srcIp, parsed!!.srcIp)
        assertArrayEquals(dstIp, parsed.dstIp)
        assertEquals(54321, parsed.srcPort)
        assertEquals(9339, parsed.dstPort)
        assertArrayEquals(payload, parsed.payload)
    }

    @Test
    fun roundTripsForwardEnvelope() {
        val dstIp = byteArrayOf(3, 110.toByte(), 166.toByte(), 94)
        val payload = byteArrayOf(1, 2, 3, 4)
        val encoded = Ipv4UdpCodec.encodeForwardEnvelope(dstIp, 25565, payload)
        val decoded = Ipv4UdpCodec.decodeForwardEnvelope(encoded)
        assertNotNull(decoded)
        assertArrayEquals(dstIp, decoded!!.dstIp)
        assertEquals(25565, decoded.dstPort)
        assertArrayEquals(payload, decoded.payload)
    }
}
