#!/usr/bin/env python3
"""OpenPing UDP Relay Server (Python 3.13 stdlib asyncio reference server)."""

import argparse
import asyncio
import hashlib
import hmac
import random
import struct
import time

PROTOCOL_VERSION = 0x1
FLAG_REDUNDANT = 0x01
FLAG_AUTH = 0x02

MSG_PROBE_REQ = 0x01
MSG_PROBE_RES = 0x02
MSG_DATA = 0x03
MSG_HEALTH_REQ = 0x04
MSG_HEALTH_RES = 0x05

HEADER_FMT = ">BBHIQ"
HEADER_SIZE = struct.calcsize(HEADER_FMT)
AUTH_TAG_SIZE = 16


class SequenceWindow:
    def __init__(self) -> None:
        self.initialized = False
        self.max_seq = 0
        self.bitmap = 0

    def record(self, raw_seq: int) -> tuple[str, int]:
        seq = raw_seq & 0xFFFFFFFF
        if not self.initialized:
            self.initialized = True
            self.max_seq = seq
            self.bitmap = 1
            return ("ACCEPTED", 0)

        diff = (seq - self.max_seq) & 0xFFFFFFFF
        if diff >= 0x80000000:
            diff -= 0x100000000

        if diff == 0:
            return ("DUPLICATE", 0)
        if diff > 0:
            gap = diff - 1
            self.bitmap = ((self.bitmap << diff) | 1) & ((1 << 256) - 1) if diff < 256 else 1
            self.max_seq = seq
            return ("ACCEPTED", gap)

        age = -diff
        if age >= 256 or (self.bitmap & (1 << age)):
            return ("DUPLICATE", 0)
        self.bitmap |= 1 << age
        return ("OUT_OF_ORDER", 0)


def sign_packet(data: bytes, psk: bytes | None) -> bytes:
    if not psk:
        return data
    buf = bytearray(data)
    buf[0] |= FLAG_AUTH
    tag = hmac.new(psk, bytes(buf), hashlib.sha256).digest()[:AUTH_TAG_SIZE]
    return bytes(buf) + tag


def verify_packet(data: bytes, psk: bytes | None) -> bytes | None:
    if not psk:
        return data
    if len(data) < HEADER_SIZE + AUTH_TAG_SIZE or (data[0] & FLAG_AUTH) == 0:
        return None
    body, tag = data[:-AUTH_TAG_SIZE], data[-AUTH_TAG_SIZE:]
    expected = hmac.new(psk, body, hashlib.sha256).digest()[:AUTH_TAG_SIZE]
    return body if hmac.compare_digest(tag, expected) else None


class RelayProtocol(asyncio.DatagramProtocol):
    def __init__(self, psk: bytes | None, loss: float, delay_ms: float, jitter_ms: float) -> None:
        self.psk = psk
        self.loss = loss
        self.delay_ms = delay_ms
        self.jitter_ms = jitter_ms
        self.start = time.monotonic()
        self.sessions: dict[int, tuple[SequenceWindow, float]] = {}
        self.dropped = 0
        self.duplicates = 0
        self.transport: asyncio.DatagramTransport | None = None

    def connection_made(self, transport: asyncio.BaseTransport) -> None:
        self.transport = transport  # type: ignore[assignment]

    def _send(self, payload: bytes, addr: tuple[str, int]) -> None:
        if self.transport is None:
            return
        if self.loss > 0 and random.random() < self.loss:
            self.dropped += 1
            return
        jitter = random.uniform(-self.jitter_ms, self.jitter_ms) if self.jitter_ms > 0 else 0.0
        delay_sec = max(0.0, (self.delay_ms + jitter) / 1000.0)
        if delay_sec > 0:
            asyncio.get_running_loop().call_later(delay_sec, self.transport.sendto, payload, addr)
        else:
            self.transport.sendto(payload, addr)

    def datagram_received(self, data: bytes, addr: tuple[str, int]) -> None:
        body = verify_packet(data, self.psk)
        if body is None or len(body) < HEADER_SIZE:
            self.dropped += 1
            return
        vf, msg_type, session_id, seq_num, ts_ns = struct.unpack(HEADER_FMT, body[:HEADER_SIZE])
        if (vf >> 4) != PROTOCOL_VERSION:
            self.dropped += 1
            return

        now = time.monotonic()
        win, _ = self.sessions.get(session_id, (SequenceWindow(), now))
        self.sessions[session_id] = (win, now)

        if msg_type == MSG_PROBE_REQ:
            header = struct.pack(
                HEADER_FMT,
                (PROTOCOL_VERSION << 4) | (vf & FLAG_REDUNDANT),
                MSG_PROBE_RES,
                session_id,
                seq_num,
                ts_ns,
            )
            self._send(sign_packet(header + body[HEADER_SIZE:], self.psk), addr)
        elif msg_type == MSG_HEALTH_REQ:
            status = 1 if (self.loss >= 0.05 or self.delay_ms >= 150) else 0
            header = struct.pack(HEADER_FMT, PROTOCOL_VERSION << 4, MSG_HEALTH_RES, session_id, seq_num, ts_ns)
            health = struct.pack(">BBHII", status, 0, min(len(self.sessions), 0xFFFF), int(now - self.start), self.dropped)
            self._send(sign_packet(header + health, self.psk), addr)
        elif msg_type == MSG_DATA:
            outcome, _ = win.record(seq_num)
            if outcome == "DUPLICATE":
                self.duplicates += 1
                return
            self._send(sign_packet(body, self.psk), addr)


async def main() -> None:
    parser = argparse.ArgumentParser(description="OpenPing UDP Relay Server")
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=19201)
    parser.add_argument("--psk", default=None)
    parser.add_argument("--loss", type=float, default=0.0)
    parser.add_argument("--delay-ms", type=float, default=0.0)
    parser.add_argument("--jitter-ms", type=float, default=0.0)
    args = parser.parse_args()

    psk = args.psk.encode("utf-8") if args.psk else None
    loop = asyncio.get_running_loop()
    transport, _ = await loop.create_datagram_endpoint(
        lambda: RelayProtocol(psk, args.loss, args.delay_ms, args.jitter_ms),
        local_addr=(args.host, args.port),
    )
    print(f"OpenPing Python Relay listening on {args.host}:{args.port}")
    try:
        await asyncio.Event().wait()
    finally:
        transport.close()


if __name__ == "__main__":
    asyncio.run(main())
