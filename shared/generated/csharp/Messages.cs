namespace GripDrop.Shared.Model;

using System;
using System.Text.Json;
using System.Text.Json.Serialization;

/// <summary>
/// GripDrop protocol error codes enum per spec/protocol.md and shared/messages.schema.json.
/// </summary>
[JsonConverter(typeof(JsonStringEnumConverter))]
public enum ErrorCode
{
    [JsonPropertyName("CODE_MISMATCH")] CODE_MISMATCH,
    [JsonPropertyName("PEER_BUSY")] PEER_BUSY,
    [JsonPropertyName("PEER_LEFT")] PEER_LEFT,
    [JsonPropertyName("HASH_MISMATCH")] HASH_MISMATCH,
    [JsonPropertyName("DISK_FULL")] DISK_FULL,
    [JsonPropertyName("RESUME_FAILED")] RESUME_FAILED,
    [JsonPropertyName("RATE_LIMITED")] RATE_LIMITED
}

/// <summary>
/// Polymorphic base type for all GripDrop wire messages.
/// Discriminated on the "type" property.
/// </summary>
[JsonPolymorphic(TypeDiscriminatorPropertyName = "type")]
[JsonDerivedType(typeof(HelloMessage), "hello")]
[JsonDerivedType(typeof(WelcomeMessage), "welcome")]
[JsonDerivedType(typeof(OfferMessage), "offer")]
[JsonDerivedType(typeof(AcceptMessage), "accept")]
[JsonDerivedType(typeof(RejectMessage), "reject")]
[JsonDerivedType(typeof(ChunkMessage), "chunk")]
[JsonDerivedType(typeof(AckMessage), "ack")]
[JsonDerivedType(typeof(ProgressMessage), "progress")]
[JsonDerivedType(typeof(PauseMessage), "pause")]
[JsonDerivedType(typeof(ResumeMessage), "resume")]
[JsonDerivedType(typeof(CancelMessage), "cancel")]
[JsonDerivedType(typeof(DoneMessage), "done")]
[JsonDerivedType(typeof(ErrorMessage), "error")]
[JsonDerivedType(typeof(LeaveMessage), "leave")]
[JsonDerivedType(typeof(HeartbeatMessage), "heartbeat")]
[JsonDerivedType(typeof(HeartbeatAckMessage), "heartbeat_ack")]
public abstract record GripDropMessage;

public record HelloMessage(
    [property: JsonPropertyName("devId")] string DevId,
    [property: JsonPropertyName("name")] string Name,
    [property: JsonPropertyName("salt")] string Salt
) : GripDropMessage;

public record WelcomeMessage(
    [property: JsonPropertyName("devId")] string DevId,
    [property: JsonPropertyName("name")] string Name,
    [property: JsonPropertyName("salt")] string Salt,
    [property: JsonPropertyName("codeTtlSec")] int CodeTtlSec
) : GripDropMessage;

public record OfferMessage(
    [property: JsonPropertyName("fileId")] string FileId,
    [property: JsonPropertyName("name")] string Name,
    [property: JsonPropertyName("size")] long Size,
    [property: JsonPropertyName("mime")] string Mime,
    [property: JsonPropertyName("sha256")] string Sha256,
    [property: JsonPropertyName("chunks")] int Chunks
) : GripDropMessage;

public record AcceptMessage(
    [property: JsonPropertyName("fileId")] string FileId
) : GripDropMessage;

public record RejectMessage(
    [property: JsonPropertyName("fileId")] string FileId,
    [property: JsonPropertyName("reason")] string? Reason = null
) : GripDropMessage;

public record ChunkMessage(
    [property: JsonPropertyName("fileId")] string FileId,
    [property: JsonPropertyName("seq")] int Seq,
    [property: JsonPropertyName("offset")] long Offset,
    [property: JsonPropertyName("bytes")] string Bytes
) : GripDropMessage;

public record AckMessage(
    [property: JsonPropertyName("fileId")] string FileId,
    [property: JsonPropertyName("seq")] int Seq,
    [property: JsonPropertyName("offset")] long Offset
) : GripDropMessage;

public record ProgressMessage(
    [property: JsonPropertyName("fileId")] string FileId,
    [property: JsonPropertyName("pct")] double Pct,
    [property: JsonPropertyName("bps")] double Bps
) : GripDropMessage;

public record PauseMessage(
    [property: JsonPropertyName("fileId")] string FileId
) : GripDropMessage;

public record ResumeMessage(
    [property: JsonPropertyName("fileId")] string FileId,
    [property: JsonPropertyName("offset")] long Offset
) : GripDropMessage;

public record CancelMessage(
    [property: JsonPropertyName("fileId")] string FileId,
    [property: JsonPropertyName("reason")] string? Reason = null
) : GripDropMessage;

public record DoneMessage(
    [property: JsonPropertyName("fileId")] string FileId,
    [property: JsonPropertyName("sha256")] string Sha256
) : GripDropMessage;

public record ErrorMessage(
    [property: JsonPropertyName("code")] ErrorCode Code,
    [property: JsonPropertyName("detail")] string? Detail = null
) : GripDropMessage;

public record LeaveMessage(
    [property: JsonPropertyName("reason")] string? Reason = null
) : GripDropMessage;

public record HeartbeatMessage() : GripDropMessage;

public record HeartbeatAckMessage() : GripDropMessage;

/// <summary>
/// Serialization helper configured for GripDrop JSON wire protocol.
/// </summary>
public static class GripDropProtocol
{
    private static readonly JsonSerializerOptions Options = new()
    {
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase,
        DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull,
        WriteIndented = false
    };

    public static string Encode(GripDropMessage message) => JsonSerializer.Serialize(message, Options);
    public static GripDropMessage? Decode(string json) => JsonSerializer.Deserialize<GripDropMessage>(json, Options);
}
