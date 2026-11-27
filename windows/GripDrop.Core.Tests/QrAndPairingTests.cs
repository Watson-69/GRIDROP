namespace GripDrop.Core.Tests;

using GripDrop.Core.Crypto;
using GripDrop.Core.Transfer;
using GripDrop.Core.Transport;
using Xunit;

public sealed class QrAndPairingTests
{
    [Fact]
    public void PairingUri_RoundTripsCodeIpAndPort()
    {
        string uri = PairingPayload.BuildPairingUri("2443165477870937", "192.168.1.42", 52821);
        Assert.Equal("gripdrop://pair?c=2443165477870937&ip=192.168.1.42&p=52821", uri);

        var parsed = PairingPayload.Parse(uri);
        Assert.Equal("2443165477870937", parsed.Code);
        Assert.Equal("192.168.1.42", parsed.Ip);
        Assert.Equal(52821, parsed.Port);
    }

    [Fact]
    public void PairingPayload_ParseHandlesFormattedDigitsAndEmpty()
    {
        var spaced = PairingPayload.Parse("2443-1654 7787-0937");
        Assert.Equal("2443165477870937", spaced.Code);
        Assert.Null(spaced.Ip);

        var empty = PairingPayload.Parse("   ");
        Assert.Null(empty.Code);
    }

    [Fact]
    public void QrCodeEncoder_GeneratesValidFinderPatternsForPairingUri()
    {
        string uri = PairingPayload.BuildPairingUri("2443165477870937", "192.168.1.42", 52821);
        bool[,] matrix = QrCodeEncoder.Encode(uri);
        int n = matrix.GetLength(0);

        Assert.Equal(matrix.GetLength(1), n);
        Assert.True(n >= 29 && n <= 41);

        // Top-left 7x7 finder outer border & 3x3 inner core
        Assert.True(matrix[0, 0]);
        Assert.True(matrix[3, 3]);
        Assert.False(matrix[1, 1]);

        // Top-right & bottom-left finders + timing patterns
        Assert.True(matrix[0, n - 1]);
        Assert.True(matrix[n - 1, 0]);
        Assert.True(matrix[n - 8, 8]); // Dark module
        Assert.True(matrix[6, 8]);     // Horizontal timing dark
        Assert.False(matrix[6, 9]);    // Horizontal timing light
    }

    [Fact]
    public async Task JoinerClient_BlankHostIpThrowsArgumentExceptionInsteadOfLoopback()
    {
        using var joiner = new JoinerClient("   ", 52821);
        await Assert.ThrowsAsync<ArgumentException>(() => joiner.ConnectAndHandshakeAsync());
    }

    [Fact]
    public async Task DemuxedBidirectionalSession_ConcurrentReceiversDoNotBlockOrCorruptSendAsync()
    {
        string tempRoot = Path.Combine(Path.GetTempPath(), $"gripdrop_demux_{Guid.NewGuid():N}");
        string hostDownloads = Path.Combine(tempRoot, "host_dl");
        string hostTmp = Path.Combine(tempRoot, "host_tmp");
        string joinerDownloads = Path.Combine(tempRoot, "joiner_dl");
        string joinerTmp = Path.Combine(tempRoot, "joiner_tmp");
        Directory.CreateDirectory(hostDownloads);
        Directory.CreateDirectory(hostTmp);
        Directory.CreateDirectory(joinerDownloads);
        Directory.CreateDirectory(joinerTmp);

        string srcFile = Path.Combine(tempRoot, "sample_1_2mb.png");
        byte[] payload = new byte[1200 * 1024];
        new Random(42).NextBytes(payload);
        await File.WriteAllBytesAsync(srcFile, payload);

        using var cts = new CancellationTokenSource(TimeSpan.FromSeconds(15));
        using var host = new HostServer(port: 0, loopbackOnly: true);
        var hostConnTcs = new TaskCompletionSource<SocketConnection>(TaskCreationOptions.RunContinuationsAsynchronously);
        host.OnPaired += (conn, _) => hostConnTcs.TrySetResult(conn);
        host.Start();

        try
        {
            using var joiner = new JoinerClient("127.0.0.1", host.Port);
            var joinerConn = await joiner.ConnectAndHandshakeAsync(ct: cts.Token);
            await joiner.SubmitCodeAsync(host.Code, cts.Token);
            var hostConn = await hostConnTcs.Task.WaitAsync(cts.Token);

            // Start single-reader demultiplexers on both sides, matching MainWindow/MainActivity
            hostConn.StartSessionDemux();
            joinerConn.StartSessionDemux();

            // Start idle background receivers on BOTH ends (previously stole/deadlocked Sender ACKs)
            var hostReceiver = new ChunkReceiver(hostConn, hostDownloads, hostTmp);
            var joinerReceiver = new ChunkReceiver(joinerConn, joinerDownloads, joinerTmp);
            using var bgCts = CancellationTokenSource.CreateLinkedTokenSource(cts.Token);
            Task<ReceivedFileResult> hostRecvTask = Task.Run(() => hostReceiver.ReceiveOneFileAsync(ct: bgCts.Token));
            Task<ReceivedFileResult> joinerRecvTask = Task.Run(() => joinerReceiver.ReceiveOneFileAsync(ct: bgCts.Token));

            await Task.Delay(50, cts.Token);

            // Now Joiner actively sends a file to Host while Joiner's own receiver stays idle-listening
            var sender = new ChunkSender(joinerConn, srcFile);
            string sentSha = await sender.SendAsync(ct: cts.Token);
            var received = await hostRecvTask.WaitAsync(cts.Token);

            Assert.Equal(sentSha, received.Sha256);
            Assert.Equal(payload.LongLength, received.Size);
            byte[] receivedBytes = await File.ReadAllBytesAsync(received.FinalPath, cts.Token);
            Assert.Equal(payload, receivedBytes);

            bgCts.Cancel();
            try { await joinerRecvTask; } catch (OperationCanceledException) { }
        }
        finally
        {
            try { Directory.Delete(tempRoot, recursive: true); } catch { }
        }
    }
}
