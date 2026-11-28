namespace GripDrop.Core.Transport;

using System.Net.Sockets;
using System.Text.Json;
using GripDrop.Core.Crypto;
using GripDrop.Shared.Model;

/// <summary>
/// Direct P2P Joiner client handling hello/welcome handshake,
/// mandatory confirm-tap callback, and 16-digit code HKDF key verification.
/// </summary>
public sealed class JoinerClient : IDisposable
{
    public string HostIp { get; }
    public int HostPort { get; }
    public string DevId { get; }
    public string Name { get; set; }
    public string Salt { get; } = CryptoService.GenerateSalt();

    public SocketConnection? Connection { get; private set; }
    public string? HostSalt { get; private set; }
    public string? HostDevId { get; private set; }
    public string? HostName { get; private set; }
    public bool IsPaired { get; private set; }

    public JoinerClient(
        string hostIp,
        int hostPort = HostServer.DefaultPort,
        string? devId = null,
        string? name = null)
    {
        HostIp = hostIp;
        HostPort = hostPort;
        DevId = devId ?? $"win-joiner-{Environment.TickCount64 % 100000}";
        Name = name ?? Environment.MachineName;
    }

    public async Task<SocketConnection> ConnectAndHandshakeAsync(
        Func<string, string, Task<bool>>? confirmHostAsync = null,
        CancellationToken ct = default)
    {
        if (string.IsNullOrWhiteSpace(HostIp))
            throw new ArgumentException("Target Host IP is empty. Select a discovered peer or enter its LAN IP.");

        var tcp = new TcpClient();
        using var timeoutCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
        timeoutCts.CancelAfter(TimeSpan.FromSeconds(6));
        try
        {
            await tcp.ConnectAsync(HostIp.Trim(), HostPort, timeoutCts.Token).ConfigureAwait(false);
        }
        catch (OperationCanceledException) when (!ct.IsCancellationRequested)
        {
            tcp.Dispose();
            throw new TimeoutException($"Host {HostIp}:{HostPort} did not respond within 6s. Confirm Host Mode is running and port {HostPort} is reachable on LAN.");
        }
        catch (SocketException sex)
        {
            tcp.Dispose();
            throw new SocketException(sex.ErrorCode);
        }

        var conn = new SocketConnection(tcp, CryptoService.RoleJoiner);
        Connection = conn;

        // 1. Send plain hello
        await conn.SendPlainAsync(new HelloMessage(DevId, Name, Salt), ct).ConfigureAwait(false);

        // 2. Receive welcome or early error
        var msg = await conn.ReceiveMessageAsync(ct).ConfigureAwait(false);
        if (msg is ErrorMessage err)
            throw new ProtocolException(err.Code.ToString(), err.Detail ?? "Host rejected handshake");

        if (msg is not WelcomeMessage welcome)
            throw new InvalidOperationException($"Expected welcome, got {msg?.GetType().Name ?? "null"}");

        HostSalt = welcome.Salt;
        HostDevId = welcome.DevId;
        HostName = welcome.Name;

        if (confirmHostAsync != null)
        {
            bool confirmed = await confirmHostAsync(HostDevId, HostName).ConfigureAwait(false);
            if (!confirmed)
            {
                conn.Dispose();
                Connection = null;
                throw new OperationCanceledException("Pairing declined by user.");
            }
        }

        return conn;
    }

    public async Task SubmitCodeAsync(string code, CancellationToken ct = default)
    {
        var conn = Connection ?? throw new InvalidOperationException("Must connect and handshake first");
        var hostSalt = HostSalt ?? throw new InvalidOperationException("Missing host salt");

        byte[] key = CryptoService.DeriveSessionKey(code, hostSalt, Salt);
        conn.SetSessionKey(key);

        string verifyJson = JsonSerializer.Serialize(new { type = "auth_verify", code });
        await conn.SendPlainJsonAsync(verifyJson, ct).ConfigureAwait(false);

        var response = await conn.ReceiveMessageAsync(ct).ConfigureAwait(false);
        if (response is ErrorMessage err)
            throw new ProtocolException(err.Code.ToString(), err.Detail ?? "Authentication failed");

        if (response is not HeartbeatAckMessage)
            throw new InvalidOperationException($"Expected heartbeat_ack, got {response?.GetType().Name ?? "null"}");

        IsPaired = true;
    }

    public async Task SubmitWifiPairAsync(CancellationToken ct = default)
    {
        var conn = Connection ?? throw new InvalidOperationException("Must connect and handshake first");
        var hostSalt = HostSalt ?? throw new InvalidOperationException("Missing host salt");
        string hDevId = HostDevId ?? "Host";

        byte[] key = CryptoService.DeriveWifiSessionKey(hDevId, DevId, hostSalt, Salt);
        conn.SetSessionKey(key);

        string verifyJson = JsonSerializer.Serialize(new { type = "wifi_verify", devId = DevId });
        await conn.SendPlainJsonAsync(verifyJson, ct).ConfigureAwait(false);

        var response = await conn.ReceiveMessageAsync(ct).ConfigureAwait(false);
        if (response is ErrorMessage err)
            throw new ProtocolException(err.Code.ToString(), err.Detail ?? "Common Wi-Fi pairing failed");

        if (response is not HeartbeatAckMessage)
            throw new InvalidOperationException($"Expected heartbeat_ack, got {response?.GetType().Name ?? "null"}");

        IsPaired = true;
    }

    public void Disconnect()
    {
        try { Connection?.Dispose(); } catch { }
        Connection = null;
        IsPaired = false;
    }

    public void Dispose() => Disconnect();
}

public sealed class ProtocolException : Exception
{
    public string ErrorCode { get; }

    public ProtocolException(string errorCode, string message) : base($"{errorCode}: {message}")
    {
        ErrorCode = errorCode;
    }
}
