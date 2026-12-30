#!/usr/bin/env node
'use strict';

/**
 * OpenPing UDP Relay Server (Node.js, zero external dependencies)
 * Default port: 25565 (compatible with rice.spinex.cloud:25565)
 *
 * Supports:
 *   - PROBE_REQ / PROBE_RES (monotonic timestamp echo for real RTT/jitter/loss)
 *   - HEALTH_REQ / HEALTH_RES (uptime, active sessions, drop count, status)
 *   - DATA sequencing with 256-bit sliding-window duplicate suppression
 *   - Optional HMAC-SHA256 truncated 16-byte authentication tag (--psk / OPENPING_PSK)
 *   - Optional fault injection (--loss, --delay-ms, --jitter-ms, --dup-rate) for testing
 */

const dgram = require('dgram');
const crypto = require('crypto');

const PROTOCOL_VERSION = 0x1;
const FLAG_REDUNDANT = 0x01;
const FLAG_AUTH = 0x02;

const MSG_PROBE_REQ = 0x01;
const MSG_PROBE_RES = 0x02;
const MSG_DATA = 0x03;
const MSG_HEALTH_REQ = 0x04;
const MSG_HEALTH_RES = 0x05;

const HEADER_SIZE = 16;
const AUTH_TAG_SIZE = 16;

class SequenceWindow {
  constructor() {
    this.initialized = false;
    this.maxSeq = 0;
    this.words = [0n, 0n, 0n, 0n]; // 256-bit sliding bitmap
  }

  _isSet(offset) {
    const wordIdx = offset >>> 6;
    const bitIdx = BigInt(offset & 63);
    return (this.words[wordIdx] & (1n << bitIdx)) !== 0n;
  }

  _set(offset) {
    const wordIdx = offset >>> 6;
    const bitIdx = BigInt(offset & 63);
    this.words[wordIdx] |= 1n << bitIdx;
  }

  _shift(amount) {
    if (amount >= 256) {
      this.words = [0n, 0n, 0n, 0n];
      return;
    }
    const wordShift = amount >>> 6;
    const bitShift = BigInt(amount & 63);
    const next = [0n, 0n, 0n, 0n];
    for (let i = 3; i >= 0; i--) {
      const src = i - wordShift;
      if (src < 0) continue;
      let val = (this.words[src] << bitShift) & 0xffffffffffffffffn;
      if (bitShift > 0n && src - 1 >= 0) {
        val |= this.words[src - 1] >> (64n - bitShift);
      }
      next[i] = val;
    }
    this.words = next;
  }

  record(rawSeq) {
    const seq = rawSeq >>> 0;
    if (!this.initialized) {
      this.initialized = true;
      this.maxSeq = seq;
      this._set(0);
      return { status: 'ACCEPTED', gap: 0 };
    }

    const diff = (seq - this.maxSeq) | 0; // signed 32-bit wrap-safe diff
    if (diff === 0) {
      return { status: 'DUPLICATE', gap: 0 };
    }
    if (diff > 0) {
      const gap = diff - 1;
      this._shift(diff);
      this.maxSeq = seq;
      this._set(0);
      return { status: 'ACCEPTED', gap };
    }

    const age = -diff;
    if (age >= 256) {
      return { status: 'DUPLICATE', gap: 0 };
    }
    if (this._isSet(age)) {
      return { status: 'DUPLICATE', gap: 0 };
    }
    this._set(age);
    return { status: 'OUT_OF_ORDER', gap: 0 };
  }
}

function encodeHeader(msgType, sessionId, seqNum, timestampNs, flags = 0) {
  const buf = Buffer.allocUnsafe(HEADER_SIZE);
  buf[0] = ((PROTOCOL_VERSION & 0x0f) << 4) | (flags & 0x0f);
  buf[1] = msgType & 0xff;
  buf.writeUInt16BE(sessionId & 0xffff, 2);
  buf.writeUInt32BE(seqNum >>> 0, 4);
  buf.writeBigUInt64BE(BigInt(timestampNs), 8);
  return buf;
}

function decodeHeader(buf) {
  if (buf.length < HEADER_SIZE) return null;
  const version = (buf[0] >>> 4) & 0x0f;
  if (version !== PROTOCOL_VERSION) return null;
  return {
    version,
    flags: buf[0] & 0x0f,
    msgType: buf[1],
    sessionId: buf.readUInt16BE(2),
    seqNum: buf.readUInt32BE(4),
    timestampNs: buf.readBigUInt64BE(8),
  };
}

function computeTag(data, psk) {
  return crypto.createHmac('sha256', psk).update(data).digest().subarray(0, AUTH_TAG_SIZE);
}

function signPacket(packet, psk) {
  if (!psk) return packet;
  const copy = Buffer.from(packet);
  copy[0] |= FLAG_AUTH;
  return Buffer.concat([copy, computeTag(copy, psk)]);
}

function verifyPacket(buf, psk) {
  if (!psk) return { ok: true, payload: buf };
  if (buf.length < HEADER_SIZE + AUTH_TAG_SIZE) return { ok: false };
  const flags = buf[0] & 0x0f;
  if ((flags & FLAG_AUTH) === 0) return { ok: false };
  const body = buf.subarray(0, buf.length - AUTH_TAG_SIZE);
  const tag = buf.subarray(buf.length - AUTH_TAG_SIZE);
  const expected = computeTag(body, psk);
  if (!crypto.timingSafeEqual(tag, expected)) return { ok: false };
  return { ok: true, payload: body };
}

function createRelayServer(options = {}) {
  const host = options.host ?? process.env.OPENPING_HOST ?? '0.0.0.0';
  const port = Number(options.port ?? process.env.OPENPING_PORT ?? 25565);
  const psk = options.psk ?? process.env.OPENPING_PSK ?? null;
  const pskBuf = psk ? Buffer.from(psk, 'utf8') : null;
  const lossRate = Number(options.loss ?? 0);
  const delayMs = Number(options.delayMs ?? 0);
  const jitterMs = Number(options.jitterMs ?? 0);
  const dupRate = Number(options.dupRate ?? 0);
  const sessionTtlMs = 60_000;

  const socket = dgram.createSocket('udp4');
  const startTimeMs = Date.now();
  const sessions = new Map();
  let droppedPackets = 0;
  let duplicatePackets = 0;
  let forwardedPackets = 0;
  let probeCount = 0;

  function pruneSessions() {
    const cutoff = Date.now() - sessionTtlMs;
    for (const [id, entry] of sessions.entries()) {
      if (entry.lastSeen < cutoff) sessions.delete(id);
    }
  }

  function getOrCreateSession(sessionId, rinfo) {
    let entry = sessions.get(sessionId);
    if (!entry) {
      entry = {
        id: sessionId,
        window: new SequenceWindow(),
        lastSeen: Date.now(),
        address: rinfo.address,
        port: rinfo.port,
      };
      sessions.set(sessionId, entry);
    } else {
      entry.lastSeen = Date.now();
      entry.address = rinfo.address;
      entry.port = rinfo.port;
    }
    return entry;
  }

  function sendWithImpairment(msg, rinfo) {
    if (lossRate > 0 && Math.random() < lossRate) {
      droppedPackets += 1;
      return;
    }
    const jitterOffset = jitterMs > 0 ? (Math.random() * 2 - 1) * jitterMs : 0;
    const totalDelay = Math.max(0, delayMs + jitterOffset);
    const dispatch = () => {
      try {
        socket.send(msg, rinfo.port, rinfo.address);
      } catch (_) {
        // Socket may already be closed during shutdown.
      }
    };
    if (totalDelay > 0) {
      setTimeout(dispatch, totalDelay);
      if (dupRate > 0 && Math.random() < dupRate) {
        setTimeout(dispatch, totalDelay + 2);
      }
    } else {
      dispatch();
      if (dupRate > 0 && Math.random() < dupRate) {
        dispatch();
      }
    }
  }

  socket.on('message', (raw, rinfo) => {
    const auth = verifyPacket(raw, pskBuf);
    if (!auth.ok) {
      droppedPackets += 1;
      return;
    }
    const packet = auth.payload;
    const header = decodeHeader(packet);
    if (!header) {
      droppedPackets += 1;
      return;
    }

    const session = getOrCreateSession(header.sessionId, rinfo);

    if (header.msgType === MSG_PROBE_REQ) {
      probeCount += 1;
      const body = packet.subarray(HEADER_SIZE);
      const resHeader = encodeHeader(
        MSG_PROBE_RES,
        header.sessionId,
        header.seqNum,
        header.timestampNs,
        header.flags & FLAG_REDUNDANT
      );
      sendWithImpairment(signPacket(Buffer.concat([resHeader, body]), pskBuf), rinfo);
      return;
    }

    if (header.msgType === MSG_HEALTH_REQ) {
      pruneSessions();
      const degraded = lossRate >= 0.05 || delayMs >= 150 ? 1 : 0;
      const healthBody = Buffer.allocUnsafe(12);
      healthBody[0] = degraded;
      healthBody[1] = 0;
      healthBody.writeUInt16BE(Math.min(sessions.size, 0xffff), 2);
      healthBody.writeUInt32BE(Math.floor((Date.now() - startTimeMs) / 1000) >>> 0, 4);
      healthBody.writeUInt32BE(droppedPackets >>> 0, 8);
      const resHeader = encodeHeader(
        MSG_HEALTH_RES,
        header.sessionId,
        header.seqNum,
        header.timestampNs,
        0
      );
      sendWithImpairment(signPacket(Buffer.concat([resHeader, healthBody]), pskBuf), rinfo);
      return;
    }

    if (header.msgType === MSG_DATA) {
      const result = session.window.record(header.seqNum);
      if (result.status === 'DUPLICATE') {
        duplicatePackets += 1;
        return;
      }
      forwardedPackets += 1;
      // Echo back to sender in loopback/test mode with deduplicated confirmation.
      sendWithImpairment(signPacket(packet, pskBuf), rinfo);
    }
  });

  function start() {
    return new Promise((resolve, reject) => {
      socket.once('error', reject);
      socket.bind(port, host, () => {
        socket.removeListener('error', reject);
        resolve(socket.address());
      });
    });
  }

  function stop() {
    return new Promise((resolve) => socket.close(() => resolve()));
  }

  function stats() {
    return {
      activeSessions: sessions.size,
      droppedPackets,
      duplicatePackets,
      forwardedPackets,
      probeCount,
      uptimeSec: Math.floor((Date.now() - startTimeMs) / 1000),
    };
  }

  return { socket, start, stop, stats };
}

function parseArgs(argv) {
  const opts = {};
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--host' && argv[i + 1]) opts.host = argv[++i];
    else if (arg === '--port' && argv[i + 1]) opts.port = Number(argv[++i]);
    else if (arg === '--psk' && argv[i + 1]) opts.psk = argv[++i];
    else if (arg === '--loss' && argv[i + 1]) opts.loss = Number(argv[++i]);
    else if (arg === '--delay-ms' && argv[i + 1]) opts.delayMs = Number(argv[++i]);
    else if (arg === '--jitter-ms' && argv[i + 1]) opts.jitterMs = Number(argv[++i]);
    else if (arg === '--dup-rate' && argv[i + 1]) opts.dupRate = Number(argv[++i]);
  }
  return opts;
}

if (require.main === module) {
  const opts = parseArgs(process.argv.slice(2));
  const server = createRelayServer(opts);
  server
    .start()
    .then((addr) => {
      const authMode = opts.psk || process.env.OPENPING_PSK ? 'HMAC-SHA256 enabled' : 'open (no PSK)';
      console.log(`OpenPing UDP Relay listening on ${addr.address}:${addr.port} [${authMode}]`);
    })
    .catch((err) => {
      console.error('Failed to start OpenPing relay:', err.message);
      process.exit(1);
    });
}

module.exports = {
  PROTOCOL_VERSION,
  FLAG_REDUNDANT,
  FLAG_AUTH,
  MSG_PROBE_REQ,
  MSG_PROBE_RES,
  MSG_DATA,
  MSG_HEALTH_REQ,
  MSG_HEALTH_RES,
  HEADER_SIZE,
  AUTH_TAG_SIZE,
  SequenceWindow,
  encodeHeader,
  decodeHeader,
  signPacket,
  verifyPacket,
  createRelayServer,
};
