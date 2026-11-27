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
    DateTimeOffset LastSeen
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

    private UdpClient? _udpClient;
    private CancellationTokenSource? _cts;

    public event Action<DiscoveredPeer>? PeerDiscovered;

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
                string ip = result.RemoteEndPoint.Address.ToString();

                PeerDiscovered?.Invoke(new DiscoveredPeer(name, ip, port, fp, DateTimeOffset.UtcNow));
            }
            catch (OperationCanceledException) { break; }
            catch { }
        }
    }

    private async Task BroadcastLoopAsync(CancellationToken ct)
    {
        var endpoint = new IPEndPoint(IPAddress.Broadcast, DiscoveryPort);
        while (!ct.IsCancellationRequested && _udpClient != null)
        {
            try
            {
                string payload = JsonSerializer.Serialize(new
                {
                    name = DeviceName,
                    port = TcpPort,
                    fingerprint = Fingerprint
                });
                byte[] data = Encoding.UTF8.GetBytes(payload);
                await _udpClient.SendAsync(data, data.Length, endpoint).ConfigureAwait(false);
            }
            catch (OperationCanceledException) { break; }
            catch { }

            try { await Task.Delay(2000, ct).ConfigureAwait(false); }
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
