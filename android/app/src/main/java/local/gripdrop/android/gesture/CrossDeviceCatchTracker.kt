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
        const val POST_TRIGGER_SUPPRESSION_MS = 2_500L
        const val SEQUENCE_STALE_MS = 1_200L
        const val REQUIRED_FIST_FRAMES = 2
        const val REQUIRED_OPEN_FRAMES = 2
    }

    var phase: CatchPhase = CatchPhase.INACTIVE
        private set

    var activeOffer: RemoteGrabOffer? = null
        private set

    private var fistFrames = 0
    private var openFrames = 0
    private var reclosedFistFrames = 0
    private var noHandStreak = 0
    private var lastFistAtMs = -1L
    private var lastOpenAtMs = -1L
    private var fistLockedAtMs = -1L
    private var lastTriggeredAtMs = -POST_TRIGGER_SUPPRESSION_MS - 1L

    fun isCatchSuppressionActive(nowMs: Long): Boolean {
        if (activeOffer != null) return true
        return lastTriggeredAtMs >= 0L && (nowMs - lastTriggeredAtMs) <= POST_TRIGGER_SUPPRESSION_MS
    }

    fun onRemoteGrabHold(fileName: String, fileSize: Long, nowMs: Long) {
        activeOffer = RemoteGrabOffer(fileName, fileSize, nowMs)
        phase = CatchPhase.WAITING_FOR_FIST
        fistFrames = 0
        openFrames = 0
        reclosedFistFrames = 0
        noHandStreak = 0
        lastFistAtMs = -1L
        lastOpenAtMs = -1L
        fistLockedAtMs = -1L
    }

    fun clear(resetSuppression: Boolean = false) {
        activeOffer = null
        phase = CatchPhase.INACTIVE
        fistFrames = 0
        openFrames = 0
        reclosedFistFrames = 0
        noHandStreak = 0
        lastFistAtMs = -1L
        lastOpenAtMs = -1L
        fistLockedAtMs = -1L
        if (resetSuppression) {
            lastTriggeredAtMs = -POST_TRIGGER_SUPPRESSION_MS - 1L
        }
    }

    fun processFrame(frame: LandmarkFrame, isMirroredSelfie: Boolean = false, nowMs: Long): CatchPhase {
        val pose = when {
            !frame.hasValidHand -> RecognizedPose.NO_HAND
            phase == CatchPhase.FIST_DETECTED && FingerLogic.isHandReleasedOpen(frame, isMirroredSelfie) -> RecognizedPose.OPEN_PALM
            FingerLogic.isClosedFist(frame) -> RecognizedPose.FIST
            FingerLogic.isOpenPalmFacingCamera(frame, isMirroredSelfie) -> RecognizedPose.OPEN_PALM
            else -> RecognizedPose.NEUTRAL
        }
        return processPose(pose, nowMs)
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
                        if (lastFistAtMs >= 0L && (nowMs - lastFistAtMs) > SEQUENCE_STALE_MS) {
                            fistFrames = 0
                        }
                        lastFistAtMs = nowMs
                        noHandStreak = 0
                        fistFrames++
                        if (fistFrames >= REQUIRED_FIST_FRAMES) {
                            phase = CatchPhase.FIST_DETECTED
                            fistLockedAtMs = nowMs
                            openFrames = 0
                            reclosedFistFrames = 0
                            lastOpenAtMs = -1L
                        }
                    }
                    RecognizedPose.NO_HAND -> {
                        noHandStreak++
                        if (noHandStreak >= 2) {
                            fistFrames = 0
                        }
                    }
                    else -> {
                        noHandStreak = 0
                        if (fistFrames > 0 && lastFistAtMs >= 0L && (nowMs - lastFistAtMs) > SEQUENCE_STALE_MS) {
                            fistFrames = 0
                        }
                    }
                }
            }

            CatchPhase.FIST_DETECTED -> {
                if ((nowMs - fistLockedAtMs) > FIST_LOCK_TIMEOUT_MS) {
                    phase = CatchPhase.WAITING_FOR_FIST
                    fistFrames = 0
                    openFrames = 0
                    reclosedFistFrames = 0
                    noHandStreak = 0
                    lastFistAtMs = -1L
                    lastOpenAtMs = -1L
                    fistLockedAtMs = -1L
                    return phase
                }
                when (pose) {
                    RecognizedPose.OPEN_PALM -> {
                        if (lastOpenAtMs >= 0L && (nowMs - lastOpenAtMs) > SEQUENCE_STALE_MS) {
                            openFrames = 0
                        }
                        lastOpenAtMs = nowMs
                        reclosedFistFrames = 0
                        openFrames++
                        if (openFrames >= REQUIRED_OPEN_FRAMES) {
                            activeOffer = null
                            phase = CatchPhase.TRIGGERED
                            fistFrames = 0
                            openFrames = 0
                            reclosedFistFrames = 0
                            noHandStreak = 0
                            lastFistAtMs = -1L
                            lastOpenAtMs = -1L
                            fistLockedAtMs = -1L
                            lastTriggeredAtMs = nowMs
                        }
                    }
                    RecognizedPose.FIST -> {
                        fistLockedAtMs = nowMs
                        reclosedFistFrames++
                        if (reclosedFistFrames >= 2) {
                            openFrames = 0
                        }
                    }
                    else -> {
                        reclosedFistFrames = 0
                        if (openFrames > 0 && lastOpenAtMs >= 0L && (nowMs - lastOpenAtMs) > SEQUENCE_STALE_MS) {
                            openFrames = 0
                        }
                    }
                }
            }
        }
        return phase
    }
}

/**
 * Sender-side cross-device fist lock tracker:
 * Locks a staged file into the user's fist cleanly on natural palm -> fist (2 fist frames)
 * or direct steady fist (4 frames) without canceling during hand carry across cameras.
 */
class CrossDeviceHoldTracker {
    companion object {
        const val HOLD_TTL_MS = 30_000L
        const val PALM_PRIME_WINDOW_MS = 3_000L
        const val FIST_BURST_STALE_MS = 700L
        const val CONSUME_COOLDOWN_MS = 1_000L
        const val REQUIRED_PRIMED_FIST_FRAMES = 2
        const val REQUIRED_DIRECT_FIST_FRAMES = 4
    }

    var heldFileName: String? = null
        private set
    var heldFileSize: Long = 0L
        private set
    private var heldAtMs: Long = -1L
    private var palmPrimedAtMs: Long = -1L
    private var lastFistAtMs: Long = -1L
    private var lastConsumedAtMs: Long = -CONSUME_COOLDOWN_MS - 1L
    private var fistFrames: Int = 0
    private var noHandStreak: Int = 0

    fun isHeldActive(nowMs: Long): Boolean {
        val name = heldFileName ?: return false
        if (name.isBlank() || heldAtMs < 0L || (nowMs - heldAtMs) > HOLD_TTL_MS) {
            clearHoldOnly()
            return false
        }
        return true
    }

    /**
     * Feeds sender pose when paired & a file is available on Desk.
     * Returns true on the edge where a file becomes newly locked in the user's fist.
     */
    fun processFrame(
        frame: LandmarkFrame,
        fileName: String?,
        fileSize: Long,
        canGrab: Boolean,
        nowMs: Long,
        isMirroredSelfie: Boolean = false
    ): Boolean {
        val pose = when {
            !frame.hasValidHand -> RecognizedPose.NO_HAND
            FingerLogic.isOpenPalmFacingCamera(frame, isMirroredSelfie) -> RecognizedPose.OPEN_PALM
            FingerLogic.isClosedFist(frame) -> RecognizedPose.FIST
            else -> RecognizedPose.NEUTRAL
        }
        return processPose(pose, fileName, fileSize, canGrab, nowMs)
    }

    fun processPose(
        pose: RecognizedPose,
        fileName: String?,
        fileSize: Long,
        canGrab: Boolean,
        nowMs: Long
    ): Boolean {
        if (!canGrab || fileName.isNullOrBlank()) {
            fistFrames = 0
            noHandStreak = 0
            lastFistAtMs = -1L
            palmPrimedAtMs = -1L
            return false
        }

        if (lastConsumedAtMs >= 0L && (nowMs - lastConsumedAtMs) < CONSUME_COOLDOWN_MS) {
            return false
        }

        // Expire stale hold after TTL
        if (heldFileName != null && heldAtMs >= 0L && (nowMs - heldAtMs) > HOLD_TTL_MS) {
            clearHoldOnly()
        }

        when (pose) {
            RecognizedPose.OPEN_PALM -> {
                palmPrimedAtMs = nowMs
                fistFrames = 0
                noHandStreak = 0
                lastFistAtMs = -1L
            }
            RecognizedPose.FIST -> {
                if (isHeldActive(nowMs)) return false
                if (lastFistAtMs >= 0L && (nowMs - lastFistAtMs) > FIST_BURST_STALE_MS) {
                    fistFrames = 0
                }
                lastFistAtMs = nowMs
                noHandStreak = 0
                fistFrames++
                val isPrimed = palmPrimedAtMs >= 0L && (nowMs - palmPrimedAtMs) <= PALM_PRIME_WINDOW_MS
                val threshold = if (isPrimed) REQUIRED_PRIMED_FIST_FRAMES else REQUIRED_DIRECT_FIST_FRAMES
                if (fistFrames >= threshold) {
                    lock(fileName, fileSize, nowMs)
                    return true
                }
            }
            RecognizedPose.NO_HAND -> {
                noHandStreak++
                if (noHandStreak >= 2) {
                    fistFrames = 0
                }
            }
            RecognizedPose.NEUTRAL -> {
                noHandStreak = 0
                if (fistFrames > 0 && lastFistAtMs >= 0L && (nowMs - lastFistAtMs) > FIST_BURST_STALE_MS) {
                    fistFrames = 0
                }
            }
        }
        return false
    }

    fun lock(fileName: String, fileSize: Long, nowMs: Long) {
        heldFileName = fileName
        heldFileSize = fileSize
        heldAtMs = nowMs
        fistFrames = 0
        noHandStreak = 0
        lastFistAtMs = -1L
        palmPrimedAtMs = -1L
    }

    fun consumeHeld(nowMs: Long): Boolean {
        if (!isHeldActive(nowMs)) return false
        clear()
        lastConsumedAtMs = nowMs
        return true
    }

    fun clear() {
        clearHoldOnly()
        fistFrames = 0
        noHandStreak = 0
        lastFistAtMs = -1L
        palmPrimedAtMs = -1L
    }

    private fun clearHoldOnly() {
        heldFileName = null
        heldFileSize = 0L
        heldAtMs = -1L
    }
}
