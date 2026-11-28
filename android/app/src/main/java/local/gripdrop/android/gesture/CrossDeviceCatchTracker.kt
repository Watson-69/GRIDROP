package local.gripdrop.android.gesture

enum class CatchPhase {
    INACTIVE,
    WAITING_FOR_FIST,
    FIST_DETECTED,
    TRIGGERED
}

data class RemoteGrabOffer(
    val fileName: String,
    val fileSize: Long,
    val receivedAtMs: Long
)

/**
 * Receiver-side tracker for cross-device "fist carry & release" handoffs:
 * 1) Peer notifies receiver via `grab_hold` -> WAITING_FOR_FIST (25s window)
 * 2) User brings closed fist to receiver's camera (2 frames) -> FIST_DETECTED
 * 3) User opens palm / releases fist (2 frames) -> TRIGGERED -> receiver sends `grab_drop`
 */
class CrossDeviceCatchTracker {
    companion object {
        const val OFFER_TTL_MS = 25_000L
        const val FIST_LOCK_TIMEOUT_MS = 6_000L
        const val REQUIRED_FIST_FRAMES = 2
        const val REQUIRED_OPEN_FRAMES = 2
    }

    var phase: CatchPhase = CatchPhase.INACTIVE
        private set

    var activeOffer: RemoteGrabOffer? = null
        private set

    private var fistFrames = 0
    private var openFrames = 0
    private var fistLockedAtMs = -1L

    fun onRemoteGrabHold(fileName: String, fileSize: Long, nowMs: Long) {
        activeOffer = RemoteGrabOffer(fileName, fileSize, nowMs)
        phase = CatchPhase.WAITING_FOR_FIST
        fistFrames = 0
        openFrames = 0
        fistLockedAtMs = -1L
    }

    fun clear() {
        activeOffer = null
        phase = CatchPhase.INACTIVE
        fistFrames = 0
        openFrames = 0
        fistLockedAtMs = -1L
    }

    fun processPose(pose: RecognizedPose, nowMs: Long): CatchPhase {
        val offer = activeOffer ?: run {
            phase = CatchPhase.INACTIVE
            return phase
        }
        if ((nowMs - offer.receivedAtMs) > OFFER_TTL_MS) {
            clear()
            return CatchPhase.INACTIVE
        }

        when (phase) {
            CatchPhase.INACTIVE, CatchPhase.TRIGGERED -> return phase

            CatchPhase.WAITING_FOR_FIST -> {
                when (pose) {
                    RecognizedPose.FIST -> {
                        fistFrames++
                        if (fistFrames >= REQUIRED_FIST_FRAMES) {
                            phase = CatchPhase.FIST_DETECTED
                            fistLockedAtMs = nowMs
                            openFrames = 0
                        }
                    }
                    RecognizedPose.NO_HAND -> {
                        fistFrames = 0
                    }
                    else -> {
                        // Brief transition frame does not immediately wipe partial fist count
                    }
                }
            }

            CatchPhase.FIST_DETECTED -> {
                if ((nowMs - fistLockedAtMs) > FIST_LOCK_TIMEOUT_MS) {
                    phase = CatchPhase.WAITING_FOR_FIST
                    fistFrames = 0
                    openFrames = 0
                    fistLockedAtMs = -1L
                    return phase
                }
                when (pose) {
                    RecognizedPose.OPEN_PALM -> {
                        openFrames++
                        if (openFrames >= REQUIRED_OPEN_FRAMES) {
                            activeOffer = null
                            phase = CatchPhase.TRIGGERED
                            fistFrames = 0
                            openFrames = 0
                            fistLockedAtMs = -1L
                        }
                    }
                    RecognizedPose.FIST -> {
                        fistLockedAtMs = nowMs
                        openFrames = 0
                    }
                    else -> {}
                }
            }
        }
        return phase
    }
}
