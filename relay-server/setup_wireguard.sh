#!/usr/bin/env bash
set -euo pipefail

# OpenPing Phase 2: One-command WireGuard setup for Ubuntu AWS EC2 (ap-south-1)
# - Runs alongside openping_relay.js (UDP 25565)
# - Full TCP + UDP forwarding with NAT (never breaks Brawl Stars TCP 9339/443)
# - Generates keys locally on the server ONLY (never committed to git)

WG_PORT="${WG_PORT:-51820}"
WG_SUBNET="10.200.1.0/24"
SERVER_IP="10.200.1.1/24"
CLIENT_IP="10.200.1.2/32"
IFACE="$(ip route show default | awk '/default/ {print $5; exit}')"

echo "[1/5] Installing WireGuard and QR tools..."
sudo apt-get update -y
sudo apt-get install -y wireguard qrencode

echo "[2/5] Generating server and client keys locally..."
sudo mkdir -p /etc/wireguard
sudo chmod 700 /etc/wireguard
umask 077
SERVER_PRIV="$(wg genkey)"
SERVER_PUB="$(echo "$SERVER_PRIV" | wg pubkey)"
CLIENT_PRIV="$(wg genkey)"
CLIENT_PUB="$(echo "$CLIENT_PRIV" | wg pubkey)"
PUBLIC_IP="$(curl -s4 ifconfig.me || hostname -I | awk '{print $1}')"

echo "[3/5] Enabling IPv4 packet forwarding..."
echo "net.ipv4.ip_forward=1" | sudo tee /etc/sysctl.d/99-openping-wg.conf >/dev/null
sudo sysctl -p /etc/sysctl.d/99-openping-wg.conf >/dev/null

echo "[4/5] Writing /etc/wireguard/wg0.conf (interface: $IFACE)..."
sudo tee /etc/wireguard/wg0.conf >/dev/null <<EOF
[Interface]
Address = ${SERVER_IP}
ListenPort = ${WG_PORT}
PrivateKey = ${SERVER_PRIV}
PostUp = iptables -A FORWARD -i %i -j ACCEPT; iptables -A FORWARD -o %i -j ACCEPT; iptables -t nat -A POSTROUTING -o ${IFACE} -j MASQUERADE
PostDown = iptables -D FORWARD -i %i -j ACCEPT; iptables -D FORWARD -o %i -j ACCEPT; iptables -t nat -D POSTROUTING -o ${IFACE} -j MASQUERADE

[Peer]
# OpenPing Android Client
PublicKey = ${CLIENT_PUB}
AllowedIPs = ${CLIENT_IP}
EOF

sudo chmod 600 /etc/wireguard/wg0.conf

echo "[5/5] Starting WireGuard service..."
sudo systemctl enable --now wg-quick@wg0

CLIENT_CONF="$HOME/openping-mumbai.conf"
cat > "$CLIENT_CONF" <<EOF
[Interface]
PrivateKey = ${CLIENT_PRIV}
Address = ${CLIENT_IP}
DNS = 1.1.1.1
MTU = 1380

[Peer]
PublicKey = ${SERVER_PUB}
Endpoint = ${PUBLIC_IP}:${WG_PORT}
AllowedIPs = 0.0.0.0/0
PersistentKeepalive = 25
EOF
chmod 600 "$CLIENT_CONF"

echo ""
echo "========================================================"
echo " WireGuard is LIVE on ${PUBLIC_IP}:${WG_PORT}/udp"
echo " Make sure EC2 Security Group allows UDP ${WG_PORT}!"
echo " Client config saved to: ${CLIENT_CONF}"
echo " Scan this QR code in the official WireGuard Android app"
echo " (enable 'Included apps' -> ONLY your game for split tunnel):"
echo "========================================================"
qrencode -t ansiutf8 < "$CLIENT_CONF"
