namespace GripDrop.Core.Models;

using System.Text.Json.Serialization;

/// <summary>
/// Transfers table data model matching Android Room entity and MASTER CONTEXT specification:
/// transfers(id, dir, peer, name, mime, size, sha256, status, pct, ts, path)
/// status in {queued, sending, paused, done, failed}
/// </summary>
public sealed record TransferRecord
{
    [JsonPropertyName("id")]
    public required string Id { get; init; }

    [JsonPropertyName("dir")]
    public required string Dir { get; init; } // "send" or "receive"

    [JsonPropertyName("peer")]
    public required string Peer { get; init; }

    [JsonPropertyName("name")]
    public required string Name { get; init; }

    [JsonPropertyName("mime")]
    public required string Mime { get; init; }

    [JsonPropertyName("size")]
    public required long Size { get; init; }

    [JsonPropertyName("sha256")]
    public string Sha256 { get; init; } = "";

    [JsonPropertyName("status")]
    public string Status { get; init; } = "queued"; // queued, sending, paused, done, failed

    [JsonPropertyName("pct")]
    public double Pct { get; init; } = 0.0;

    [JsonPropertyName("ts")]
    public long Ts { get; init; } = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();

    [JsonPropertyName("path")]
    public string Path { get; init; } = "";

    public string FormattedSize => Size switch
    {
        < 1024 => $"{Size} B",
        < 1024 * 1024 => $"{Size / 1024.0:F1} KB",
        < 1024L * 1024 * 1024 => $"{Size / (1024.0 * 1024.0):F1} MB",
        _ => $"{Size / (1024.0 * 1024.0 * 1024.0):F2} GB"
    };
}
