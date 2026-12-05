namespace GripDrop.Core.Gesture;

public enum GestureState
{
    IDLE,
    TRAY_OPEN,
    HOLDING,
    ARMED,
    SENDING,
    DONE
}

public enum RecognizedPose
{
    OPEN_PALM,
    FIST,
    NEUTRAL,
    NO_HAND
}

public sealed record TransitionLog(
    GestureState From,
    GestureState To,
    long Ts,
    int Frames
);

public sealed record MisTriggerLog(
    string Candidate,
    int MatchedFrames,
    int Required,
    long Ts
);

/// <summary>
/// Identical GestureStateMachine to Android (GestureStateMachine.kt) and spec/gestures.md.
/// </summary>
public sealed class GestureStateMachine : IGestureStateSink
{
    public const int WindowSize = 10;
    public const int RequiredStableFrames = 8;
    public const long CooldownMs = 500L;
    public const long OpenPalmHoldMs = 400L;
    public const long NoHandTimeoutMs = 2000L;
    public const long DoneDisplayMs = 1000L;
    public const float SendZoneYThreshold = 0.50f;
    public const float SendZoneRetreatYThreshold = 0.56f;
    public const float LerpAlpha = 0.25f;

    private readonly Func<float, float, bool> _isOverFileCard;
    private readonly Func<float, float, bool> _isInSendZone;
    private readonly Func<float, float, bool> _isRetreatedFromSendZone;
    private readonly Queue<RecognizedPose> _poseWindow = new(WindowSize);
    private readonly List<TransitionLog> _transitionLogs = new();
    private readonly List<MisTriggerLog> _misTriggerLogs = new();

    private long _lastFrameTs = -1L;
    private long _lastHandSeenTs = -1L;
    private long _lastTransitionTs = -CooldownMs - 1L;
    private long? _openPalmHoldStartTs;
    private long _doneEnteredTs = -1L;
    private RecognizedPose _prevPoseForMisTrigger = RecognizedPose.NEUTRAL;

    public GestureState State { get; private set; } = GestureState.IDLE;
    public RecognizedPose CurrentPose { get; private set; } = RecognizedPose.NO_HAND;
    public LandmarkPoint SmoothedAnchor { get; private set; } = new(0.5f, 0.7f, 0f);

    public GestureStateMachine(
        Func<float, float, bool>? isOverFileCard = null,
        Func<float, float, bool>? isInSendZone = null)
    {
        _isOverFileCard = isOverFileCard ?? ((_, y) => y >= 0.40f);
        _isInSendZone = isInSendZone ?? ((_, y) => y < SendZoneYThreshold);
        _isRetreatedFromSendZone = isInSendZone != null
            ? ((x, y) => !isInSendZone(x, y))
            : ((_, y) => y >= SendZoneRetreatYThreshold);
    }

    public IReadOnlyList<TransitionLog> GetTransitions() => _transitionLogs.ToList();
    public IReadOnlyList<MisTriggerLog> GetMisTriggers() => _misTriggerLogs.ToList();

    public void Reset()
    {
        State = GestureState.IDLE;
        CurrentPose = RecognizedPose.NO_HAND;
        SmoothedAnchor = new LandmarkPoint(0.5f, 0.7f, 0f);
        _poseWindow.Clear();
        _transitionLogs.Clear();
        _misTriggerLogs.Clear();
        _lastFrameTs = -1L;
        _lastHandSeenTs = -1L;
        _lastTransitionTs = -CooldownMs - 1L;
        _openPalmHoldStartTs = null;
        _doneEnteredTs = -1L;
        _prevPoseForMisTrigger = RecognizedPose.NEUTRAL;
    }

    public void OnTransferComplete(long timestampMs)
    {
        if (State == GestureState.SENDING)
        {
            long effectiveTs = (_lastFrameTs >= 0L && Math.Abs(timestampMs - _lastFrameTs) > 60_000L)
                ? _lastFrameTs
                : timestampMs;
            CommitTransition(GestureState.DONE, effectiveTs, 1);
            _doneEnteredTs = effectiveTs;
        }
    }

    public void OnTransferAborted(long? timestampMs = null)
    {
        if (State == GestureState.SENDING)
        {
            long raw = timestampMs ?? _lastFrameTs;
            long effectiveTs = (_lastFrameTs >= 0L && (raw < 0L || Math.Abs(raw - _lastFrameTs) > 60_000L))
                ? _lastFrameTs
                : Math.Max(0L, raw);
            CommitTransition(GestureState.IDLE, effectiveTs, 1);
            _doneEnteredTs = -1L;
        }
    }

    public GestureState ProcessFrame(LandmarkFrame frame)
    {
        long ts = frame.TimestampMs;
        if (_lastFrameTs >= 0L && ts < _lastFrameTs)
            return State;
        _lastFrameTs = ts;

        if (State == GestureState.DONE && _doneEnteredTs >= 0L && (ts - _doneEnteredTs) >= DoneDisplayMs)
        {
            CommitTransition(GestureState.IDLE, ts, 1);
            return State;
        }

        var pose = ClassifyPose(frame, State);
        CurrentPose = pose;

        LandmarkPoint? currentAnchor = null;
        if (frame.HasValidHand && frame.Landmarks != null)
        {
            _lastHandSeenTs = ts;
            var rawAnchor = FingerLogic.ComputeAnchorCentroid(frame.Landmarks);
            SmoothedAnchor = (State == GestureState.HOLDING || State == GestureState.ARMED)
                ? FingerLogic.Lerp(SmoothedAnchor, rawAnchor, LerpAlpha)
                : rawAnchor;
            currentAnchor = SmoothedAnchor;
        }

        if (pose == RecognizedPose.NO_HAND &&
            State is GestureState.TRAY_OPEN or GestureState.HOLDING or GestureState.ARMED &&
            _lastHandSeenTs >= 0L &&
            (ts - _lastHandSeenTs) >= NoHandTimeoutMs)
        {
            CommitTransition(GestureState.IDLE, ts, 0);
            return State;
        }

        if (_poseWindow.Count == WindowSize)
            _poseWindow.Dequeue();
        _poseWindow.Enqueue(pose);

        int openPalmCount = _poseWindow.Count(p => p == RecognizedPose.OPEN_PALM);
        int fistCount = _poseWindow.Count(p => p == RecognizedPose.FIST);

        if (pose == RecognizedPose.OPEN_PALM)
        {
            _openPalmHoldStartTs ??= ts;
        }
        else if (openPalmCount < 5)
        {
            _openPalmHoldStartTs = null;
        }

        if (_prevPoseForMisTrigger == RecognizedPose.OPEN_PALM && pose != RecognizedPose.OPEN_PALM)
        {
            if (openPalmCount >= 2 && openPalmCount < RequiredStableFrames)
                _misTriggerLogs.Add(new MisTriggerLog("OPEN_PALM", openPalmCount, RequiredStableFrames, ts));
        }
        else if (_prevPoseForMisTrigger == RecognizedPose.FIST && pose != RecognizedPose.FIST)
        {
            if (fistCount >= 2 && fistCount < RequiredStableFrames)
                _misTriggerLogs.Add(new MisTriggerLog("FIST", fistCount, RequiredStableFrames, ts));
        }
        _prevPoseForMisTrigger = pose;

        if ((ts - _lastTransitionTs) < CooldownMs)
            return State;

        switch (State)
        {
            case GestureState.IDLE:
                if (openPalmCount >= RequiredStableFrames &&
                    _openPalmHoldStartTs.HasValue &&
                    (ts - _openPalmHoldStartTs.Value) >= OpenPalmHoldMs)
                {
                    CommitTransition(GestureState.TRAY_OPEN, ts, openPalmCount);
                }
                break;

            case GestureState.TRAY_OPEN:
                if (fistCount >= RequiredStableFrames &&
                    currentAnchor != null &&
                    _isOverFileCard(currentAnchor.X, currentAnchor.Y))
                {
                    CommitTransition(GestureState.HOLDING, ts, fistCount);
                }
                break;

            case GestureState.HOLDING:
                if (currentAnchor != null)
                {
                    if (_isInSendZone(currentAnchor.X, currentAnchor.Y) && fistCount >= RequiredStableFrames)
                    {
                        CommitTransition(GestureState.ARMED, ts, fistCount);
                    }
                    else if (!_isInSendZone(currentAnchor.X, currentAnchor.Y) && openPalmCount >= RequiredStableFrames)
                    {
                        CommitTransition(GestureState.IDLE, ts, openPalmCount);
                    }
                }
                break;

            case GestureState.ARMED:
                if (currentAnchor != null)
                {
                    if (_isInSendZone(currentAnchor.X, currentAnchor.Y) && openPalmCount >= RequiredStableFrames)
                    {
                        CommitTransition(GestureState.SENDING, ts, openPalmCount);
                    }
                    else if (_isRetreatedFromSendZone(currentAnchor.X, currentAnchor.Y) && fistCount >= RequiredStableFrames)
                    {
                        CommitTransition(GestureState.HOLDING, ts, fistCount);
                    }
                }
                break;
        }

        return State;
    }

    private static RecognizedPose ClassifyPose(LandmarkFrame frame, GestureState state)
    {
        if (!frame.HasValidHand) return RecognizedPose.NO_HAND;
        if (state == GestureState.ARMED && FingerLogic.IsHandReleasedOpen(frame)) return RecognizedPose.OPEN_PALM;
        if (FingerLogic.IsOpenPalmFacingCamera(frame)) return RecognizedPose.OPEN_PALM;
        if (FingerLogic.IsClosedFist(frame)) return RecognizedPose.FIST;
        return RecognizedPose.NEUTRAL;
    }

    private void CommitTransition(GestureState target, long ts, int frames)
    {
        var prev = State;
        if (prev == target) return;
        _transitionLogs.Add(new TransitionLog(prev, target, ts, frames));
        State = target;
        _lastTransitionTs = ts;
        _poseWindow.Clear();
        _openPalmHoldStartTs = null;
        _prevPoseForMisTrigger = RecognizedPose.NEUTRAL;
    }
}
