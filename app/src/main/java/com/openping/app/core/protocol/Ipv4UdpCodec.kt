package com.openping.app.core.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure Kotlin IPv4 + UDP packet parser & builder (RFC 791 / RFC 768)
 * with MSG_DATA_FWD destination framing ([4B dstIPv4][2B dstPort][payload]).
 *
 * Strictly transparent: never inspects or alters game UDP payload bytes.
 */
object Ipv4UdpCodec {
    const val PROTO_UDP: Int = 17
    const val PROTO_TCP: Int = 6
    const val FWD_ADDR_SIZE: Int = 6
    const val MSG_DATA_FWD: Byte = 0x06

    data class UdpPacketView(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val payload: ByteArray
    )

    data class ForwardEnvelope(
        val dstIp: ByteArray,
        val dstPort: Int,
        val payload: ByteArray
    )

    fun parseIpv4Udp(packet: ByteArray, length: Int = packet.size): UdpPacketView? {
        if (length < 28) return null
        val versionIhl = packet[0].toInt() and 0xFF
        val version = versionIhl ushr 4
        if (version != 4) return null
        val ihlBytes = (versionIhl and 0x0F) * 4
        if (ihlBytes < 20 || length < ihlBytes + 8) return null
        val protocol = packet[9].toInt() and 0xFF
        if (protocol != PROTO_UDP) return null

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)
        val srcPort = ((packet[ihlBytes].toInt() and 0xFF) shl 8) or (packet[ihlBytes + 1].toInt() and 0xFF)
        val dstPort = ((packet[ihlBytes + 2].toInt() and 0xFF) shl 8) or (packet[ihlBytes + 3].toInt() and 0xFF)
        val udpLen = ((packet[ihlBytes + 4].toInt() and 0xFF) shl 8) or (packet[ihlBytes + 5].toInt() and 0xFF)
        if (udpLen < 8 || ihlBytes + udpLen > length) return null

        val payloadStart = ihlBytes + 8
        val payloadEnd = ihlBytes + udpLen
        return UdpPacketView(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            payload = packet.copyOfRange(payloadStart, payloadEnd)
        )
    }

    fun buildIpv4Udp(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        require(srcIp.size == 4 && dstIp.size == 4) { "IPv4 addresses must be 4 bytes" }
        val totalLen = 20 + 8 + payload.size
        val out = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)

        // IPv4 header
        buf.put(0x45.toByte()) // version 4, IHL 5 (20 bytes)
        buf.put(0x10.toByte()) // DSCP/TOS low-delay hint
        buf.putShort(totalLen.toShort())
        buf.putShort(0) // identification
        buf.putShort(0x4000.toShort()) // Don't Fragment
        buf.put(64.toByte()) // TTL
        buf.put(PROTO_UDP.toByte())
        buf.putShort(0) // checksum placeholder
        buf.put(srcIp)
        buf.put(dstIp)

        // Compute IPv4 header checksum
        val ipChecksum = computeChecksum(out, 0, 20)
        out[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        out[11] = (ipChecksum and 0xFF).toByte()

        // UDP header (checksum 0 is valid for IPv4 per RFC 768)
        val udpLen = 8 + payload.size
        buf.putShort((srcPort and 0xFFFF).toShort())
        buf.putShort((dstPort and 0xFFFF).toShort())
        buf.putShort((udpLen and 0xFFFF).toShort())
        buf.putShort(0) // optional UDP checksum in IPv4
        buf.put(payload)

        return out
    }

    fun encodeForwardEnvelope(dstIp: ByteArray, dstPort: Int, payload: ByteArray): ByteArray {
        require(dstIp.size == 4) { "dstIp must be 4 bytes" }
        val out = ByteArray(FWD_ADDR_SIZE + payload.size)
        dstIp.copyInto(out, 0)
        out[4] = ((dstPort ushr 8) and 0xFF).toByte()
        out[5] = (dstPort and 0xFF).toByte()
        payload.copyInto(out, FWD_ADDR_SIZE)
        return out
    }

    fun decodeForwardEnvelope(data: ByteArray, length: Int = data.size): ForwardEnvelope? {
        if (length < FWD_ADDR_SIZE) return null
        val dstIp = data.copyOfRange(0, 4)
        val dstPort = ((data[4].toInt() and 0xFF) shl 8) or (data[5].toInt() and 0xFF)
        if (dstPort <= 0 || dstPort > 65535) return null
        return ForwardEnvelope(dstIp, dstPort, data.copyOfRange(FWD_ADDR_SIZE, length))
    }

    fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv() and 0xFFFF
    }
}
