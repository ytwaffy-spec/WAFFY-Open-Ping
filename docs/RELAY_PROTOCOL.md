# OpenPing UDP Relay Protocol v1

Compact 16-byte big-endian binary header designed for low-overhead gaming UDP probes, health checks, and sequenced forwarding with deduplication.

## Header Format

| Offset | Size | Field | Description |
|--------|------|-------|-------------|
| `0` | 1 B | `version_flags` | High nibble: protocol version (`0x1`). Low nibble flags: `0x01=REDUNDANT`, `0x02=AUTH` |
| `1` | 1 B | `msg_type` | `0x01=PROBE_REQ`, `0x02=PROBE_RES`, `0x03=DATA`, `0x04=HEALTH_REQ`, `0x05=HEALTH_RES` |
| `2..3` | 2 B | `session_id` | Unsigned 16-bit client session identifier |
| `4..7` | 4 B | `seq_num` | Unsigned 32-bit monotonic sequence number |
| `8..15` | 8 B | `timestamp_ns` | Sender monotonic nanosecond timestamp |

If the `AUTH` flag (`0x02`) is set, the packet ends with a 16-byte truncated **HMAC-SHA256** tag computed over the entire packet preceding the tag using the configured Pre-Shared Key (PSK).

## Server Health Payload (`HEALTH_RES`)

12-byte big-endian payload:
- `0`: `status` (`0=HEALTHY`, `1=DEGRADED`)
- `1`: `reserved`
- `2..3`: `active_sessions` (uint16)
- `4..7`: `uptime_sec` (uint32)
- `8..11`: `dropped_packets` (uint32)

## Running the Relay on Your Node.js Host (`s2.spinex.cloud:19201`)

```bash
cd relay-server
node openping_relay.js --host 0.0.0.0 --port 19201
```

Optional environment variables:
- `OPENPING_HOST` (default `0.0.0.0`)
- `OPENPING_PORT` (default `19201`)
- `OPENPING_PSK` (optional shared secret for HMAC-SHA256 control/probe auth)

Or run the Python 3.13 reference relay:
```bash
python openping_relay.py --host 0.0.0.0 --port 19201
```
