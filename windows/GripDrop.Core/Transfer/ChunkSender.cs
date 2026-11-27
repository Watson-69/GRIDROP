namespace GripDrop.Core.Transfer;

using System.Collections.Concurrent;
using System.Diagnostics;
using System.Security.Cryptography;
using GripDrop.Core.Transport;
using GripDrop.Shared.Model;

public sealed record TransferProgressInfo(
    string FileId,
    string FileName,
    string Direction,
    double Percent,
    long BytesTransferred,
    long TotalBytes,
    double BytesPerSecond,
    string Status
);

/// <summary>
/// Streams files in 512 KB chunks using a 4-parallel sliding-window ACK protocol.
/// Never buffers the whole file in memory; supports pause/resume/cancel and offset resume.
/// </summary>
public sealed class ChunkSender
{
    public const int ChunkSize = 512 * 1024; // 512 KB
    public const int ParallelWindow = 4;

    private readonly SocketConnection _connection;
    private readonly string _filePath;

    private volatile bool _isPaused;
    private volatile bool _isCancelled;

    public string FileId { get; }
    public string FileName { get; }
    public long FileSize { get; }
    public string MimeType { get; }

    public event Action<TransferProgressInfo>? ProgressChanged;

    public ChunkSender(
        SocketConnection connection,
        string filePath,
        string? fileId = null,
        string? mimeType = null)
    {
        _connection = connection;
        _filePath = filePath;
        var info = new FileInfo(filePath);
        if (!info.Exists) throw new FileNotFoundException("Source file not found", filePath);

        FileId = fileId ?? $"f-{Guid.NewGuid():N}"[..16];
        FileName = info.Name;
        FileSize = info.Length;
        MimeType = mimeType ?? GetMimeType(info.Extension);
    }

    public async Task<string> SendAsync(long startOffset = 0, CancellationToken ct = default)
    {
        // 1. Compute SHA-256 by streaming (never buffering entire file)
        string fileSha256 = await ComputeFileSha256Async(_filePath, ct).ConfigureAwait(false);
        int totalChunks = FileSize == 0 ? 0 : (int)Math.Ceiling((double)FileSize / ChunkSize);

        // 2. Send Offer
        await _connection.SendEncryptedAsync(
            new OfferMessage(FileId, FileName, FileSize, MimeType, fileSha256, totalChunks),
            ct
        ).ConfigureAwait(false);

        // 3. Wait for Accept / Reject / Resume
        long effectiveOffset = startOffset;
        while (true)
        {
            var resp = await _connection.ReceiveForSenderAsync(ct).ConfigureAwait(false);
            switch (resp)
            {
                case AcceptMessage acc when acc.FileId == FileId:
                    goto StartStreaming;
                case ResumeMessage res when res.FileId == FileId:
                    effectiveOffset = res.Offset;
                    goto StartStreaming;
                case RejectMessage rej when rej.FileId == FileId:
                    throw new ProtocolException("REJECTED", rej.Reason ?? "Peer rejected offer");
                case ErrorMessage err:
                    throw new ProtocolException(err.Code.ToString(), err.Detail ?? "Peer error");
            }
        }

    StartStreaming:
        int startSeq = (int)(effectiveOffset / ChunkSize);
        if (totalChunks == 0)
        {
            await _connection.SendEncryptedAsync(new DoneMessage(FileId, fileSha256), ct).ConfigureAwait(false);
            ReportProgress(100.0, 0, 0, "done");
            return fileSha256;
        }

        var ackedSeq = new ConcurrentDictionary<int, bool>();
        var inFlight = new ConcurrentDictionary<int, bool>();
        var allAckedEvent = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
        long bytesSentCount = (long)startSeq * ChunkSize;
        var sw = Stopwatch.StartNew();

        // Background ACK listener loop
        var ackTask = Task.Run(async () =>
        {
            try
            {
                while (ackedSeq.Count < (totalChunks - startSeq) && !ct.IsCancellationRequested && !_isCancelled)
                {
                    var msg = await _connection.ReceiveForSenderAsync(ct).ConfigureAwait(false);
                    switch (msg)
                    {
                        case AckMessage ack when ack.FileId == FileId:
                            if (ackedSeq.TryAdd(ack.Seq, true))
                            {
                                inFlight.TryRemove(ack.Seq, out _);
                                long ackedBytes = Math.Min(FileSize, (long)(startSeq + ackedSeq.Count) * ChunkSize);
                                double pct = FileSize > 0 ? Math.Min(100.0, ackedBytes * 100.0 / FileSize) : 100.0;
                                double bps = sw.Elapsed.TotalSeconds > 0.05 ? (ackedBytes - effectiveOffset) / sw.Elapsed.TotalSeconds : 0;
                                ReportProgress(pct, ackedBytes, bps, _isPaused ? "paused" : "sending");
                            }
                            break;
                        case PauseMessage pause when pause.FileId == FileId:
                            _isPaused = true;
                            break;
                        case ResumeMessage res when res.FileId == FileId:
                            _isPaused = false;
                            break;
                        case CancelMessage cancel when cancel.FileId == FileId:
                            _isCancelled = true;
                            allAckedEvent.TrySetException(new OperationCanceledException("Transfer cancelled by peer"));
                            return;
                        case ErrorMessage err:
                            allAckedEvent.TrySetException(new ProtocolException(err.Code.ToString(), err.Detail ?? "Peer error"));
                            return;
                    }
                }
                allAckedEvent.TrySetResult(true);
            }
            catch (Exception ex)
            {
                allAckedEvent.TrySetException(ex);
            }
        }, ct);

        // Stream chunks with 4-parallel sliding window
        using var fs = new FileStream(_filePath, FileMode.Open, FileAccess.Read, FileShare.Read, ChunkSize, useAsync: true);
        byte[] buffer = new byte[ChunkSize];

        int nextSeq = startSeq;
        while (nextSeq < totalChunks || !inFlight.IsEmpty)
        {
            ct.ThrowIfCancellationRequested();
            if (_isCancelled) throw new OperationCanceledException("Transfer cancelled");

            while (_isPaused && !_isCancelled && !ct.IsCancellationRequested)
            {
                await Task.Delay(100, ct).ConfigureAwait(false);
            }

            while (inFlight.Count < ParallelWindow && nextSeq < totalChunks && !_isPaused && !_isCancelled)
            {
                int seq = nextSeq++;
                long offset = (long)seq * ChunkSize;
                fs.Seek(offset, SeekOrigin.Begin);

                int toRead = (int)Math.Min(ChunkSize, FileSize - offset);
                int totalRead = 0;
                while (totalRead < toRead)
                {
                    int r = await fs.ReadAsync(buffer.AsMemory(totalRead, toRead - totalRead), ct).ConfigureAwait(false);
                    if (r == 0) break;
                    totalRead += r;
                }

                string b64 = Convert.ToBase64String(buffer, 0, totalRead);
                inFlight.TryAdd(seq, true);
                bytesSentCount += totalRead;

                await _connection.SendEncryptedAsync(new ChunkMessage(FileId, seq, offset, b64), ct).ConfigureAwait(false);
            }

            if (allAckedEvent.Task.IsFaulted)
                await allAckedEvent.Task.ConfigureAwait(false);

            if (inFlight.Count >= ParallelWindow || (nextSeq >= totalChunks && !inFlight.IsEmpty))
            {
                await Task.Delay(5, ct).ConfigureAwait(false);
            }
        }

        await ackTask.ConfigureAwait(false);

        // 4. Send Done with SHA-256
        await _connection.SendEncryptedAsync(new DoneMessage(FileId, fileSha256), ct).ConfigureAwait(false);
        ReportProgress(100.0, FileSize, sw.Elapsed.TotalSeconds > 0 ? FileSize / sw.Elapsed.TotalSeconds : 0, "done");
        return fileSha256;
    }

    public void Pause() => _isPaused = true;
    public void Resume() => _isPaused = false;
    public void Cancel() => _isCancelled = true;

    private void ReportProgress(double pct, long bytesDone, double bps, string status)
    {
        ProgressChanged?.Invoke(new TransferProgressInfo(FileId, FileName, "send", pct, bytesDone, FileSize, bps, status));
    }

    public static async Task<string> ComputeFileSha256Async(string filePath, CancellationToken ct = default)
    {
        using var hasher = IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
        using var fs = new FileStream(filePath, FileMode.Open, FileAccess.Read, FileShare.Read, 512 * 1024, useAsync: true);
        byte[] buf = new byte[512 * 1024];
        int read;
        while ((read = await fs.ReadAsync(buf, ct).ConfigureAwait(false)) > 0)
        {
            hasher.AppendData(buf, 0, read);
        }
        return Convert.ToHexString(hasher.GetHashAndReset()).ToLowerInvariant();
    }

    private static string GetMimeType(string ext) => ext.ToLowerInvariant() switch
    {
        ".jpg" or ".jpeg" => "image/jpeg",
        ".png" => "image/png",
        ".gif" => "image/gif",
        ".webp" => "image/webp",
        ".mp4" => "video/mp4",
        ".mkv" => "video/x-matroska",
        ".mp3" => "audio/mpeg",
        ".pdf" => "application/pdf",
        ".zip" => "application/zip",
        ".txt" => "text/plain",
        _ => "application/octet-stream"
    };
}
