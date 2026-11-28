namespace GripDrop.Core.Transport;

using System.Buffers.Binary;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using System.Threading.Channels;
using GripDrop.Core.Crypto;
using GripDrop.Shared.Model;

/// <summary>
/// Manages length-prefixed framing, AES-256-GCM encryption, and JSON message I/O
/// over a direct P2P TCP socket. Thread-safe for 4-stream parallel writes.
/// </summary>
public sealed class SocketConnection : IDisposable
{
    private readonly TcpClient _client;
    private readonly NetworkStream _stream;
    private readonly SemaphoreSlim _sendLock = new(1, 1);
    private readonly SemaphoreSlim _recvLock = new(1, 1);

    private byte[]? _sessionKey;
    private long _sendCounter = 1L;
    private long _lastRecvCounter = 0L;
    private bool _disposed;

    private bool _demuxActive;
    private CancellationTokenSource? _demuxCts;
    private readonly Channel<GripDropMessage> _senderChannel = Channel.CreateUnbounded<GripDropMessage>();
    private readonly Channel<GripDropMessage> _receiverChannel = Channel.CreateUnbounded<GripDropMessage>();

    public int Role { get; }
    public bool IsEncrypted => _sessionKey != null;
    public bool IsConnected => !_disposed && _client.Connected;

    public event Action<string, string, long>? GrabControlReceived;

    public Task SendGrabHoldAsync(string fileName, long fileSize, CancellationToken ct = default)
    {
        string json = JsonSerializer.Serialize(new { type = "grab_hold", fileName, fileSize });
        return SendEncryptedJsonAsync(json, ct);
    }

    public Task SendGrabCancelAsync(CancellationToken ct = default)
        => SendEncryptedJsonAsync("""{"type":"grab_cancel"}""", ct);

    public Task SendGrabDropAsync(CancellationToken ct = default)
        => SendEncryptedJsonAsync("""{"type":"grab_drop"}""", ct);

    public Task SendGrabDeclinedAsync(string reason = "No staged file on sender", CancellationToken ct = default)
    {
        string json = JsonSerializer.Serialize(new { type = "grab_declined", fileName = reason, fileSize = 0L });
        return SendEncryptedJsonAsync(json, ct);
    }

    public SocketConnection(TcpClient client, int role = CryptoService.RoleJoiner)
    {
        _client = client;
        _client.NoDelay = true;
        _stream = client.GetStream();
        Role = role;
    }

    public void SetSessionKey(byte[] key)
    {
        if (key.Length != CryptoService.KeyLen)
            throw new ArgumentException("Session key must be 32 bytes", nameof(key));
        _sessionKey = key.ToArray();
    }

    public async Task SendPlainJsonAsync(string json, CancellationToken ct = default)
    {
        byte[] utf8 = Encoding.UTF8.GetBytes(json);
        byte[] frame = CryptoService.PackPlainFrame(utf8);
        await _sendLock.WaitAsync(ct).ConfigureAwait(false);
        try
        {
            await _stream.WriteAsync(frame, ct).ConfigureAwait(false);
            await _stream.FlushAsync(ct).ConfigureAwait(false);
        }
        finally
        {
            _sendLock.Release();
        }
    }

    public Task SendPlainAsync(GripDropMessage msg, CancellationToken ct = default)
    {
        string json = GripDropProtocol.Encode(msg);
        return SendPlainJsonAsync(json, ct);
    }

    public async Task SendEncryptedJsonAsync(string json, CancellationToken ct = default)
    {
        byte[] key = _sessionKey ?? throw new InvalidOperationException("Session key not established");
        byte[] utf8 = Encoding.UTF8.GetBytes(json);

        await _sendLock.WaitAsync(ct).ConfigureAwait(false);
        try
        {
            long counter = _sendCounter++;
            byte[] frame = CryptoService.PackEncryptedFrame(utf8, key, Role, counter);
            await _stream.WriteAsync(frame, ct).ConfigureAwait(false);
            await _stream.FlushAsync(ct).ConfigureAwait(false);
        }
        finally
        {
            _sendLock.Release();
        }
    }

    public Task SendEncryptedAsync(GripDropMessage msg, CancellationToken ct = default)
    {
        string json = GripDropProtocol.Encode(msg);
        return SendEncryptedJsonAsync(json, ct);
    }

    public async Task<string> ReceiveRawJsonAsync(CancellationToken ct = default)
    {
        await _recvLock.WaitAsync(ct).ConfigureAwait(false);
        try
        {
            byte[] lenBuf = new byte[4];
            await ReadExactAsync(_stream, lenBuf, ct).ConfigureAwait(false);
            int payloadLen = BinaryPrimitives.ReadInt32BigEndian(lenBuf);

            if (payloadLen <= 0 || payloadLen > 32 * 1024 * 1024)
                throw new InvalidDataException($"Invalid frame length: {payloadLen}");

            byte[] framePayload = new byte[payloadLen];
            await ReadExactAsync(_stream, framePayload, ct).ConfigureAwait(false);

            // Plaintext JSON starts with '{' (0x7B)
            if (framePayload.Length > 0 && framePayload[0] == 0x7B)
            {
                return Encoding.UTF8.GetString(framePayload);
            }

            if (_sessionKey != null)
            {
                if (framePayload.Length < CryptoService.NonceLen + CryptoService.TagLen)
                    throw new InvalidDataException("Encrypted frame too short");

                int senderRole = BinaryPrimitives.ReadInt32BigEndian(framePayload.AsSpan(0, 4));
                long counter = BinaryPrimitives.ReadInt64BigEndian(framePayload.AsSpan(4, 8));
                int expectedPeerRole = Role == CryptoService.RoleHost ? CryptoService.RoleJoiner : CryptoService.RoleHost;
                if (senderRole != expectedPeerRole || counter <= _lastRecvCounter)
                    throw new System.Security.SecurityException("REPLAY_DETECTED: Invalid nonce role or replayed counter");

                byte[] plaintext = CryptoService.UnpackEncryptedFrame(framePayload, _sessionKey);
                _lastRecvCounter = counter;
                return Encoding.UTF8.GetString(plaintext);
            }

            return Encoding.UTF8.GetString(framePayload);
        }
        finally
        {
            _recvLock.Release();
        }
    }

    public async Task<GripDropMessage?> ReceiveMessageAsync(CancellationToken ct = default)
    {
        string json = await ReceiveRawJsonAsync(ct).ConfigureAwait(false);
        return DecodeMessageSafe(json);
    }

    /// <summary>
    /// Starts a single sequential background reader pump after pairing so concurrent
    /// ChunkSender and ChunkReceiver tasks never deadlock or steal each other's frames.
    /// </summary>
    public void StartSessionDemux()
    {
        if (_demuxActive || _disposed) return;
        _demuxActive = true;
        _demuxCts = new CancellationTokenSource();
        var ct = _demuxCts.Token;

        _ = Task.Run(async () =>
        {
            Exception? fatal = null;
            try
            {
                while (!ct.IsCancellationRequested && IsConnected)
                {
                    string json = await ReceiveRawJsonAsync(ct).ConfigureAwait(false);
                    if (TryDispatchGrabControl(json))
                        continue;

                    var msg = DecodeMessageSafe(json);
                    if (msg == null) continue;

                    switch (msg)
                    {
                        case AcceptMessage:
                        case ResumeMessage:
                        case RejectMessage:
                        case AckMessage:
                            _senderChannel.Writer.TryWrite(msg);
                            break;
                        case HeartbeatMessage:
                            try { await SendEncryptedAsync(new HeartbeatAckMessage(), ct).ConfigureAwait(false); } catch { }
                            break;
                        case HeartbeatAckMessage:
                            break;
                        case ErrorMessage:
                            _senderChannel.Writer.TryWrite(msg);
                            _receiverChannel.Writer.TryWrite(msg);
                            break;
                        default:
                            _receiverChannel.Writer.TryWrite(msg);
                            break;
                    }
                }
            }
            catch (OperationCanceledException) { }
            catch (Exception ex) { fatal = ex; }
            finally
            {
                _senderChannel.Writer.TryComplete(fatal);
                _receiverChannel.Writer.TryComplete(fatal);
            }
        }, ct);
    }

    public async Task<GripDropMessage?> ReceiveForSenderAsync(CancellationToken ct = default) =>
        _demuxActive ? await _senderChannel.Reader.ReadAsync(ct).ConfigureAwait(false)
                     : await ReceiveMessageAsync(ct).ConfigureAwait(false);

    public async Task<GripDropMessage?> ReceiveForReceiverAsync(CancellationToken ct = default) =>
        _demuxActive ? await _receiverChannel.Reader.ReadAsync(ct).ConfigureAwait(false)
                     : await ReceiveMessageAsync(ct).ConfigureAwait(false);

    public static GripDropMessage? DecodeMessageSafe(string json)
    {
        try
        {
            return GripDropProtocol.Decode(json);
        }
        catch (JsonException)
        {
            // Fallback in case "type" discriminator was not placed first by sender
            using var doc = JsonDocument.Parse(json);
            if (!doc.RootElement.TryGetProperty("type", out var typeProp))
                throw;

            string? typeVal = typeProp.GetString();
            var opts = new JsonSerializerOptions
            {
                PropertyNamingPolicy = JsonNamingPolicy.CamelCase
            };
            return typeVal switch
            {
                "hello" => doc.RootElement.Deserialize<HelloMessage>(opts),
                "welcome" => doc.RootElement.Deserialize<WelcomeMessage>(opts),
                "offer" => doc.RootElement.Deserialize<OfferMessage>(opts),
                "accept" => doc.RootElement.Deserialize<AcceptMessage>(opts),
                "reject" => doc.RootElement.Deserialize<RejectMessage>(opts),
                "chunk" => doc.RootElement.Deserialize<ChunkMessage>(opts),
                "ack" => doc.RootElement.Deserialize<AckMessage>(opts),
                "progress" => doc.RootElement.Deserialize<ProgressMessage>(opts),
                "pause" => doc.RootElement.Deserialize<PauseMessage>(opts),
                "resume" => doc.RootElement.Deserialize<ResumeMessage>(opts),
                "cancel" => doc.RootElement.Deserialize<CancelMessage>(opts),
                "done" => doc.RootElement.Deserialize<DoneMessage>(opts),
                "error" => doc.RootElement.Deserialize<ErrorMessage>(opts),
                "leave" => doc.RootElement.Deserialize<LeaveMessage>(opts),
                "heartbeat" => new HeartbeatMessage(),
                "heartbeat_ack" => new HeartbeatAckMessage(),
                _ => null
            };
        }
    }

    private bool TryDispatchGrabControl(string json)
    {
        try
        {
            using var doc = JsonDocument.Parse(json);
            if (!doc.RootElement.TryGetProperty("type", out var typeProp))
                return false;

            string? typeVal = typeProp.GetString();
            if (typeVal is not ("grab_hold" or "grab_cancel" or "grab_drop" or "grab_declined"))
                return false;

            string fileName = doc.RootElement.TryGetProperty("fileName", out var fnProp)
                ? (fnProp.GetString() ?? "")
                : "";
            long fileSize = doc.RootElement.TryGetProperty("fileSize", out var fsProp) && fsProp.TryGetInt64(out long sz)
                ? sz
                : 0L;

            GrabControlReceived?.Invoke(typeVal, fileName, fileSize);
            return true;
        }
        catch
        {
            return false;
        }
    }

    private static async Task ReadExactAsync(NetworkStream stream, byte[] buffer, CancellationToken ct)
    {
        int offset = 0;
        while (offset < buffer.Length)
        {
            int read = await stream.ReadAsync(buffer.AsMemory(offset, buffer.Length - offset), ct).ConfigureAwait(false);
            if (read == 0)
                throw new EndOfStreamException("Peer closed the TCP connection");
            offset += read;
        }
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;
        try { _demuxCts?.Cancel(); } catch { }
        try { _demuxCts?.Dispose(); } catch { }
        _senderChannel.Writer.TryComplete();
        _receiverChannel.Writer.TryComplete();
        try { _stream.Dispose(); } catch { }
        try { _client.Dispose(); } catch { }
        _sendLock.Dispose();
        _recvLock.Dispose();
    }
}
