# GripDrop Firewall & Network Configuration

GripDrop requires local peer-to-peer communication across your local area network (LAN). This document describes the required network ports and Windows Firewall configuration.

---

## 1. Network Ports

| Port | Protocol | Purpose | Direction |
| :--- | :--- | :--- | :--- |
| `52820` | UDP | Peer Discovery (Broadcast & mDNS) | Inbound / Outbound |
| `52821` | TCP / WS | Direct P2P File Transfer & Control Plane | Inbound / Outbound |

---

## 2. Windows Defender Firewall Settings
GripDrop runs purely as a standard user (`asInvoker` manifest — **no administrator rights required**). When running GripDrop on Windows for the first time, Windows Defender Firewall may display a prompt asking for permission:
- Ensure **Private networks, such as home or work network** is checked.
- Public networks may be left unchecked unless transferring on public hotspots.

### Manual Firewall Rule (PowerShell Admin)
If the prompt does not appear or traffic is blocked, execute the following commands in an elevated PowerShell session:

```powershell
# Allow UDP Discovery
New-NetFirewallRule -DisplayName "GripDrop Discovery (UDP)" `
    -Direction Inbound `
    -Protocol UDP `
    -LocalPort 52820 `
    -Action Allow

# Allow TCP Peer Transfer
New-NetFirewallRule -DisplayName "GripDrop Transfer (TCP)" `
    -Direction Inbound `
    -Protocol TCP `
    -LocalPort 52821 `
    -Action Allow
```

---

## 3. Router & Wi-Fi Requirements
- **Same Subnet:** Both devices should be connected to the same Wi-Fi router / SSID.
- **Client Isolation:** If discovery fails on hotel, school, or corporate Wi-Fi, ensure "AP Client Isolation" is disabled on the router, or use **Manual IP Entry** in GripDrop.
