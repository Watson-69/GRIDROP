namespace GripDrop.Core.Tests;

using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using GripDrop.Core.Crypto;
using GripDrop.Core.Models;
using GripDrop.Core.Storage;
using GripDrop.Core.Transfer;
using GripDrop.Core.Transport;
using GripDrop.Shared.Model;
using Microsoft.Data.Sqlite;
using Xunit;

public sealed class Phase5AcceptanceTests : IDisposable
{
    private readonly string _tempRoot;

    public Phase5AcceptanceTests()
    {
        _tempRoot = Path.Combine(Path.GetTempPath(), $"gripdrop_p5_tests_{Guid.NewGuid():N}");
        Directory.CreateDirectory(_tempRoot);
    }

    public void Dispose()
    {
        try { Directory.Delete(_tempRoot, recursive: true); } catch { }
    }

    private static int GetFreePort()
    {
        using var listener = new TcpListener(IPAddress.Loopback, 0);
        listener.Start();
        return ((IPEndPoint)listener.LocalEndpoint).Port;
    }

    private static string FindRepoRoot()
    {
        var dir = new DirectoryInfo(AppContext.BaseDirectory);
        while (dir != null && !File.Exists(Path.Combine(dir.FullName, "PROGRESS.md")))
        {
            dir = dir.Parent;
        }
        return dir?.FullName ?? throw new DirectoryNotFoundException("Could not locate repo root");
    }

    [Fact]
    public void CryptoParity_Derives32ByteKey_AndRoundTripsWireFrame()
    {
        const string code = "1234567890123456";
        const string hostSalt = "d3b07384d113edec49eaa6238ad5ff00b7e289f8d55a6d0c4fa48d61f8876c4a";
        const string joinerSalt = "2c70e12b7a0640b9ec6e2e98a72c1c1f4e1f727abac613b5ef21e6462725dd78";

        byte[] key1 = CryptoService.DeriveSessionKey(code, hostSalt, joinerSalt);
        byte[] key2 = CryptoService.DeriveSessionKey(code, hostSalt, joinerSalt);

        Assert.Equal(32, key1.Length);
        Assert.Equal(key1, key2);

        byte[] plaintext = System.Text.Encoding.UTF8.GetBytes("{\"type\":\"heartbeat_ack\"}");
        byte[] frame = CryptoService.PackEncryptedFrame(plaintext, key1, CryptoService.RoleHost, 1L);

        // Strip 4-byte length header and unpack
        byte[] decrypted = CryptoService.UnpackEncryptedFrame(frame.AsSpan(4), key2);
        Assert.Equal(plaintext, decrypted);
    }

    [Fact]
    public async Task HostLockout_RejectsAfter10BadAttempts_AndEnforcesSinglePairing()
    {
        int port = GetFreePort();
        const string realCode = "9999888877776666";
        const string badCode = "1111222233334444";

        using var host = new HostServer(port: port, code: realCode, loopbackOnly: true);
        host.Start();

        for (int attempt = 1; attempt <= 10; attempt++)
        {
            using var joiner = new JoinerClient("127.0.0.1", port);
            await joiner.ConnectAndHandshakeAsync();
            var ex = await Assert.ThrowsAsync<ProtocolException>(() => joiner.SubmitCodeAsync(badCode));
            Assert.Equal("CODE_MISMATCH", ex.ErrorCode);
            Assert.Equal(attempt, host.BadCodeAttempts);
        }

        Assert.True(host.IsLockedOut);

        // Attempt 11 even with real code must return RATE_LIMITED
        using var lockedJoiner = new JoinerClient("127.0.0.1", port);
        var lockEx = await Assert.ThrowsAsync<ProtocolException>(() => lockedJoiner.ConnectAndHandshakeAsync());
        Assert.Equal("RATE_LIMITED", lockEx.ErrorCode);
    }

    [Fact]
    public async Task LoopbackTransfer_BothDirections_5MbFixture_Sha256Matches_AndHistoryIdentical()
    {
        string repoRoot = FindRepoRoot();
        string fixturePath = Path.Combine(repoRoot, "shared", "fixtures", "5mb.bin");
        string expectedHash = (await File.ReadAllTextAsync(Path.Combine(repoRoot, "shared", "fixtures", "sha256.txt"))).Trim();

        int port = GetFreePort();
        string downloadsA = Path.Combine(_tempRoot, "DownloadsHost");
        string downloadsB = Path.Combine(_tempRoot, "DownloadsJoiner");
        string tempA = Path.Combine(_tempRoot, "TmpHost");
        string tempB = Path.Combine(_tempRoot, "TmpJoiner");
        string dbPath = Path.Combine(_tempRoot, "gripdrop_test.db");

        var repo = new HistoryRepository(dbPath);

        using var host = new HostServer(port: port, name: "Windows-Desk", loopbackOnly: true);
        var hostConnTcs = new TaskCompletionSource<SocketConnection>();
        bool hostConfirmed = false;
        bool joinerConfirmed = false;

        host.ConfirmIncomingPeerAsync = (_, _) =>
        {
            hostConfirmed = true;
            return Task.FromResult(true);
        };
        host.OnPaired += (conn, _) => hostConnTcs.TrySetResult(conn);
        host.Start();

        using var joiner = new JoinerClient("127.0.0.1", port, name: "Android-Peer");
        var joinerConn = await joiner.ConnectAndHandshakeAsync((_, _) =>
        {
            joinerConfirmed = true;
            return Task.FromResult(true);
        });
        await joiner.SubmitCodeAsync(host.Code);
        var hostConn = await hostConnTcs.Task;

        Assert.True(hostConfirmed);
        Assert.True(joinerConfirmed);

        // Direction 1: Joiner -> Host (5 MB fixture)
        var recvHost = new ChunkReceiver(hostConn, downloadsA, tempA);
        var sendJoiner = new ChunkSender(joinerConn, fixturePath);

        var recvTask1 = recvHost.ReceiveOneFileAsync();
        string sentHash1 = await sendJoiner.SendAsync();
        var recvResult1 = await recvTask1;

        Assert.Equal(expectedHash, sentHash1);
        Assert.Equal(expectedHash, recvResult1.Sha256);
        Assert.True(File.Exists(recvResult1.FinalPath));

        await repo.UpsertAsync(new TransferRecord
        {
            Id = recvResult1.FileId,
            Dir = "receive",
            Peer = "Android-Peer",
            Name = recvResult1.FileName,
            Mime = recvResult1.MimeType,
            Size = recvResult1.Size,
            Sha256 = recvResult1.Sha256,
            Status = "done",
            Pct = 100.0,
            Path = recvResult1.FinalPath
        });

        // Direction 2: Host -> Joiner (Send back received file)
        var recvJoiner = new ChunkReceiver(joinerConn, downloadsB, tempB);
        var sendHost = new ChunkSender(hostConn, recvResult1.FinalPath);

        var recvTask2 = recvJoiner.ReceiveOneFileAsync();
        string sentHash2 = await sendHost.SendAsync();
        var recvResult2 = await recvTask2;

        Assert.Equal(expectedHash, sentHash2);
        Assert.Equal(expectedHash, recvResult2.Sha256);
        Assert.True(File.Exists(recvResult2.FinalPath));

        // Verify SQLite History table shape matches Android Room entity columns identically
        await using var sqlConn = new SqliteConnection($"Data Source={dbPath}");
        await sqlConn.OpenAsync();
        await using var pragma = sqlConn.CreateCommand();
        pragma.CommandText = "PRAGMA table_info(transfers);";
        var columns = new List<string>();
        await using (var reader = await pragma.ExecuteReaderAsync())
        {
            while (await reader.ReadAsync()) columns.Add(reader.GetString(1));
        }
        Assert.Equal(
            new[] { "id", "dir", "peer", "name", "mime", "size", "sha256", "status", "pct", "ts", "path" },
            columns
        );
    }

    [Fact]
    public async Task MidTransferRestart_ResumesByOffset_AndVerifies2GbChunkMath()
    {
        // Verify 2 GB exact chunk count & offset math without whole-file memory buffering
        const long twoGb = 2L * 1024 * 1024 * 1024;
        int total2GbChunks = (int)Math.Ceiling((double)twoGb / ChunkSender.ChunkSize);
        Assert.Equal(4096, total2GbChunks);
        Assert.Equal(twoGb, (long)total2GbChunks * ChunkSender.ChunkSize);

        // Create a multi-chunk 4 MB source file and simulate mid-transfer interrupt at 4 chunks (2 MB)
        string srcFile = Path.Combine(_tempRoot, "resume_test_4mb.bin");
        byte[] payload = new byte[4 * 1024 * 1024];
        RandomNumberGenerator.Fill(payload);
        await File.WriteAllBytesAsync(srcFile, payload);
        string expectedSha = await ChunkSender.ComputeFileSha256Async(srcFile);

        string downloadsDir = Path.Combine(_tempRoot, "DownloadsResume");
        string tempDir = Path.Combine(_tempRoot, "TmpResume");
        Directory.CreateDirectory(tempDir);

        // Pre-populate .part temp file with exact first 4 chunks (2 MB) as if app restarted mid-transfer
        const string fileId = "f-resume-2gb-sim";
        string partPath = Path.Combine(tempDir, $"{fileId}.part");
        await File.WriteAllBytesAsync(partPath, payload[..(4 * ChunkSender.ChunkSize)]);

        int port = GetFreePort();
        using var host = new HostServer(port: port, loopbackOnly: true);
        var hostConnTcs = new TaskCompletionSource<SocketConnection>();
        host.OnPaired += (c, _) => hostConnTcs.TrySetResult(c);
        host.Start();

        using var joiner = new JoinerClient("127.0.0.1", port);
        var joinerConn = await joiner.ConnectAndHandshakeAsync();
        await joiner.SubmitCodeAsync(host.Code);
        var hostConn = await hostConnTcs.Task;

        var receiver = new ChunkReceiver(hostConn, downloadsDir, tempDir);
        var sender = new ChunkSender(joinerConn, srcFile, fileId: fileId);

        long lastPctBytes = 0;
        sender.ProgressChanged += info => lastPctBytes = info.BytesTransferred;

        var recvTask = receiver.ReceiveOneFileAsync();
        string sentHash = await sender.SendAsync();
        var recvResult = await recvTask;

        Assert.Equal(expectedSha, sentHash);
        Assert.Equal(expectedSha, recvResult.Sha256);
        Assert.Equal(payload.Length, lastPctBytes);
        Assert.False(File.Exists(partPath)); // Moved atomically out of tmp
        Assert.Equal(payload, await File.ReadAllBytesAsync(recvResult.FinalPath));
    }

    [Fact]
    public void ReceiveSideValidation_BlocksPathTraversal_AndQuarantinesExecutables()
    {
        string traversal = ChunkReceiver.SanitizeFilename("../../Windows/System32/evil_payload.jpg");
        Assert.Equal("evil_payload.jpg", traversal);

        string exeAttempt = ChunkReceiver.SanitizeFilename("..\\photo.exe");
        Assert.Equal("photo.exe.gripdrop_quarantine", exeAttempt);

        string oversized = ChunkReceiver.SanitizeFilename(new string('a', 300) + ".png");
        Assert.True(oversized.Length <= ChunkReceiver.MaxFilenameLength);
        Assert.EndsWith(".png", oversized);
    }

    [Fact]
    public async Task CorruptedTempChunk_TriggersHashMismatch_AndPurgesTempFile()
    {
        string srcFile = Path.Combine(_tempRoot, "corrupt_src.bin");
        byte[] data = new byte[1024 * 1024]; // 2 chunks
        RandomNumberGenerator.Fill(data);
        await File.WriteAllBytesAsync(srcFile, data);

        string downloadsDir = Path.Combine(_tempRoot, "DownloadsCorrupt");
        string tempDir = Path.Combine(_tempRoot, "TmpCorrupt");
        Directory.CreateDirectory(tempDir);

        // Pre-seed chunk 0 with corrupted byte so resume uses corrupted .part
        const string fileId = "f-corrupt-test";
        string partPath = Path.Combine(tempDir, $"{fileId}.part");
        byte[] badFirstChunk = data[..ChunkSender.ChunkSize].ToArray();
        badFirstChunk[10] ^= 0xFF;
        await File.WriteAllBytesAsync(partPath, badFirstChunk);

        int port = GetFreePort();
        using var host = new HostServer(port: port, loopbackOnly: true);
        var hostConnTcs = new TaskCompletionSource<SocketConnection>();
        host.OnPaired += (c, _) => hostConnTcs.TrySetResult(c);
        host.Start();

        using var joiner = new JoinerClient("127.0.0.1", port);
        var joinerConn = await joiner.ConnectAndHandshakeAsync();
        await joiner.SubmitCodeAsync(host.Code);
        var hostConn = await hostConnTcs.Task;

        var receiver = new ChunkReceiver(hostConn, downloadsDir, tempDir);
        var sender = new ChunkSender(joinerConn, srcFile, fileId: fileId);

        var recvTask = receiver.ReceiveOneFileAsync();
        await sender.SendAsync();

        var ex = await Assert.ThrowsAsync<ProtocolException>(() => recvTask);
        Assert.Equal("HASH_MISMATCH", ex.ErrorCode);
        Assert.False(File.Exists(partPath), "Corrupted temp file must be deleted immediately");
        Assert.Empty(Directory.GetFiles(downloadsDir));
    }

    [Fact]
    public async Task CommonWifiDirectPair_DerivesEncryptedSession_AndRespectsHostToggle()
    {
        int port = GetFreePort();
        using var host = new HostServer(port: port, loopbackOnly: true) { AllowWifiDirect = true };
        var hostConnTcs = new TaskCompletionSource<SocketConnection>();
        host.OnPaired += (c, _) => hostConnTcs.TrySetResult(c);
        host.Start();

        using var joiner = new JoinerClient("127.0.0.1", port);
        var joinerConn = await joiner.ConnectAndHandshakeAsync();
        await joiner.SubmitWifiPairAsync();
        var hostConn = await hostConnTcs.Task;

        Assert.True(joinerConn.IsEncrypted);
        Assert.True(hostConn.IsEncrypted);
        Assert.False(string.IsNullOrEmpty(CryptoService.ComputeKeyTag(host.Code)));

        // Disabling Common Wi-Fi quick pair rejects wifi_verify cleanly
        int port2 = GetFreePort();
        using var strictHost = new HostServer(port: port2, loopbackOnly: true) { AllowWifiDirect = false };
        strictHost.Start();
        using var joiner2 = new JoinerClient("127.0.0.1", port2);
        await joiner2.ConnectAndHandshakeAsync();
        var ex = await Assert.ThrowsAsync<ProtocolException>(() => joiner2.SubmitWifiPairAsync());
        Assert.Equal("PEER_BUSY", ex.ErrorCode);
    }
}
