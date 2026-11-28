namespace GripDrop.Core.Gesture;

using System.Text.Json.Serialization;

public sealed record LandmarkPoint(
    [property: JsonPropertyName("x")] float X,
    [property: JsonPropertyName("y")] float Y,
    [property: JsonPropertyName("z")] float Z
);

/// <summary>
/// Pure input seam shared between live localhost WebSocket sidecar and recorded log replay.
/// Never contains raw pixels or camera image buffers.
/// </summary>
public sealed record LandmarkFrame(
    [property: JsonPropertyName("timestampMs")] long TimestampMs,
    [property: JsonPropertyName("handedness")] string Handedness = "Right",
    [property: JsonPropertyName("landmarks")] IReadOnlyList<LandmarkPoint>? Landmarks = null,
    [property: JsonPropertyName("mirrored")] bool IsMirroredSelfie = false
)
{
    [JsonIgnore]
    public bool HasValidHand =>
        Landmarks is { Count: 21 } list &&
        list.All(p => float.IsFinite(p.X) && float.IsFinite(p.Y) && float.IsFinite(p.Z));
}

/// <summary>
/// Common input seam interface consumed by GripDrop.Core and WPF.
/// </summary>
public interface IGestureStateSink
{
    GestureState State { get; }
    LandmarkPoint SmoothedAnchor { get; }
    GestureState ProcessFrame(LandmarkFrame frame);
    void OnTransferComplete(long timestampMs);
}
