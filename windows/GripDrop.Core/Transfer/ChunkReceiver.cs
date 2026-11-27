namespace GripDrop.Core.Transfer;

using System.Diagnostics;
using System.Security.Cryptography;
using GripDrop.Core.Transport;
using GripDrop.Shared.Model;

public sealed record ReceivedFileResult(
    string FileId,
    string FileName,
    string MimeType,
    long Size,
    string Sha256,
    string FinalPath
);

/// <summary>
/// Receives file offers and encrypted 512 KB chunks into a temp .part file,
/// enforces receive-side filename/path-traversal validation and disk space precheck,
/// supports offset resume across restarts, verifies SHA-256 before atomic move into Downloads.
/// </summary>
public sealed class ChunkReceiver
{
    public const int ChunkSize = 512 * 1024;
    public const long DiskBufferBytes = 10L * 1024 * 1024; // 10 MB safety margin per protocol.md
    public const int MaxFilenameLength = 200;

    private static readonly HashSet<string> BlockedExecutableExtensions = new(StringComparer.OrdinalIgnoreCase)
    {
        ".exe", ".bat", ".cmd", ".ps1", ".vbs", ".msi", ".scr", ".com", ".pif"
    };

    private readonly SocketConnection _connection;
    private readonly string _downloadsDir;
    private readonly string _tempDir;

    public event Action<TransferProgressInfo>? ProgressChanged;
    public event Action<OfferMessage>? OfferReceived;

    public ChunkReceiver(
        SocketConnection connection,
        string? downloadsDir = null,
        string? tempDir = null)
    {
        _connection = connection;
        _downloadsDir = downloadsDir ?? GetDefaultDownloadsFolder();
        _tempDir = tempDir ?? Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "GripDrop", "tmp");

        Directory.CreateDirectory(_downloadsDir);
        Directory.CreateDirectory(_tempDir);
    }

    public static string GetDefaultDownloadsFolder()
    {
        string userProfile = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
        string downloads = Path.Combine(userProfile, "Downloads");
        return Directory.Exists(downloads) ? downloads : userProfile;
    }

    /// <summary>
    /// Rule 10 receive-side validation: blocks path traversal, oversized filenames, and appends .safe if executable.
    /// </summary>
    public static string SanitizeFilename(string rawName)
    {
        if (string.IsNullOrWhiteSpace(rawName))
            return $"gripdrop_{DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()}.bin";

        // Reject null bytes & strip any directory traversal components
        string noNulls = rawName.Replace("\0", "");
        string baseName = Path.GetFileName(noNulls.Replace('\\', '/'));

        if (string.IsNullOrWhiteSpace(baseName) || baseName is "." or "..")
            baseName = $"gripdrop_{DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()}.bin";

        // Strip invalid OS filename chars
        char[] invalid = Path.GetInvalidFileNameChars();
        string cleaned = new string(baseName.Select(ch => invalid.Contains(ch) ? '_' : ch).ToArray());

        // Enforce length limit
        if (cleaned.Length > MaxFilenameLength)
        {
            string ext = Path.GetExtension(cleaned);
            string stem = Path.GetFileNameWithoutExtension(cleaned);
            int maxStem = Math.Max(1, MaxFilenameLength - ext.Length);
            cleaned = stem[..Math.Min(stem.Length, maxStem)] + ext;
        }

        // Prevent direct executable drop without user renaming
        string extension = Path.GetExtension(cleaned);
        if (BlockedExecutableExtensions.Contains(extension))
        {
            cleaned += ".gripdrop_quarantine";
        }

        return cleaned;
    }

    public static string ResolveUniquePath(string directory, string safeName)
    {
        string candidate = Path.Combine(directory, safeName);
        if (!File.Exists(candidate)) return candidate;

        string stem = Path.GetFileNameWithoutExtension(safeName);
        string ext = Path.GetExtension(safeName);
        int counter = 1;
        while (File.Exists(candidate))
        {
            candidate = Path.Combine(directory, $"{stem} ({counter++}){ext}");
        }
        return candidate;
    }

    public async Task<ReceivedFileResult> ReceiveOneFileAsync(
        Func<string, long>? existingTempOffsetProvider = null,
        CancellationToken ct = default)
    {
        // 1. Await Offer
        OfferMessage? offer = null;
        while (offer == null)
        {
            var msg = await _connection.ReceiveForReceiverAsync(ct).ConfigureAwait(false);
            if (msg is OfferMessage o) offer = o;
            else if (msg is HeartbeatMessage)
                await _connection.SendEncryptedAsync(new HeartbeatAckMessage(), ct).ConfigureAwait(false);
            else if (msg is LeaveMessage)
                throw new ProtocolException("PEER_LEFT", "Peer left session");
        }

        OfferReceived?.Invoke(offer);

        // 2. Sanitize filename & check disk space
        string safeName = SanitizeFilename(offer.Name);
        if (!HasSufficientDiskSpace(_downloadsDir, offer.Size))
        {
            await _connection.SendEncryptedAsync(
                new ErrorMessage(ErrorCode.DISK_FULL, $"Insufficient disk space for {offer.Size} bytes + 10 MB margin."),
                ct
            ).ConfigureAwait(false);
            await _connection.SendEncryptedAsync(new RejectMessage(offer.FileId, "DISK_FULL"), ct).ConfigureAwait(false);
            throw new ProtocolException("DISK_FULL", "Insufficient disk space");
        }

        string tempPath = Path.Combine(_tempDir, $"{SanitizeFilename(offer.FileId)}.part");
        long resumeOffset = 0;

        if (File.Exists(tempPath))
        {
            long len = new FileInfo(tempPath).Length;
            // Align resume offset to full 512KB chunk boundary
            resumeOffset = (len / ChunkSize) * ChunkSize;
            if (resumeOffset > offer.Size) resumeOffset = 0;
        }
        else if (existingTempOffsetProvider != null)
        {
            resumeOffset = existingTempOffsetProvider(offer.FileId);
        }

        if (resumeOffset > 0 && resumeOffset < offer.Size)
        {
            await _connection.SendEncryptedAsync(new ResumeMessage(offer.FileId, resumeOffset), ct).ConfigureAwait(false);
        }
        else
        {
            await _connection.SendEncryptedAsync(new AcceptMessage(offer.FileId), ct).ConfigureAwait(false);
        }

        // 3. Receive chunks into temp file
        long bytesWrittenTotal = resumeOffset;
        var sw = Stopwatch.StartNew();

        using (var fs = new FileStream(tempPath, FileMode.OpenOrCreate, FileAccess.ReadWrite, FileShare.None, ChunkSize, useAsync: true))
        {
            if (offer.Size > 0 && fs.Length != offer.Size)
            {
                // Pre-size sparse/target length only if new or truncated cleanly at resumeOffset
                if (resumeOffset == 0)
                    fs.SetLength(0);
            }

            while (!ct.IsCancellationRequested)
            {
                var msg = await _connection.ReceiveForReceiverAsync(ct).ConfigureAwait(false);
                switch (msg)
                {
                    case ChunkMessage chunk when chunk.FileId == offer.FileId:
                        byte[] data = Convert.FromBase64String(chunk.Bytes);
                        if (chunk.Offset < 0 || chunk.Offset + data.Length > offer.Size)
                            throw new ProtocolException("RESUME_FAILED", "Chunk offset out of bounds");

                        fs.Seek(chunk.Offset, SeekOrigin.Begin);
                        await fs.WriteAsync(data, ct).ConfigureAwait(false);
                        bytesWrittenTotal = Math.Max(bytesWrittenTotal, chunk.Offset + data.Length);

                        await _connection.SendEncryptedAsync(new AckMessage(offer.FileId, chunk.Seq, chunk.Offset), ct).ConfigureAwait(false);

                        double pct = offer.Size > 0 ? Math.Min(100.0, bytesWrittenTotal * 100.0 / offer.Size) : 100.0;
                        double bps = sw.Elapsed.TotalSeconds > 0.05 ? (bytesWrittenTotal - resumeOffset) / sw.Elapsed.TotalSeconds : 0;
                        ProgressChanged?.Invoke(new TransferProgressInfo(offer.FileId, safeName, "receive", pct, bytesWrittenTotal, offer.Size, bps, "sending"));
                        break;

                    case DoneMessage done when done.FileId == offer.FileId:
                        await fs.FlushAsync(ct).ConfigureAwait(false);
                        goto VerifyAndFinalize;

                    case CancelMessage cancel when cancel.FileId == offer.FileId:
                        throw new OperationCanceledException("Transfer cancelled by sender");

                    case ErrorMessage err:
                        throw new ProtocolException(err.Code.ToString(), err.Detail ?? "Sender reported error");

                    case LeaveMessage:
                        throw new ProtocolException("PEER_LEFT", "Peer disconnected during transfer");
                }
            }
        }

    VerifyAndFinalize:
        // 4. Verify SHA-256 on temp file before anything touches Downloads
        string actualSha256 = await ChunkSender.ComputeFileSha256Async(tempPath, ct).ConfigureAwait(false);
        if (!string.Equals(actualSha256, offer.Sha256, StringComparison.OrdinalIgnoreCase))
        {
            try { File.Delete(tempPath); } catch { }
            await _connection.SendEncryptedAsync(
                new ErrorMessage(ErrorCode.HASH_MISMATCH, $"Expected {offer.Sha256}, computed {actualSha256}"),
                ct
            ).ConfigureAwait(false);
            throw new ProtocolException("HASH_MISMATCH", "SHA-256 verification failed; temp file purged.");
        }

        // 5. Atomic move into Downloads folder
        string finalPath = ResolveUniquePath(_downloadsDir, safeName);
        File.Move(tempPath, finalPath, overwrite: false);

        double finalBps = sw.Elapsed.TotalSeconds > 0.05 ? offer.Size / sw.Elapsed.TotalSeconds : offer.Size * 20.0;
        ProgressChanged?.Invoke(new TransferProgressInfo(offer.FileId, safeName, "receive", 100.0, offer.Size, offer.Size, finalBps, "done"));
        return new ReceivedFileResult(offer.FileId, safeName, offer.Mime, offer.Size, actualSha256, finalPath);
    }

    private static bool HasSufficientDiskSpace(string path, long requiredSize)
    {
        try
        {
            string? root = Path.GetPathRoot(Path.GetFullPath(path));
            if (string.IsNullOrEmpty(root)) return true;
            var drive = new DriveInfo(root);
            return drive.AvailableFreeSpace >= requiredSize + DiskBufferBytes;
        }
        catch
        {
            return true;
        }
    }
}
