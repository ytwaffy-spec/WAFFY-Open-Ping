package com.openping.app.core.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Compact 16-byte big-endian wire header for OpenPing UDP probes, health checks,
 * and sequenced relay packets.
 */
object PacketCodec {
    const val PROTOCOL_VERSION: Int = 0x1
    const val FLAG_REDUNDANT: Int = 0x01
    const val FLAG_AUTH: Int = 0x02

    const val MSG_PROBE_REQ: Byte = 0x01
    const val MSG_PROBE_RES: Byte = 0x02
    const val MSG_DATA: Byte = 0x03
    const val MSG_HEALTH_REQ: Byte = 0x04
    const val MSG_HEALTH_RES: Byte = 0x05

    const val HEADER_SIZE: Int = 16
    const val AUTH_TAG_SIZE: Int = 16
    const val HEALTH_PAYLOAD_SIZE: Int = 12

    data class PacketHeader(
        val version: Int,
        val flags: Int,
        val msgType: Byte,
        val sessionId: Int,
        val seqNum: Long,
        val timestampNs: Long
    ) {
        val isRedundant: Boolean get() = (flags and FLAG_REDUNDANT) != 0
        val isAuthenticated: Boolean get() = (flags and FLAG_AUTH) != 0
    }

    data class HealthPayload(
        val isDegraded: Boolean,
        val activeSessions: Int,
        val uptimeSec: Long,
        val droppedPackets: Long
    )

    fun encode(
        msgType: Byte,
        sessionId: Int,
        seqNum: Long,
        timestampNs: Long,
        flags: Int = 0,
        payload: ByteArray = ByteArray(0),
        psk: ByteArray? = null
    ): ByteArray {
        val finalFlags = if (psk != null && psk.isNotEmpty()) flags or FLAG_AUTH else flags
        val bodySize = HEADER_SIZE + payload.size
        val body = ByteArray(bodySize)
        val buffer = ByteBuffer.wrap(body).order(ByteOrder.BIG_ENDIAN)
        buffer.put((((PROTOCOL_VERSION and 0x0F) shl 4) or (finalFlags and 0x0F)).toByte())
        buffer.put(msgType)
        buffer.putShort((sessionId and 0xFFFF).toShort())
        buffer.putInt((seqNum and 0xFFFFFFFFL).toInt())
        buffer.putLong(timestampNs)
        if (payload.isNotEmpty()) {
            buffer.put(payload)
        }
        if (psk == null || psk.isEmpty()) return body

        val tag = computeHmacTag(body, psk)
        return body + tag
    }

    fun decodeHeader(raw: ByteArray, length: Int = raw.size, psk: ByteArray? = null): PacketHeader? {
        val bodyLength = verifyAndGetBodyLength(raw, length, psk) ?: return null
        if (bodyLength < HEADER_SIZE) return null

        val buffer = ByteBuffer.wrap(raw, 0, bodyLength).order(ByteOrder.BIG_ENDIAN)
        val vf = buffer.get().toInt() and 0xFF
        val version = (vf ushr 4) and 0x0F
        if (version != PROTOCOL_VERSION) return null

        return PacketHeader(
            version = version,
            flags = vf and 0x0F,
            msgType = buffer.get(),
            sessionId = buffer.short.toInt() and 0xFFFF,
            seqNum = buffer.int.toLong() and 0xFFFFFFFFL,
            timestampNs = buffer.long
        )
    }

    fun decodeHealthPayload(raw: ByteArray, length: Int = raw.size, psk: ByteArray? = null): HealthPayload? {
        val bodyLength = verifyAndGetBodyLength(raw, length, psk) ?: return null
        if (bodyLength < HEADER_SIZE + HEALTH_PAYLOAD_SIZE) return null
        val buffer = ByteBuffer.wrap(raw, HEADER_SIZE, HEALTH_PAYLOAD_SIZE).order(ByteOrder.BIG_ENDIAN)
        val status = buffer.get().toInt() and 0xFF
        buffer.get() // reserved
        val activeSessions = buffer.short.toInt() and 0xFFFF
        val uptimeSec = buffer.int.toLong() and 0xFFFFFFFFL
        val droppedPackets = buffer.int.toLong() and 0xFFFFFFFFL
        return HealthPayload(
            isDegraded = status != 0,
            activeSessions = activeSessions,
            uptimeSec = uptimeSec,
            droppedPackets = droppedPackets
        )
    }

    private fun verifyAndGetBodyLength(raw: ByteArray, length: Int, psk: ByteArray?): Int? {
        if (length < HEADER_SIZE) return null
        if (psk == null || psk.isEmpty()) return length
        if (length < HEADER_SIZE + AUTH_TAG_SIZE) return null

        val flags = raw[0].toInt() and 0x0F
        if ((flags and FLAG_AUTH) == 0) return null

        val bodyLength = length - AUTH_TAG_SIZE
        val body = raw.copyOfRange(0, bodyLength)
        val expected = computeHmacTag(body, psk)
        var diff = 0
        for (i in 0 until AUTH_TAG_SIZE) {
            diff = diff or (expected[i].toInt() xor raw[bodyLength + i].toInt())
        }
        return if (diff == 0) bodyLength else null
    }

    private fun computeHmacTag(data: ByteArray, psk: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(psk, "HmacSHA256"))
        return mac.doFinal(data).copyOfRange(0, AUTH_TAG_SIZE)
    }
}
