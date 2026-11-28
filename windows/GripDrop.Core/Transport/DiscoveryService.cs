namespace GripDrop.Core.Transport;

using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using GripDrop.Core.Crypto;

public sealed record DiscoveredPeer(
    string Name,
    string Ip,
    int Port,
    string Fingerprint,
    DateTimeOffset LastSeen,
    bool IsHosting = false,
    string KeyTag = "",
    bool AllowsWifiDirect = true
);

/// <summary>
/// UDP broadcast discovery service on port 52820 advertising { name, port, fingerprint }.
/// Respects --loopback mode by suppressing LAN broadcasts.
/// </summary>
public sealed class DiscoveryService : IDisposable
{
    public const int DefaultDiscoveryPort = 52820;

    public string DeviceName { get; set; }
    public int TcpPort { get; }
    public int DiscoveryPort { get; }
    public bool LoopbackMode { get; }
    public string Fingerprint { get; } = CryptoService.GenerateSalt()[..12];

    private volatile bool _isHosting;
    private volatile string _activeKeyTag = "";
    private volatile bool _allowsWifiDirect = true;

    private UdpClient? _udpClient;
    private CancellationTokenSource? _cts;

    public event Action<DiscoveredPeer>? PeerDiscovered;

    public void SetHostingState(bool isHosting, string? keyCode = null, bool allowsWifiDirect = true)
    {
        _isHosting = isHosting;
        _activeKeyTag = isHosting && !string.IsNullOrWhiteSpace(keyCode) ? CryptoService.ComputeKeyTag(keyCode) : "";
        _allowsWifiDirect = allowsWifiDirect;
    }

    public DiscoveryService(
        string deviceName,
        int tcpPort = 52821,
        int discoveryPort = DefaultDiscoveryPort,
        bool loopbackMode = false)
    {
        DeviceName = deviceName;
        TcpPort = tcpPort;
        DiscoveryPort = discoveryPort;
        LoopbackMode = loopbackMode;
    }

    public void Start()
    {
        if (_cts != null) return;
        _cts = new CancellationTokenSource();
        var token = _cts.Token;

        if (LoopbackMode)
        {
            // Dev fallback: no LAN broadcast in --loopback mode
            return;
        }

        try
        {
            _udpClient = new UdpClient();
            _udpClient.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
            _udpClient.Client.Bind(new IPEndPoint(IPAddress.Any, DiscoveryPort));
            _udpClient.EnableBroadcast = true;

            _ = Task.Run(() => ListenLoopAsync(token), token);
            _ = Task.Run(() => BroadcastLoopAsync(token), token);
        }
        catch
        {
            // Non-fatal: manual IP entry remains available if port 52820 is busy or blocked
        }
    }

    private async Task ListenLoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested && _udpClient != null)
        {
            try
            {
                var result = await _udpClient.ReceiveAsync(ct).ConfigureAwait(false);
                string json = Encoding.UTF8.GetString(result.Buffer);
                using var doc = JsonDocument.Parse(json);
                var root = doc.RootElement;

                string? fp = root.TryGetProperty("fingerprint", out var fpEl) ? fpEl.GetString() : null;
                if (string.IsNullOrEmpty(fp) || fp == Fingerprint)
                    continue;

                string name = root.TryGetProperty("name", out var nameEl) ? (nameEl.GetString() ?? "Unknown") : "Unknown";
                int port = root.TryGetProperty("port", out var portEl) && portEl.TryGetInt32(out int p) ? p : 52821;
                bool hosting = root.TryGetProperty("hosting", out var hostEl) && hostEl.ValueKind == JsonValueKind.True;
                string keyTag = root.TryGetProperty("keyTag", out var ktEl) ? (ktEl.GetString() ?? "") : "";
                bool wifiDirect = !root.TryGetProperty("wifiDirect", out var wdEl) || wdEl.ValueKind != JsonValueKind.False;
                string ip = result.RemoteEndPoint.Address.ToString();

                PeerDiscovered?.Invoke(new DiscoveredPeer(name, ip, port, fp, DateTimeOffset.UtcNow, hosting, keyTag, wifiDirect));
            }
            catch (OperationCanceledException) { break; }
            catch { }
        }
    }

    private static List<IPEndPoint> GetBroadcastEndpoints(int port)
    {
        var endpoints = new List<IPEndPoint>();
        try
        {
            foreach (var ni in System.Net.NetworkInformation.NetworkInterface.GetAllNetworkInterfaces())
            {
                if (ni.OperationalStatus != System.Net.NetworkInformation.OperationalStatus.Up ||
                    ni.NetworkInterfaceType == System.Net.NetworkInformation.NetworkInterfaceType.Loopback)
                    continue;

                string desc = $"{ni.Name} {ni.Description}";
                if (desc.Contains("vEthernet", StringComparison.OrdinalIgnoreCase) ||
                    desc.Contains("WSL", StringComparison.OrdinalIgnoreCase) ||
                    desc.Contains("VirtualBox", StringComparison.OrdinalIgnoreCase) ||
                    desc.Contains("VMware", StringComparison.OrdinalIgnoreCase))
                    continue;

                foreach (var ua in ni.GetIPProperties().UnicastAddresses)
                {
                    if (ua.Address.AddressFamily != AddressFamily.InterNetwork || IPAddress.IsLoopback(ua.Address))
                        continue;

                    byte[] ipBytes = ua.Address.GetAddressBytes();
                    byte[]? maskBytes = ua.IPv4Mask?.GetAddressBytes();
                    if (maskBytes != null && maskBytes.Length == 4)
                    {
                        byte[] bcast = new byte[4];
                        for (int i = 0; i < 4; i++) bcast[i] = (byte)(ipBytes[i] | ~maskBytes[i]);
                        endpoints.Add(new IPEndPoint(new IPAddress(bcast), port));
                    }
                }
            }
        }
        catch { }

        endpoints.Add(new IPEndPoint(IPAddress.Broadcast, port));
        return endpoints.Distinct().ToList();
    }

    private async Task BroadcastLoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested && _udpClient != null)
        {
            try
            {
                string payload = JsonSerializer.Serialize(new
                {
                    name = DeviceName,
                    port = TcpPort,
                    fingerprint = Fingerprint,
                    hosting = _isHosting,
                    keyTag = _activeKeyTag,
                    wifiDirect = _allowsWifiDirect
                });
                byte[] data = Encoding.UTF8.GetBytes(payload);
                foreach (var ep in GetBroadcastEndpoints(DiscoveryPort))
                {
                    try { await _udpClient.SendAsync(data, data.Length, ep).ConfigureAwait(false); }
                    catch { }
                }
            }
            catch (OperationCanceledException) { break; }
            catch { }

            try { await Task.Delay(1500, ct).ConfigureAwait(false); }
            catch (OperationCanceledException) { break; }
        }
    }

    public void Dispose()
    {
        _cts?.Cancel();
        _cts?.Dispose();
        _cts = null;
        try { _udpClient?.Dispose(); } catch { }
        _udpClient = null;
    }
}
