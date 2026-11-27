namespace GripDrop.Core.Tests;

using GripDrop.Core.Crypto;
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
}
