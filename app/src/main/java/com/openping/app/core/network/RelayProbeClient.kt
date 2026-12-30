package com.openping.app.core.network

import com.openping.app.core.model.RelayNode
import com.openping.app.core.protocol.PacketCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Real UDP echo probe & health checker using monotonic nanosecond timestamps.
 * Optionally calls a VpnService.protect(socket) callback when probing alongside an active tunnel.
 */
class RelayProbeClient(
    private val protectSocket: ((DatagramSocket) -> Boolean)? = null
) {
    private val seqCounter = AtomicInteger(1)

    suspend fun probeRelay(
        relay: RelayNode,
        psk: ByteArray? = null,
        probes: Int = 5,
        timeoutMs: Int = 900,
        existingEstimator: JitterEstimator = JitterEstimator(),
        existingStability: PathStabilityDetector = PathStabilityDetector(),
        nowNanos: () -> Long = { System.nanoTime() },
        nowMillis: () -> Long = { System.currentTimeMillis() }
    ): RouteMetrics = withContext(Dispatchers.IO) {
        val address = try {
            InetAddress.getByName(relay.host)
        } catch (_: Exception) {
            return@withContext RouteMetrics(
                health = RelayHealth.UNREACHABLE,
                grade = RouteGrade.UNREACHABLE,
                stabilityReason = "DNS resolution failed",
                lastUpdatedMs = nowMillis()
            )
        }

        val socket = DatagramSocket()
        var serverDegraded = false
        try {
            protectSocket?.invoke(socket)
            socket.soTimeout = timeoutMs
            try {
                socket.trafficClass = 0x10 // IPTOS_LOWDELAY hint where supported
            } catch (_: Exception) {
                // Non-fatal if OS ignores DSCP hint.
            }

            val sessionId = (relay.id.hashCode() and 0x7FFF).coerceAtLeast(1)
            val recvBuf = ByteArray(512)

            // Optional health check.
            try {
                val hSeq = seqCounter.getAndIncrement().toLong() and 0xFFFFFFFFL
                val hReq = PacketCodec.encode(
                    msgType = PacketCodec.MSG_HEALTH_REQ,
                    sessionId = sessionId,
                    seqNum = hSeq,
                    timestampNs = nowNanos(),
                    psk = psk
                )
                socket.send(DatagramPacket(hReq, hReq.size, address, relay.port))
                val hPkt = DatagramPacket(recvBuf, recvBuf.size)
                socket.receive(hPkt)
                val healthPayload = PacketCodec.decodeHealthPayload(hPkt.data, hPkt.length, psk)
                if (healthPayload != null) {
                    serverDegraded = healthPayload.isDegraded
                }
            } catch (_: Exception) {
                // Proceed to echo probes even if health endpoint timed out.
            }

            repeat(probes) {
                val seq = seqCounter.getAndIncrement().toLong() and 0xFFFFFFFFL
                val t0 = nowNanos()
                val req = PacketCodec.encode(
                    msgType = PacketCodec.MSG_PROBE_REQ,
                    sessionId = sessionId,
                    seqNum = seq,
                    timestampNs = t0,
                    psk = psk
                )
                try {
                    socket.send(DatagramPacket(req, req.size, address, relay.port))
                    val replyPkt = DatagramPacket(recvBuf, recvBuf.size)
                    socket.receive(replyPkt)
                    val t1 = nowNanos()
                    val header = PacketCodec.decodeHeader(replyPkt.data, replyPkt.length, psk)
                    if (header != null && header.msgType == PacketCodec.MSG_PROBE_RES && header.seqNum == seq) {
                        val rttMs = (t1 - t0) / 1_000_000.0
                        existingEstimator.recordSuccess(rttMs)
                        existingStability.recordReply()
                    } else {
                        existingEstimator.recordLoss()
                        existingStability.recordTimeout()
                    }
                } catch (_: SocketTimeoutException) {
                    existingEstimator.recordLoss()
                    existingStability.recordTimeout()
                } catch (_: Exception) {
                    existingEstimator.recordLoss()
                    existingStability.recordTimeout()
                }
            }
        } finally {
            socket.close()
        }

        val avg = existingEstimator.avgRttMs()
        val loss = existingEstimator.packetLossPct()
        val series = existingEstimator.recentRttSeries()
        val stability = existingStability.evaluate(series, loss)

        val health = when {
            avg == null -> RelayHealth.UNREACHABLE
            serverDegraded || (loss != null && loss >= 5.0) || stability.isUnstable -> RelayHealth.DEGRADED
            else -> RelayHealth.HEALTHY
        }

        val score = RouteScorer.computeScore(avg, existingEstimator.jitterMs(), loss, stability.isUnstable, health)
        RouteMetrics(
            samplesCount = existingEstimator.samplesCount(),
            sentCount = existingEstimator.sentCount(),
            avgRttMs = avg,
            minRttMs = existingEstimator.minRttMs(),
            p95RttMs = existingEstimator.p95RttMs(),
            jitterMs = existingEstimator.jitterMs(),
            packetLossPct = loss,
            isUnstable = stability.isUnstable,
            stabilityReason = stability.reason,
            health = health,
            score = score,
            grade = RouteScorer.computeGrade(score, health),
            recentRttSeries = series,
            lastUpdatedMs = nowMillis()
        )
    }

    /**
     * Measures direct connectivity baseline via a fast TCP connect handshake timing
     * to a standard reachable endpoint (non-root compatible, no raw ICMP needed).
     */
    suspend fun measureDirectBaseline(
        targetHost: String = DEFAULT_BASELINE_HOST,
        targetPort: Int = 443,
        attempts: Int = 3,
        timeoutMs: Int = 900
    ): RouteMetrics = withContext(Dispatchers.IO) {
        val estimator = JitterEstimator(windowSize = 15)
        val stability = PathStabilityDetector()
        repeat(attempts) {
            val socket = java.net.Socket()
            val t0 = System.nanoTime()
            try {
                socket.connect(java.net.InetSocketAddress(targetHost, targetPort), timeoutMs)
                val rttMs = (System.nanoTime() - t0) / 1_000_000.0
                estimator.recordSuccess(rttMs)
                stability.recordReply()
            } catch (_: Exception) {
                estimator.recordLoss()
                stability.recordTimeout()
            } finally {
                try { socket.close() } catch (_: Exception) {}
            }
        }
        val avg = estimator.avgRttMs()
        val loss = estimator.packetLossPct()
        val series = estimator.recentRttSeries()
        val stab = stability.evaluate(series, loss)
        val health = when {
            avg == null -> RelayHealth.UNREACHABLE
            stab.isUnstable -> RelayHealth.DEGRADED
            else -> RelayHealth.HEALTHY
        }
        val score = RouteScorer.computeScore(avg, estimator.jitterMs(), loss, stab.isUnstable, health)
        RouteMetrics(
            samplesCount = estimator.samplesCount(),
            sentCount = estimator.sentCount(),
            avgRttMs = avg,
            minRttMs = estimator.minRttMs(),
            p95RttMs = estimator.p95RttMs(),
            jitterMs = estimator.jitterMs(),
            packetLossPct = loss,
            isUnstable = stab.isUnstable,
            stabilityReason = stab.reason,
            health = health,
            score = score,
            grade = RouteGrade.UNKNOWN.let { RouteScorer.computeGrade(score, health) },
            recentRttSeries = series,
            lastUpdatedMs = System.currentTimeMillis()
        )
    }

    companion object {
        const val DEFAULT_BASELINE_HOST = "dynamodb.ap-south-1.amazonaws.com"
    }
}
