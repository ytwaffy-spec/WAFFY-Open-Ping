'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const dgram = require('node:dgram');
const {
  MSG_PROBE_REQ,
  MSG_PROBE_RES,
  MSG_DATA,
  MSG_DATA_FWD,
  MSG_HEALTH_REQ,
  MSG_HEALTH_RES,
  FLAG_REDUNDANT,
  HEADER_SIZE,
  isBlockedIpv4,
  encodeForwardPayload,
  decodeForwardPayload,
  SequenceWindow,
  encodeHeader,
  decodeHeader,
  signPacket,
  verifyPacket,
  createRelayServer,
} = require('./openping_relay');

function sendAndReceive(socket, packet, port, host = '127.0.0.1', timeoutMs = 1000) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      socket.removeListener('message', onMsg);
      reject(new Error('Timed out waiting for UDP reply'));
    }, timeoutMs);
    function onMsg(msg) {
      clearTimeout(timer);
      resolve(msg);
    }
    socket.once('message', onMsg);
    socket.send(packet, port, host);
  });
}

test('SequenceWindow accepts in-order, detects duplicates, and tracks gaps', () => {
  const win = new SequenceWindow();
  assert.deepEqual(win.record(1), { status: 'ACCEPTED', gap: 0 });
  assert.deepEqual(win.record(2), { status: 'ACCEPTED', gap: 0 });
  assert.deepEqual(win.record(2), { status: 'DUPLICATE', gap: 0 });
  assert.deepEqual(win.record(5), { status: 'ACCEPTED', gap: 2 });
  assert.deepEqual(win.record(3), { status: 'OUT_OF_ORDER', gap: 0 });
  assert.deepEqual(win.record(3), { status: 'DUPLICATE', gap: 0 });
  assert.deepEqual(win.record(4), { status: 'OUT_OF_ORDER', gap: 0 });
});

test('Echo probe returns matching seq and timestamp over real UDP socket', async () => {
  const relay = createRelayServer({ host: '127.0.0.1', port: 0 });
  const addr = await relay.start();
  const client = dgram.createSocket('udp4');
  try {
    const t0 = process.hrtime.bigint();
    const req = encodeHeader(MSG_PROBE_REQ, 42, 7, t0, 0);
    const reply = await sendAndReceive(client, req, addr.port);
    const decoded = decodeHeader(reply);
    assert.ok(decoded);
    assert.equal(decoded.msgType, MSG_PROBE_RES);
    assert.equal(decoded.sessionId, 42);
    assert.equal(decoded.seqNum, 7);
    assert.equal(decoded.timestampNs, t0);
    assert.ok(process.hrtime.bigint() >= t0);
  } finally {
    client.close();
    await relay.stop();
  }
});

test('Health endpoint reports HEALTHY and active session count', async () => {
  const relay = createRelayServer({ host: '127.0.0.1', port: 0 });
  const addr = await relay.start();
  const client = dgram.createSocket('udp4');
  try {
    const req = encodeHeader(MSG_HEALTH_REQ, 99, 1, process.hrtime.bigint(), 0);
    const reply = await sendAndReceive(client, req, addr.port);
    const decoded = decodeHeader(reply);
    assert.equal(decoded.msgType, MSG_HEALTH_RES);
    assert.equal(reply[HEADER_SIZE], 0); // HEALTHY
    assert.ok(reply.readUInt16BE(HEADER_SIZE + 2) >= 1);
  } finally {
    client.close();
    await relay.stop();
  }
});

test('Duplicate DATA packets sent under redundancy mode are suppressed', async () => {
  const relay = createRelayServer({ host: '127.0.0.1', port: 0 });
  const addr = await relay.start();
  const client = dgram.createSocket('udp4');
  const received = [];
  client.on('message', (msg) => received.push(msg));
  try {
    const payload = Buffer.from('ping-frame');
    const pkt = Buffer.concat([
      encodeHeader(MSG_DATA, 12, 100, process.hrtime.bigint(), FLAG_REDUNDANT),
      payload,
    ]);
    client.send(pkt, addr.port, '127.0.0.1');
    client.send(pkt, addr.port, '127.0.0.1'); // redundant duplicate
    await new Promise((r) => setTimeout(r, 80));
    assert.equal(received.length, 1);
    assert.equal(relay.stats().forwardedPackets, 1);
    assert.equal(relay.stats().duplicatePackets, 1);
  } finally {
    client.close();
    await relay.stop();
  }
});

test('HMAC-SHA256 PSK rejects unsigned or tampered packets', async () => {
  const psk = 'test-secret-key';
  const relay = createRelayServer({ host: '127.0.0.1', port: 0, psk });
  const addr = await relay.start();
  const client = dgram.createSocket('udp4');
  try {
    const unsigned = encodeHeader(MSG_PROBE_REQ, 1, 1, process.hrtime.bigint(), 0);
    await assert.rejects(() => sendAndReceive(client, unsigned, addr.port, '127.0.0.1', 150));

    const signed = signPacket(unsigned, Buffer.from(psk, 'utf8'));
    const reply = await sendAndReceive(client, signed, addr.port);
    const verified = verifyPacket(reply, Buffer.from(psk, 'utf8'));
    assert.equal(verified.ok, true);
    assert.equal(decodeHeader(verified.payload).msgType, MSG_PROBE_RES);
  } finally {
    client.close();
    await relay.stop();
  }
});

test('SSRF filter blocks private, loopback, and AWS IMDS metadata IPs', () => {
  assert.equal(isBlockedIpv4([169, 254, 169, 254]), true);
  assert.equal(isBlockedIpv4([127, 0, 0, 1]), true);
  assert.equal(isBlockedIpv4([10, 0, 0, 5]), true);
  assert.equal(isBlockedIpv4([172, 16, 0, 1]), true);
  assert.equal(isBlockedIpv4([192, 168, 1, 1]), true);
  assert.equal(isBlockedIpv4([3, 110, 166, 94]), false);
});

test('MSG_DATA_FWD forwards UDP to target server, deduplicates, and returns reply', async () => {
  // Spin up a mock game UDP server on loopback.
  const gameServer = dgram.createSocket('udp4');
  gameServer.on('message', (msg, rinfo) => {
    gameServer.send(Buffer.concat([Buffer.from('ok:'), msg]), rinfo.port, rinfo.address);
  });
  await new Promise((r) => gameServer.bind(0, '127.0.0.1', r));
  const gamePort = gameServer.address().port;

  const relay = createRelayServer({ host: '127.0.0.1', port: 0, allowLoopbackFwd: true });
  const addr = await relay.start();
  const client = dgram.createSocket('udp4');
  const replies = [];
  client.on('message', (m) => replies.push(m));
  try {
    const fwdBody = encodeForwardPayload('127.0.0.1', gamePort, Buffer.from('move-1'));
    const pkt = Buffer.concat([
      encodeHeader(MSG_DATA_FWD, 77, 1, process.hrtime.bigint(), FLAG_REDUNDANT),
      fwdBody,
    ]);
    client.send(pkt, addr.port, '127.0.0.1');
    client.send(pkt, addr.port, '127.0.0.1'); // duplicate under redundancy
    await new Promise((r) => setTimeout(r, 100));

    assert.equal(replies.length, 1);
    const decoded = decodeHeader(replies[0]);
    assert.equal(decoded.msgType, MSG_DATA_FWD);
    const inner = decodeForwardPayload(replies[0].subarray(HEADER_SIZE));
    assert.equal(inner.dstIp, '127.0.0.1');
    assert.equal(inner.dstPort, gamePort);
    assert.equal(inner.payload.toString('utf8'), 'ok:move-1');
    assert.equal(relay.stats().duplicatePackets, 1);
  } finally {
    client.close();
    gameServer.close();
    await relay.stop();
  }
});

test('MSG_DATA_FWD blocks AWS metadata IP (169.254.169.254)', async () => {
  const relay = createRelayServer({ host: '127.0.0.1', port: 0 });
  const addr = await relay.start();
  const client = dgram.createSocket('udp4');
  try {
    const fwdBody = encodeForwardPayload('169.254.169.254', 80, Buffer.from('probe'));
    const pkt = Buffer.concat([
      encodeHeader(MSG_DATA_FWD, 88, 1, process.hrtime.bigint(), 0),
      fwdBody,
    ]);
    client.send(pkt, addr.port, '127.0.0.1');
    await new Promise((r) => setTimeout(r, 60));
    assert.equal(relay.stats().blockedSsrfPackets, 1);
    assert.equal(relay.stats().forwardedPackets, 0);
  } finally {
    client.close();
    await relay.stop();
  }
});
