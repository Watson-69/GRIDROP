namespace GripDrop.Core.Gesture;

using System.Text.Json;
using System.Text.Json.Serialization;

public sealed record RecordedGestureLog(
    [property: JsonPropertyName("version")] string Version,
    [property: JsonPropertyName("fps")] int Fps,
    [property: JsonPropertyName("durationMs")] long DurationMs,
    [property: JsonPropertyName("transferCompleteAtMs")] long TransferCompleteAtMs,
    [property: JsonPropertyName("frames")] List<LandmarkFrame> Frames
);

public static class GestureLogReplay
{
    private static readonly JsonSerializerOptions JsonOpts = new()
    {
        PropertyNameCaseInsensitive = true
    };

    public static RecordedGestureLog Parse(string json) =>
        JsonSerializer.Deserialize<RecordedGestureLog>(json, JsonOpts)
        ?? throw new InvalidDataException("Invalid gesture log JSON");

    public static GestureStateMachine Replay(
        RecordedGestureLog log,
        GestureStateMachine? machine = null)
    {
        var sm = machine ?? new GestureStateMachine();
        bool completed = false;
        foreach (var frame in log.Frames)
        {
            if (!completed && frame.TimestampMs >= log.TransferCompleteAtMs)
            {
                sm.OnTransferComplete(frame.TimestampMs);
                completed = true;
            }
            sm.ProcessFrame(frame);
        }
        return sm;
    }
}
