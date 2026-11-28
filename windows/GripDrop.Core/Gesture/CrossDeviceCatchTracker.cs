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
    public const int RequiredFistFrames = 2;
    public const int RequiredOpenFrames = 2;

    private int _fistFrames;
    private int _openFrames;
    private long _fistLockedAtMs = -1L;

    public CatchPhase Phase { get; private set; } = CatchPhase.INACTIVE;
    public RemoteGrabOffer? ActiveOffer { get; private set; }

    public void OnRemoteGrabHold(string fileName, long fileSize, long nowMs)
    {
        ActiveOffer = new RemoteGrabOffer(fileName, fileSize, nowMs);
        Phase = CatchPhase.WAITING_FOR_FIST;
        _fistFrames = 0;
        _openFrames = 0;
        _fistLockedAtMs = -1L;
    }

    public void Clear()
    {
        ActiveOffer = null;
        Phase = CatchPhase.INACTIVE;
        _fistFrames = 0;
        _openFrames = 0;
        _fistLockedAtMs = -1L;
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
                    _fistFrames++;
                    if (_fistFrames >= RequiredFistFrames)
                    {
                        Phase = CatchPhase.FIST_DETECTED;
                        _fistLockedAtMs = nowMs;
                        _openFrames = 0;
                    }
                }
                else if (pose == RecognizedPose.NO_HAND)
                {
                    _fistFrames = 0;
                }
                break;

            case CatchPhase.FIST_DETECTED:
                if ((nowMs - _fistLockedAtMs) > FistLockTimeoutMs)
                {
                    Phase = CatchPhase.WAITING_FOR_FIST;
                    _fistFrames = 0;
                    _openFrames = 0;
                    _fistLockedAtMs = -1L;
                    return Phase;
                }
                if (pose == RecognizedPose.OPEN_PALM)
                {
                    _openFrames++;
                    if (_openFrames >= RequiredOpenFrames)
                    {
                        ActiveOffer = null;
                        Phase = CatchPhase.TRIGGERED;
                        _fistFrames = 0;
                        _openFrames = 0;
                        _fistLockedAtMs = -1L;
                    }
                }
                else if (pose == RecognizedPose.FIST)
                {
                    _fistLockedAtMs = nowMs;
                    _openFrames = 0;
                }
                break;
        }

        return Phase;
    }
}
