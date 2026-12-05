namespace GripDrop.Core.Gesture;

public enum CatchPhase
{
    INACTIVE,
    WAITING_FOR_FIST,
    FIST_DETECTED,
    TRIGGERED
}

public sealed record RemoteGrabOffer(string FileName, long FileSize, long ReceivedAtMs);

/// <summary>
/// Receiver-side tracker for cross-device "fist carry and release" handoffs:
/// 1) Peer notifies receiver via `grab_hold` -> WAITING_FOR_FIST (25s window)
/// 2) User brings closed fist to receiver's camera (2 frames) -> FIST_DETECTED
/// 3) User opens palm / releases fist (2 frames) -> TRIGGERED -> receiver sends `grab_drop`
/// </summary>
public sealed class CrossDeviceCatchTracker
{
    public const long OfferTtlMs = 25_000L;
    public const long FistLockTimeoutMs = 6_000L;
    public const long PostTriggerSuppressionMs = 2_500L;
    public const long SequenceStaleMs = 1_200L;
    public const int RequiredFistFrames = 2;
    public const int RequiredOpenFrames = 2;

    private int _fistFrames;
    private int _openFrames;
    private int _reclosedFistFrames;
    private int _noHandStreak;
    private long _lastFistAtMs = -1L;
    private long _lastOpenAtMs = -1L;
    private long _fistLockedAtMs = -1L;
    private long _lastTriggeredAtMs = -PostTriggerSuppressionMs - 1L;

    public CatchPhase Phase { get; private set; } = CatchPhase.INACTIVE;
    public RemoteGrabOffer? ActiveOffer { get; private set; }

    public bool IsCatchSuppressionActive(long nowMs)
    {
        if (ActiveOffer != null) return true;
        return _lastTriggeredAtMs >= 0L && (nowMs - _lastTriggeredAtMs) <= PostTriggerSuppressionMs;
    }

    public void OnRemoteGrabHold(string fileName, long fileSize, long nowMs)
    {
        ActiveOffer = new RemoteGrabOffer(fileName, fileSize, nowMs);
        Phase = CatchPhase.WAITING_FOR_FIST;
        _fistFrames = 0;
        _openFrames = 0;
        _reclosedFistFrames = 0;
        _noHandStreak = 0;
        _lastFistAtMs = -1L;
        _lastOpenAtMs = -1L;
        _fistLockedAtMs = -1L;
    }

    public void Clear(bool resetSuppression = false)
    {
        ActiveOffer = null;
        Phase = CatchPhase.INACTIVE;
        _fistFrames = 0;
        _openFrames = 0;
        _reclosedFistFrames = 0;
        _noHandStreak = 0;
        _lastFistAtMs = -1L;
        _lastOpenAtMs = -1L;
        _fistLockedAtMs = -1L;
        if (resetSuppression)
            _lastTriggeredAtMs = -PostTriggerSuppressionMs - 1L;
    }

    public CatchPhase ProcessFrame(LandmarkFrame frame, long nowMs)
    {
        var pose = !frame.HasValidHand
            ? RecognizedPose.NO_HAND
            : (Phase == CatchPhase.FIST_DETECTED && FingerLogic.IsHandReleasedOpen(frame))
                ? RecognizedPose.OPEN_PALM
                : FingerLogic.IsClosedFist(frame)
                    ? RecognizedPose.FIST
                    : FingerLogic.IsOpenPalmFacingCamera(frame)
                        ? RecognizedPose.OPEN_PALM
                        : RecognizedPose.NEUTRAL;
        return ProcessPose(pose, nowMs);
    }

    public CatchPhase ProcessPose(RecognizedPose pose, long nowMs)
    {
        var offer = ActiveOffer;
        if (offer == null)
        {
            Phase = CatchPhase.INACTIVE;
            return Phase;
        }
        if ((nowMs - offer.ReceivedAtMs) > OfferTtlMs)
        {
            Clear();
            return CatchPhase.INACTIVE;
        }

        switch (Phase)
        {
            case CatchPhase.INACTIVE:
            case CatchPhase.TRIGGERED:
                return Phase;

            case CatchPhase.WAITING_FOR_FIST:
                if (pose == RecognizedPose.FIST)
                {
                    if (_lastFistAtMs >= 0L && (nowMs - _lastFistAtMs) > SequenceStaleMs)
                        _fistFrames = 0;
                    _lastFistAtMs = nowMs;
                    _noHandStreak = 0;
                    _fistFrames++;
                    if (_fistFrames >= RequiredFistFrames)
                    {
                        Phase = CatchPhase.FIST_DETECTED;
                        _fistLockedAtMs = nowMs;
                        _openFrames = 0;
                        _reclosedFistFrames = 0;
                        _lastOpenAtMs = -1L;
                    }
                }
                else if (pose == RecognizedPose.NO_HAND)
                {
                    _noHandStreak++;
                    if (_noHandStreak >= 2)
                        _fistFrames = 0;
                }
                else
                {
                    _noHandStreak = 0;
                    if (_fistFrames > 0 && _lastFistAtMs >= 0L && (nowMs - _lastFistAtMs) > SequenceStaleMs)
                        _fistFrames = 0;
                }
                break;

            case CatchPhase.FIST_DETECTED:
                if ((nowMs - _fistLockedAtMs) > FistLockTimeoutMs)
                {
                    Phase = CatchPhase.WAITING_FOR_FIST;
                    _fistFrames = 0;
                    _openFrames = 0;
                    _reclosedFistFrames = 0;
                    _noHandStreak = 0;
                    _lastFistAtMs = -1L;
                    _lastOpenAtMs = -1L;
                    _fistLockedAtMs = -1L;
                    return Phase;
                }
                if (pose == RecognizedPose.OPEN_PALM)
                {
                    if (_lastOpenAtMs >= 0L && (nowMs - _lastOpenAtMs) > SequenceStaleMs)
                        _openFrames = 0;
                    _lastOpenAtMs = nowMs;
                    _reclosedFistFrames = 0;
                    _openFrames++;
                    if (_openFrames >= RequiredOpenFrames)
                    {
                        ActiveOffer = null;
                        Phase = CatchPhase.TRIGGERED;
                        _fistFrames = 0;
                        _openFrames = 0;
                        _reclosedFistFrames = 0;
                        _noHandStreak = 0;
                        _lastFistAtMs = -1L;
                        _lastOpenAtMs = -1L;
                        _fistLockedAtMs = -1L;
                        _lastTriggeredAtMs = nowMs;
                    }
                }
                else if (pose == RecognizedPose.FIST)
                {
                    _fistLockedAtMs = nowMs;
                    _reclosedFistFrames++;
                    if (_reclosedFistFrames >= 2)
                        _openFrames = 0;
                }
                else
                {
                    _reclosedFistFrames = 0;
                    if (_openFrames > 0 && _lastOpenAtMs >= 0L && (nowMs - _lastOpenAtMs) > SequenceStaleMs)
                        _openFrames = 0;
                }
                break;
        }

        return Phase;
    }
}

/// <summary>
/// Sender-side cross-device fist lock tracker:
/// Locks a staged file cleanly on palm -> fist (2 fist frames) or direct fist (4 frames)
/// and holds across hand movement between devices for up to 30 seconds.
/// </summary>
public sealed class CrossDeviceHoldTracker
{
    public const long HoldTtlMs = 30_000L;
    public const long PalmPrimeWindowMs = 3_000L;
    public const long FistBurstStaleMs = 700L;
    public const long ConsumeCooldownMs = 1_000L;
    public const int RequiredPrimedFistFrames = 2;
    public const int RequiredDirectFistFrames = 4;

    private long _heldAtMs = -1L;
    private long _palmPrimedAtMs = -1L;
    private long _lastFistAtMs = -1L;
    private long _lastConsumedAtMs = -ConsumeCooldownMs - 1L;
    private int _fistFrames;
    private int _noHandStreak;

    public string? HeldFileName { get; private set; }
    public long HeldFileSize { get; private set; }

    public bool IsHeldActive(long nowMs)
    {
        if (string.IsNullOrWhiteSpace(HeldFileName) || _heldAtMs < 0L || (nowMs - _heldAtMs) > HoldTtlMs)
        {
            ClearHoldOnly();
            return false;
        }
        return true;
    }

    public bool ProcessFrame(LandmarkFrame frame, string? fileName, long fileSize, bool canGrab, long nowMs)
    {
        var pose = !frame.HasValidHand
            ? RecognizedPose.NO_HAND
            : FingerLogic.IsOpenPalmFacingCamera(frame)
                ? RecognizedPose.OPEN_PALM
                : FingerLogic.IsClosedFist(frame)
                    ? RecognizedPose.FIST
                    : RecognizedPose.NEUTRAL;
        return ProcessPose(pose, fileName, fileSize, canGrab, nowMs);
    }

    public bool ProcessPose(RecognizedPose pose, string? fileName, long fileSize, bool canGrab, long nowMs)
    {
        if (!canGrab || string.IsNullOrWhiteSpace(fileName))
        {
            _fistFrames = 0;
            _noHandStreak = 0;
            _lastFistAtMs = -1L;
            _palmPrimedAtMs = -1L;
            return false;
        }

        if (_lastConsumedAtMs >= 0L && (nowMs - _lastConsumedAtMs) < ConsumeCooldownMs)
            return false;

        if (HeldFileName != null && _heldAtMs >= 0L && (nowMs - _heldAtMs) > HoldTtlMs)
            ClearHoldOnly();

        switch (pose)
        {
            case RecognizedPose.OPEN_PALM:
                _palmPrimedAtMs = nowMs;
                _fistFrames = 0;
                _noHandStreak = 0;
                _lastFistAtMs = -1L;
                break;

            case RecognizedPose.FIST:
                if (IsHeldActive(nowMs)) return false;
                if (_lastFistAtMs >= 0L && (nowMs - _lastFistAtMs) > FistBurstStaleMs)
                    _fistFrames = 0;
                _lastFistAtMs = nowMs;
                _noHandStreak = 0;
                _fistFrames++;
                bool primed = _palmPrimedAtMs >= 0L && (nowMs - _palmPrimedAtMs) <= PalmPrimeWindowMs;
                int threshold = primed ? RequiredPrimedFistFrames : RequiredDirectFistFrames;
                if (_fistFrames >= threshold)
                {
                    Lock(fileName, fileSize, nowMs);
                    return true;
                }
                break;

            case RecognizedPose.NO_HAND:
                _noHandStreak++;
                if (_noHandStreak >= 2)
                    _fistFrames = 0;
                break;

            case RecognizedPose.NEUTRAL:
                _noHandStreak = 0;
                if (_fistFrames > 0 && _lastFistAtMs >= 0L && (nowMs - _lastFistAtMs) > FistBurstStaleMs)
                    _fistFrames = 0;
                break;
        }

        return false;
    }

    public void Lock(string fileName, long fileSize, long nowMs)
    {
        HeldFileName = fileName;
        HeldFileSize = fileSize;
        _heldAtMs = nowMs;
        _fistFrames = 0;
        _noHandStreak = 0;
        _lastFistAtMs = -1L;
        _palmPrimedAtMs = -1L;
    }

    public bool ConsumeHeld(long nowMs)
    {
        if (!IsHeldActive(nowMs)) return false;
        Clear();
        _lastConsumedAtMs = nowMs;
        return true;
    }

    public void Clear()
    {
        ClearHoldOnly();
        _fistFrames = 0;
        _noHandStreak = 0;
        _lastFistAtMs = -1L;
        _palmPrimedAtMs = -1L;
    }

    private void ClearHoldOnly()
    {
        HeldFileName = null;
        HeldFileSize = 0L;
        _heldAtMs = -1L;
    }
}
