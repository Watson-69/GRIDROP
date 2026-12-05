package local.gripdrop.android.gesture

enum class GestureState {
    IDLE,
    TRAY_OPEN,
    HOLDING,
    ARMED,
    SENDING,
    DONE
}

enum class RecognizedPose {
    OPEN_PALM,
    FIST,
    NEUTRAL,
    NO_HAND
}

data class TransitionLog(
    val from: GestureState,
    val to: GestureState,
    val ts: Long,
    val frames: Int
)

data class MisTriggerLog(
    val candidate: String,
    val matchedFrames: Int,
    val required: Int,
    val ts: Long
)

/**
 * Pure, camera-independent GestureStateMachine implementing spec/gestures.md:
 * - IDLE --open palm facing camera >= 400ms (8/10 frames)--> TRAY_OPEN
 * - TRAY_OPEN --closed fist on card (8/10 frames)--> HOLDING
 * - HOLDING --anchor enters send zone (top half y < 0.50)--> ARMED
 * - ARMED --open palm (8/10 frames)--> SENDING --transfer complete--> DONE --> IDLE
 * - Global timeout: no hand for 2,000ms from interactive states -> IDLE
 * - Anti-flicker: 8/10 stability window + 500ms cooldown after each accepted transition
 */
class GestureStateMachine(
    private val isOverFileCard: (x: Float, y: Float) -> Boolean = { _, y -> y >= 0.40f },
    customIsInSendZone: ((x: Float, y: Float) -> Boolean)? = null
) {
    private val isInSendZone: (Float, Float) -> Boolean = customIsInSendZone ?: { _, y -> y < SEND_ZONE_Y_THRESHOLD }
    private val isRetreatedFromSendZone: (Float, Float) -> Boolean =
        if (customIsInSendZone != null) { x, y -> !customIsInSendZone(x, y) } else { _, y -> y >= SEND_ZONE_RETREAT_Y_THRESHOLD }

    companion object {
        const val WINDOW_SIZE = 10
        const val REQUIRED_STABLE_FRAMES = 8
        const val COOLDOWN_MS = 500L
        const val OPEN_PALM_HOLD_MS = 400L
        const val NO_HAND_TIMEOUT_MS = 2000L
        const val DONE_DISPLAY_MS = 1000L
        const val SEND_ZONE_Y_THRESHOLD = 0.50f
        const val SEND_ZONE_RETREAT_Y_THRESHOLD = 0.56f
        const val LERP_ALPHA = 0.25f
    }

    var state: GestureState = GestureState.IDLE
        private set

    var currentPose: RecognizedPose = RecognizedPose.NO_HAND
        private set

    var smoothedAnchor: LandmarkPoint = LandmarkPoint(0.5f, 0.7f, 0f)
        private set

    private val poseWindow = ArrayDeque<RecognizedPose>(WINDOW_SIZE)
    private val transitionLogs = mutableListOf<TransitionLog>()
    private val misTriggerLogs = mutableListOf<MisTriggerLog>()

    private var lastFrameTs: Long = -1L
    private var lastHandSeenTs: Long = -1L
    private var lastTransitionTs: Long = -COOLDOWN_MS - 1L
    private var openPalmHoldStartTs: Long? = null
    private var doneEnteredTs: Long = -1L
    private var prevPoseForMisTrigger: RecognizedPose = RecognizedPose.NEUTRAL

    val transitionCount: Int get() = transitionLogs.size
    val misTriggerCount: Int get() = misTriggerLogs.size

    fun getTransitions(): List<TransitionLog> = transitionLogs.toList()
    fun getMisTriggers(): List<MisTriggerLog> = misTriggerLogs.toList()

    fun reset() {
        state = GestureState.IDLE
        currentPose = RecognizedPose.NO_HAND
        smoothedAnchor = LandmarkPoint(0.5f, 0.7f, 0f)
        poseWindow.clear()
        transitionLogs.clear()
        misTriggerLogs.clear()
        lastFrameTs = -1L
        lastHandSeenTs = -1L
        lastTransitionTs = -COOLDOWN_MS - 1L
        openPalmHoldStartTs = null
        doneEnteredTs = -1L
        prevPoseForMisTrigger = RecognizedPose.NEUTRAL
    }

    fun onTransferComplete(timestampMs: Long) {
        if (state == GestureState.SENDING) {
            val effectiveTs = if (lastFrameTs >= 0L && kotlin.math.abs(timestampMs - lastFrameTs) > 60_000L) {
                lastFrameTs
            } else {
                timestampMs
            }
            commitTransition(GestureState.DONE, effectiveTs, frames = 1)
            doneEnteredTs = effectiveTs
        }
    }

    fun onTransferAborted(timestampMs: Long? = null) {
        if (state == GestureState.SENDING) {
            val raw = timestampMs ?: lastFrameTs
            val effectiveTs = if (lastFrameTs >= 0L && (raw < 0L || kotlin.math.abs(raw - lastFrameTs) > 60_000L)) {
                lastFrameTs
            } else {
                raw.coerceAtLeast(0L)
            }
            commitTransition(GestureState.IDLE, effectiveTs, frames = 1)
            doneEnteredTs = -1L
        }
    }

    fun processFrame(frame: LandmarkFrame, isMirroredSelfie: Boolean = false): GestureState {
        val ts = frame.timestampMs
        // Reject out-of-order timestamps gracefully
        if (lastFrameTs >= 0L && ts < lastFrameTs) {
            return state
        }
        lastFrameTs = ts

        // Handle DONE auto-return to IDLE after 1,000ms display
        if (state == GestureState.DONE && doneEnteredTs >= 0L && (ts - doneEnteredTs) >= DONE_DISPLAY_MS) {
            commitTransition(GestureState.IDLE, ts, frames = 1)
            return state
        }

        val pose = classifyPose(frame, state, isMirroredSelfie)
        currentPose = pose

        // Update valid hand tracking & anchor smoothing
        val currentAnchor: LandmarkPoint? = if (frame.hasValidHand) {
            lastHandSeenTs = ts
            val rawAnchor = FingerLogic.computeAnchorCentroid(frame.landmarks)
            smoothedAnchor = if (state == GestureState.HOLDING || state == GestureState.ARMED) {
                FingerLogic.lerp(smoothedAnchor, rawAnchor, LERP_ALPHA)
            } else {
                rawAnchor
            }
            smoothedAnchor
        } else {
            null
        }

        // Global timeout: no hand detected for 2,000ms from interactive states -> IDLE
        if (pose == RecognizedPose.NO_HAND &&
            state in setOf(GestureState.TRAY_OPEN, GestureState.HOLDING, GestureState.ARMED) &&
            lastHandSeenTs >= 0L &&
            (ts - lastHandSeenTs) >= NO_HAND_TIMEOUT_MS
        ) {
            commitTransition(GestureState.IDLE, ts, frames = 0)
            return state
        }

        // Maintain 10-frame sliding window
        if (poseWindow.size == WINDOW_SIZE) {
            poseWindow.removeFirst()
        }
        poseWindow.addLast(pose)

        val openPalmCount = poseWindow.count { it == RecognizedPose.OPEN_PALM }
        val fistCount = poseWindow.count { it == RecognizedPose.FIST }

        // Track continuous open-palm hold timer for IDLE -> TRAY_OPEN (400ms requirement)
        if (pose == RecognizedPose.OPEN_PALM) {
            if (openPalmHoldStartTs == null) {
                openPalmHoldStartTs = ts
            }
        } else if (openPalmCount < 5) {
            // Reset hold start if open palm drops below majority in window
            openPalmHoldStartTs = null
        }

        // Detect mis-triggers: when a candidate gesture burst ends before reaching 8/10 stability
        if (prevPoseForMisTrigger == RecognizedPose.OPEN_PALM && pose != RecognizedPose.OPEN_PALM) {
            if (openPalmCount in 2 until REQUIRED_STABLE_FRAMES) {
                misTriggerLogs.add(MisTriggerLog("OPEN_PALM", openPalmCount, REQUIRED_STABLE_FRAMES, ts))
            }
        } else if (prevPoseForMisTrigger == RecognizedPose.FIST && pose != RecognizedPose.FIST) {
            if (fistCount in 2 until REQUIRED_STABLE_FRAMES) {
                misTriggerLogs.add(MisTriggerLog("FIST", fistCount, REQUIRED_STABLE_FRAMES, ts))
            }
        }
        prevPoseForMisTrigger = pose

        // Refractory cooldown check (500ms after every accepted transition)
        if ((ts - lastTransitionTs) < COOLDOWN_MS) {
            return state
        }

        when (state) {
            GestureState.IDLE -> {
                val holdStart = openPalmHoldStartTs
                if (openPalmCount >= REQUIRED_STABLE_FRAMES &&
                    holdStart != null &&
                    (ts - holdStart) >= OPEN_PALM_HOLD_MS
                ) {
                    commitTransition(GestureState.TRAY_OPEN, ts, openPalmCount)
                }
            }

            GestureState.TRAY_OPEN -> {
                if (fistCount >= REQUIRED_STABLE_FRAMES &&
                    currentAnchor != null &&
                    isOverFileCard(currentAnchor.x, currentAnchor.y)
                ) {
                    commitTransition(GestureState.HOLDING, ts, fistCount)
                }
            }

            GestureState.HOLDING -> {
                if (currentAnchor != null) {
                    if (isInSendZone(currentAnchor.x, currentAnchor.y) && fistCount >= REQUIRED_STABLE_FRAMES) {
                        commitTransition(GestureState.ARMED, ts, fistCount)
                    } else if (!isInSendZone(currentAnchor.x, currentAnchor.y) && openPalmCount >= REQUIRED_STABLE_FRAMES) {
                        // Fist released outside send zone drops card back into tray -> IDLE
                        commitTransition(GestureState.IDLE, ts, openPalmCount)
                    }
                }
            }

            GestureState.ARMED -> {
                if (currentAnchor != null) {
                    if (isInSendZone(currentAnchor.x, currentAnchor.y) && openPalmCount >= REQUIRED_STABLE_FRAMES) {
                        commitTransition(GestureState.SENDING, ts, openPalmCount)
                    } else if (isRetreatedFromSendZone(currentAnchor.x, currentAnchor.y) && fistCount >= REQUIRED_STABLE_FRAMES) {
                        commitTransition(GestureState.HOLDING, ts, fistCount)
                    }
                }
            }

            GestureState.SENDING, GestureState.DONE -> {
                // Handled by onTransferComplete() and DONE_DISPLAY_MS timer
            }
        }

        return state
    }

    private fun classifyPose(frame: LandmarkFrame, currentState: GestureState, isMirroredSelfie: Boolean): RecognizedPose {
        if (!frame.hasValidHand) return RecognizedPose.NO_HAND
        if (currentState == GestureState.ARMED && FingerLogic.isHandReleasedOpen(frame, isMirroredSelfie)) {
            return RecognizedPose.OPEN_PALM
        }
        if (FingerLogic.isOpenPalmFacingCamera(frame, isMirroredSelfie)) return RecognizedPose.OPEN_PALM
        if (FingerLogic.isClosedFist(frame)) return RecognizedPose.FIST
        return RecognizedPose.NEUTRAL
    }

    private fun commitTransition(target: GestureState, ts: Long, frames: Int) {
        val prev = state
        if (prev == target) return
        transitionLogs.add(TransitionLog(from = prev, to = target, ts = ts, frames = frames))
        state = target
        lastTransitionTs = ts
        poseWindow.clear()
        openPalmHoldStartTs = null
        prevPoseForMisTrigger = RecognizedPose.NEUTRAL
    }
}
