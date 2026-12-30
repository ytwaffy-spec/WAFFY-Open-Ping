# OpenPing Phase 2 — Full TCP + UDP Tunneling via WireGuard

To route **100% of live game traffic (TCP + UDP)** through your AWS Mumbai EC2 (`3.110.166.94`) **without** breaking Brawl Stars login (TCP `9339` / `443`), use WireGuard alongside `openping_relay.js`.

## 1. Open UDP Port `51820` in AWS EC2
In **AWS Console → EC2 → Instances → `openping-mumbai` → Security → Security group → Edit inbound rules**:
- Add rule: **Custom UDP**, Port **`51820`**, Source **`0.0.0.0/0`**.

*(Keep UDP `25565` open for OpenPing's live RTT/jitter/loss probes!)*

## 2. Run the 1-Command Setup on EC2 (`3.110.166.94`)
```bash
cd ~/WAFFY-Open-Ping && git pull
chmod +x relay-server/setup_wireguard.sh
sudo bash relay-server/setup_wireguard.sh
```
The script:
- Installs WireGuard + `qrencode`
- Generates private/public keys **locally on your server only** (never committed to git)
- Enables IPv4 forwarding + NAT (`MASQUERADE`)
- Saves `~/openping-mumbai.conf` and prints a **QR code** right in your terminal

## 3. Connect on Android (Per-App Split Tunnel)
1. Install the official **WireGuard** app from Google Play.
2. Tap **`+` → Scan from QR code** and scan the terminal QR.
3. Open the tunnel settings → **Edit → All applications → Select ONLY your target game** (e.g., Brawl Stars — *or keep Direct Play if it's already faster!*).
4. Use **OpenPing** to measure real **Direct (`ap-south-1`) vs. Relay (`3.110.166.94:25565`)** latency before enabling the tunnel.

## Brawl Stars Fair-Play Note
- WireGuard provides standard, unmodified TCP+UDP encrypted transport — zero game hooks, zero overlays, zero payload tampering.
- Because your EC2 server is in **AWS Mumbai (`ap-south-1`)**, you avoid suspicious cross-continent IP hopping.
- Still, **no third-party tool can guarantee** a publisher's anti-cheat decisions; Direct Play remains the lowest-risk option whenever it's already fast.
