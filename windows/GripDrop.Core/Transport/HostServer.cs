namespace GripDrop.Core.Transport;

using System.Net;
using System.Net.Sockets;
using System.Text.Json;
using GripDrop.Core.Crypto;
using GripDrop.Shared.Model;

/// <summary>
/// Direct P2P Host server enforcing:
/// - 16-digit code with 10 minute TTL
/// - Single active pairing (rejects concurrent peers with PEER_BUSY)
/// - Permanent lockout after 10 bad codes until app restart (CODE_MISMATCH / RATE_LIMITED)
/// - Mandatory confirm-tap hook before welcome/auth proceeds
/// </summary>
public sealed class HostServer : IDisposable
{
    public const int DefaultPort = 52821;
    public const int CodeTtlSeconds = 600;
    public const int MaxBadAttempts = 10;

    public int Port { get; private set; }
    public string Code { get; private set; }
    public string DevId { get; }
    public string Name { get; set; }
    public string Salt { get; } = CryptoService.GenerateSalt();
    public bool LoopbackOnly { get; }
    public bool AllowWifiDirect { get; set; } = true;

    public int BadCodeAttempts { get; private set; }
    public bool IsLockedOut { get; private set; }
    public bool IsPaired { get; private set; }
    public SocketConnection? ActiveConnection { get; private set; }

    private DateTimeOffset _codeCreatedAt = DateTimeOffset.UtcNow;
    private TcpListener? _listener;
    private CancellationTokenSource? _cts;

    public bool IsCodeValid => (DateTimeOffset.UtcNow - _codeCreatedAt).TotalSeconds < CodeTtlSeconds;
    public int RemainingTtlSeconds => Math.Max(0, CodeTtlSeconds - (int)(DateTimeOffset.UtcNow - _codeCreatedAt).TotalSeconds);

    /// <summary>
    /// Invoked on incoming hello {devId, name}. Return true if host user taps Confirm, false to decline.
    /// If null, auto-confirms (for automated headless testing).
    /// </summary>
    public Func<string, string, Task<bool>>? ConfirmIncomingPeerAsync { get; set; }

    public event Action<SocketConnection, string>? OnPaired;
    public event Action<string, string>? OnError;
    public event Action? OnPeerLeft;

    public HostServer(
        int port = DefaultPort,
        string? code = null,
        string? devId = null,
        string? name = null,
        bool loopbackOnly = false)
    {
        Port = port;
        Code = code ?? CryptoService.GenerateCode();
        DevId = devId ?? $"win-host-{Environment.TickCount64 % 100000}";
        Name = name ?? Environment.MachineName;
        LoopbackOnly = loopbackOnly;
    }

    public void Start()
    {
        if (_listener != null) return;
        _cts = new CancellationTokenSource();
        var bindAddr = LoopbackOnly ? IPAddress.Loopback : IPAddress.Any;
        _listener = new TcpListener(bindAddr, Port);
        _listener.Start();
        Port = ((IPEndPoint)_listener.LocalEndpoint).Port;

        _ = Task.Run(() => AcceptLoopAsync(_cts.Token), _cts.Token);
    }

    private async Task AcceptLoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested && _listener != null)
        {
            try
            {
                var client = await _listener.AcceptTcpClientAsync(ct).ConfigureAwait(false);
                _ = Task.Run(() => HandleClientAsync(client, ct), ct);
            }
            catch (OperationCanceledException) { break; }
            catch { if (ct.IsCancellationRequested) break; }
        }
    }

    private async Task HandleClientAsync(TcpClient client, CancellationToken ct)
    {
        var conn = new SocketConnection(client, CryptoService.RoleHost);

        if (IsLockedOut)
        {
            await conn.SendPlainAsync(new ErrorMessage(ErrorCode.RATE_LIMITED, "Host permanently locked out after 10 bad attempts."), ct).ConfigureAwait(false);
            await Task.Delay(40, ct).ConfigureAwait(false);
            conn.Dispose();
            return;
        }

        if (IsPaired || ActiveConnection != null)
        {
            await conn.SendPlainAsync(new ErrorMessage(ErrorCode.PEER_BUSY, "Host is actively paired with another peer."), ct).ConfigureAwait(false);
            await Task.Delay(40, ct).ConfigureAwait(false);
            conn.Dispose();
            return;
        }

        ActiveConnection = conn;
        string? peerSalt = null;
        string peerDevId = "unknown";
        string peerName = "Peer";

        try
        {
            while (!ct.IsCancellationRequested && conn.IsConnected)
            {
                string raw = await conn.ReceiveRawJsonAsync(ct).ConfigureAwait(false);
                using var doc = JsonDocument.Parse(raw);
                string? type = doc.RootElement.TryGetProperty("type", out var tEl) ? tEl.GetString() : null;

                if (type == "hello")
                {
                    if (!IsCodeValid)
                    {
                        await conn.SendPlainAsync(new ErrorMessage(ErrorCode.CODE_MISMATCH, "Host 16-digit code has expired."), ct).ConfigureAwait(false);
                        conn.Dispose();
                        ActiveConnection = null;
                        return;
                    }

                    peerSalt = doc.RootElement.GetProperty("salt").GetString() ?? "";
                    peerDevId = doc.RootElement.GetProperty("devId").GetString() ?? "unknown";
                    peerName = doc.RootElement.GetProperty("name").GetString() ?? "Peer";

                    if (ConfirmIncomingPeerAsync != null)
                    {
                        bool approved = await ConfirmIncomingPeerAsync(peerDevId, peerName).ConfigureAwait(false);
                        if (!approved)
                        {
                            await conn.SendPlainAsync(new ErrorMessage(ErrorCode.PEER_BUSY, "Pairing declined by host user."), ct).ConfigureAwait(false);
                            conn.Dispose();
                            ActiveConnection = null;
                            return;
                        }
                    }

                    await conn.SendPlainAsync(new WelcomeMessage(DevId, Name, Salt, RemainingTtlSeconds), ct).ConfigureAwait(false);
                }
                else if (type == "auth_verify")
                {
                    string candidate = doc.RootElement.GetProperty("code").GetString() ?? "";
                    if (candidate != Code)
                    {
                        BadCodeAttempts++;
                        if (BadCodeAttempts >= MaxBadAttempts)
                        {
                            IsLockedOut = true;
                            await conn.SendPlainAsync(new ErrorMessage(ErrorCode.CODE_MISMATCH, "Lockout at attempt 10."), ct).ConfigureAwait(false);
                            OnError?.Invoke("CODE_MISMATCH", "Host permanently locked out after 10 bad attempts.");
                        }
                        else
                        {
                            await conn.SendPlainAsync(new ErrorMessage(ErrorCode.CODE_MISMATCH, $"Invalid code. Attempt {BadCodeAttempts} of {MaxBadAttempts}."), ct).ConfigureAwait(false);
                            OnError?.Invoke("CODE_MISMATCH", $"Invalid code attempt {BadCodeAttempts} of {MaxBadAttempts}.");
                        }
                        ActiveConnection = null;
                        await Task.Delay(40, ct).ConfigureAwait(false);
                        conn.Dispose();
                        return;
                    }

                    byte[] key = CryptoService.DeriveSessionKey(Code, Salt, peerSalt ?? "");
                    conn.SetSessionKey(key);
                    IsPaired = true;
                    BadCodeAttempts = 0;

                    await conn.SendEncryptedAsync(new HeartbeatAckMessage(), ct).ConfigureAwait(false);
                    OnPaired?.Invoke(conn, peerName);
                    return; // Hand socket over to transfer receiver loop
                }
                else if (type == "wifi_verify")
                {
                    if (!AllowWifiDirect)
                    {
                        await conn.SendPlainAsync(new ErrorMessage(ErrorCode.PEER_BUSY, "Host requires 16-digit pairing key."), ct).ConfigureAwait(false);
                        ActiveConnection = null;
                        await Task.Delay(40, ct).ConfigureAwait(false);
                        conn.Dispose();
                        return;
                    }
                    string joinDevId = doc.RootElement.TryGetProperty("devId", out var jdEl)
                        ? (jdEl.GetString() ?? peerDevId)
                        : peerDevId;
                    byte[] key = CryptoService.DeriveWifiSessionKey(DevId, joinDevId, Salt, peerSalt ?? "");
                    conn.SetSessionKey(key);
                    IsPaired = true;
                    BadCodeAttempts = 0;

                    await conn.SendEncryptedAsync(new HeartbeatAckMessage(), ct).ConfigureAwait(false);
                    OnPaired?.Invoke(conn, peerName);
                    return;
                }
            }
        }
        catch (Exception ex)
        {
            if (!ct.IsCancellationRequested)
            {
                OnError?.Invoke("PEER_LEFT", ex.Message);
                OnPeerLeft?.Invoke();
            }
            if (ActiveConnection == conn)
            {
                ActiveConnection = null;
                IsPaired = false;
            }
            conn.Dispose();
        }
    }

    public void Stop()
    {
        _cts?.Cancel();
        _cts?.Dispose();
        _cts = null;
        try { _listener?.Stop(); } catch { }
        _listener = null;
        try { ActiveConnection?.Dispose(); } catch { }
        ActiveConnection = null;
        IsPaired = false;
    }

    public void Dispose() => Stop();
}
