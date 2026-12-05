package local.gripdrop.android

import local.gripdrop.android.gesture.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Phase 6 Acceptance Suite — 25 Test Cases (10 Normal + 15 Edge Cases)
 * Verifies FingerLogic, GestureStateMachine, 30s recorded log replay,
 * 100 noise frames -> 0 transitions, anti-flicker, cooldown, and timeouts.
 */
class Phase6GestureTest {

    // Helper generators matching MediaPipe 21-landmark topology
    private fun makeOpenPalm(
        cx: Float = 0.5f,
        cy: Float = 0.72f,
        handedness: String = "Right",
        flippedAway: Boolean = false,
        zSpread: Float = 0f
    ): List<LandmarkPoint> {
        val dir = if (handedness.equals("Left", ignoreCase = true)) -1f else 1f
        val xFlip = if (flippedAway) -dir else dir
        val wY = cy + 0.08f
        val mcpY = cy - 0.04f
        return listOf(
            LandmarkPoint(cx, wY, 0f),                                   // 0 Wrist
            LandmarkPoint(cx + 0.04f * xFlip, cy + 0.03f, zSpread),      // 1 Thumb CMC
            LandmarkPoint(cx + 0.07f * xFlip, cy - 0.01f, 0f),           // 2 Thumb MCP
            LandmarkPoint(cx + 0.09f * xFlip, cy - 0.05f, 0f),           // 3 Thumb IP
            LandmarkPoint(cx + 0.13f * xFlip, cy - 0.09f, 0f),           // 4 Thumb Tip
            LandmarkPoint(cx + 0.06f * xFlip, mcpY, -zSpread),           // 5 Index MCP
            LandmarkPoint(cx + 0.06f * xFlip, mcpY - 0.06f, 0f),         // 6 Index PIP
            LandmarkPoint(cx + 0.06f * xFlip, mcpY - 0.11f, 0f),         // 7 Index DIP
            LandmarkPoint(cx + 0.06f * xFlip, mcpY - 0.15f, 0f),         // 8 Index Tip
            LandmarkPoint(cx + 0.02f * xFlip, mcpY - 0.01f, zSpread),    // 9 Middle MCP
            LandmarkPoint(cx + 0.02f * xFlip, mcpY - 0.08f, 0f),         // 10 Middle PIP
            LandmarkPoint(cx + 0.02f * xFlip, mcpY - 0.13f, 0f),         // 11 Middle DIP
            LandmarkPoint(cx + 0.02f * xFlip, mcpY - 0.18f, 0f),         // 12 Middle Tip
            LandmarkPoint(cx - 0.02f * xFlip, mcpY, -zSpread),           // 13 Ring MCP
            LandmarkPoint(cx - 0.02f * xFlip, mcpY - 0.06f, 0f),         // 14 Ring PIP
            LandmarkPoint(cx - 0.02f * xFlip, mcpY - 0.11f, 0f),         // 15 Ring DIP
            LandmarkPoint(cx - 0.02f * xFlip, mcpY - 0.15f, 0f),         // 16 Ring Tip
            LandmarkPoint(cx - 0.06f * xFlip, mcpY + 0.01f, zSpread),    // 17 Pinky MCP
            LandmarkPoint(cx - 0.06f * xFlip, mcpY - 0.05f, 0f),         // 18 Pinky PIP
            LandmarkPoint(cx - 0.06f * xFlip, mcpY - 0.09f, 0f),         // 19 Pinky DIP
            LandmarkPoint(cx - 0.06f * xFlip, mcpY - 0.12f, 0f)          // 20 Pinky Tip
        )
    }

    private fun makeClosedFist(
        cx: Float = 0.5f,
        cy: Float = 0.72f,
        thumbOut: Boolean = false
    ): List<LandmarkPoint> {
        val wY = cy + 0.08f
        val mcpY = cy - 0.04f
        val thumbTip = if (thumbOut) {
            LandmarkPoint(cx + 0.25f, mcpY - 0.05f, 0f)
        } else {
            LandmarkPoint(cx + 0.03f, mcpY - 0.05f, 0f)
        }
        return listOf(
            LandmarkPoint(cx, wY, 0f),                      // 0 Wrist
            LandmarkPoint(cx + 0.04f, cy + 0.03f, 0f),      // 1 Thumb CMC
            LandmarkPoint(cx + 0.05f, mcpY, 0f),            // 2 Thumb MCP
            LandmarkPoint(cx + 0.04f, mcpY - 0.04f, 0f),    // 3 Thumb IP
            thumbTip,                                       // 4 Thumb Tip
            LandmarkPoint(cx + 0.06f, mcpY, 0f),            // 5 Index MCP
            LandmarkPoint(cx + 0.06f, mcpY - 0.06f, 0f),    // 6 Index PIP
            LandmarkPoint(cx + 0.06f, mcpY - 0.01f, 0f),    // 7 Index DIP
            LandmarkPoint(cx + 0.06f, mcpY + 0.03f, 0f),    // 8 Index Tip
            LandmarkPoint(cx + 0.02f, mcpY - 0.01f, 0f),    // 9 Middle MCP
            LandmarkPoint(cx + 0.02f, mcpY - 0.07f, 0f),    // 10 Middle PIP
            LandmarkPoint(cx + 0.02f, mcpY - 0.01f, 0f),    // 11 Middle DIP
            LandmarkPoint(cx + 0.02f, mcpY + 0.03f, 0f),    // 12 Middle Tip
            LandmarkPoint(cx - 0.02f, mcpY, 0f),            // 13 Ring MCP
            LandmarkPoint(cx - 0.02f, mcpY - 0.06f, 0f),    // 14 Ring PIP
            LandmarkPoint(cx - 0.02f, mcpY - 0.01f, 0f),    // 15 Ring DIP
            LandmarkPoint(cx - 0.02f, mcpY + 0.03f, 0f),    // 16 Ring Tip
            LandmarkPoint(cx - 0.06f, mcpY + 0.01f, 0f),    // 17 Pinky MCP
            LandmarkPoint(cx - 0.06f, mcpY - 0.05f, 0f),    // 18 Pinky PIP
            LandmarkPoint(cx - 0.06f, mcpY, 0f),            // 19 Pinky DIP
            LandmarkPoint(cx - 0.06f, mcpY + 0.03f, 0f)     // 20 Pinky Tip
        )
    }

    private fun load30sFixture(): RecordedGestureLog {
        val candidates = listOf(
            File("../shared/fixtures/gesture_log_30s.json"),
            File("../../shared/fixtures/gesture_log_30s.json"),
            File("src/main/assets/gesture_log_30s.json"),
            File("app/src/main/assets/gesture_log_30s.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not find gesture_log_30s.json from ${File(".").absolutePath}")
        return GestureLogReplay.parse(file.readText())
    }

    // ==================== 10 NORMAL TEST CASES ====================

    @Test
    fun normal01_replay30sLogYieldsExactStateSequence() {
        val log = load30sFixture()
        assertEquals(900, log.frames.size)

        val machine = GestureLogReplay.replay(log)
        val trace = machine.getTransitions().map { "${it.from}->${it.to}" }

        assertEquals(
            listOf(
                "IDLE->TRAY_OPEN",
                "TRAY_OPEN->HOLDING",
                "HOLDING->ARMED",
                "ARMED->SENDING",
                "SENDING->DONE"
            ),
            trace
        )
        assertEquals(GestureState.DONE, machine.state)
        assertTrue("Expected zero mis-triggers on clean 30s replay", machine.getMisTriggers().isEmpty())
    }

    @Test
    fun normal02_openPalmFacingCameraClassifiedAccurately() {
        val frame = LandmarkFrame(0L, "Right", makeOpenPalm())
        assertTrue(FingerLogic.isOpenPalmFacingCamera(frame))
        assertFalse(FingerLogic.isClosedFist(frame))
    }

    @Test
    fun normal03_leftHandOpenPalmClassifiedAccurately() {
        val frame = LandmarkFrame(0L, "Left", makeOpenPalm(handedness = "Left"))
        assertTrue(FingerLogic.isOpenPalmFacingCamera(frame))
        assertFalse(FingerLogic.isClosedFist(frame))
    }

    @Test
    fun normal04_closedFistClassifiedAccurately() {
        val frame = LandmarkFrame(0L, "Right", makeClosedFist())
        assertTrue(FingerLogic.isClosedFist(frame))
        assertFalse(FingerLogic.isOpenPalmFacingCamera(frame))
    }

    @Test
    fun normal05_anchorCentroidCalculationMatchesSpec() {
        val lm = makeOpenPalm(cx = 0.4f, cy = 0.6f)
        val anchor = FingerLogic.computeAnchorCentroid(lm)
        val expectedX = (lm[0].x + lm[5].x + lm[9].x) / 3f
        val expectedY = (lm[0].y + lm[5].y + lm[9].y) / 3f
        assertEquals(expectedX, anchor.x, 1e-5f)
        assertEquals(expectedY, anchor.y, 1e-5f)
    }

    @Test
    fun normal06_lerpSmoothingUsesAlpha025() {
        val prev = LandmarkPoint(0.2f, 0.8f, 0f)
        val target = LandmarkPoint(0.6f, 0.4f, 0f)
        val lerped = FingerLogic.lerp(prev, target, 0.25f)
        assertEquals(0.3f, lerped.x, 1e-5f)
        assertEquals(0.7f, lerped.y, 1e-5f)
    }

    @Test
    fun normal07_doneReturnsToIdleAfter1000ms() {
        val log = load30sFixture()
        val machine = GestureLogReplay.replay(log)
        assertEquals(GestureState.DONE, machine.state)

        // Advance past DONE_DISPLAY_MS (1000ms after transferCompleteAtMs = 29500 -> 30600)
        machine.processFrame(LandmarkFrame(30600L, "Right", emptyList()))
        assertEquals(GestureState.IDLE, machine.state)
    }

    @Test
    fun normal08_armedToHoldingWhenHandRetreatsBelowSendZone() {
        val machine = GestureStateMachine()
        // 0..500ms open palm -> TRAY_OPEN
        for (i in 0..15) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm(0.5f, 0.72f)))
        assertEquals(GestureState.TRAY_OPEN, machine.state)

        // Cooldown passes + fist on card -> HOLDING
        for (i in 0..12) machine.processFrame(LandmarkFrame(1100L + i * 33L, "Right", makeClosedFist(0.5f, 0.72f)))
        assertEquals(GestureState.HOLDING, machine.state)

        // Move fist into send zone (y=0.20) -> ARMED
        for (i in 0..15) machine.processFrame(LandmarkFrame(2200L + i * 33L, "Right", makeClosedFist(0.5f, 0.20f)))
        assertEquals(GestureState.ARMED, machine.state)

        // Retreat fist back below 0.50 (y=0.72) -> HOLDING
        for (i in 0..15) machine.processFrame(LandmarkFrame(3400L + i * 33L, "Right", makeClosedFist(0.5f, 0.72f)))
        assertEquals(GestureState.HOLDING, machine.state)
    }

    @Test
    fun normal09_holdingReleaseOutsideSendZoneCancelsToIdle() {
        val machine = GestureStateMachine()
        for (i in 0..15) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm(0.5f, 0.72f)))
        for (i in 0..12) machine.processFrame(LandmarkFrame(1100L + i * 33L, "Right", makeClosedFist(0.5f, 0.72f)))
        assertEquals(GestureState.HOLDING, machine.state)

        // Open palm while still in bottom tray (y = 0.72) -> returns to IDLE
        for (i in 0..12) machine.processFrame(LandmarkFrame(2200L + i * 33L, "Right", makeOpenPalm(0.5f, 0.72f)))
        assertEquals(GestureState.IDLE, machine.state)
    }

    @Test
    fun normal10_transitionLogsCaptureFromToTimestampAndFrames() {
        val machine = GestureStateMachine()
        for (i in 0..15) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm()))
        val logs = machine.getTransitions()
        assertEquals(1, logs.size)
        assertEquals(GestureState.IDLE, logs[0].from)
        assertEquals(GestureState.TRAY_OPEN, logs[0].to)
        assertTrue(logs[0].ts >= 400L)
        assertTrue(logs[0].frames >= 8)
    }

    // ==================== 15 EDGE TEST CASES ====================

    @Test
    fun edge01_100NoiseFramesProduceZeroTransitions() {
        val machine = GestureStateMachine()
        val rng = Random(42)
        for (i in 0 until 100) {
            val noisyLandmarks = List(21) {
                LandmarkPoint(
                    rng.nextFloat(),
                    rng.nextFloat(),
                    (rng.nextFloat() - 0.5f) * 0.4f
                )
            }
            machine.processFrame(LandmarkFrame(i * 33L, "Right", noisyLandmarks))
        }
        assertEquals(GestureState.IDLE, machine.state)
        assertEquals(0, machine.getTransitions().size)
    }

    @Test
    fun edge02_openPalmHeldUnder400msDoesNotOpenTray() {
        val machine = GestureStateMachine()
        // 10 frames spanning 300ms (0..300ms) -> 10/10 open palm frames, but duration < 400ms
        for (i in 0 until 10) {
            machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm()))
        }
        assertEquals(GestureState.IDLE, machine.state)
    }

    @Test
    fun edge03_7Of10StabilityRejectedAndLoggedAsMisTrigger() {
        val machine = GestureStateMachine()
        val neutral = makeClosedFist(thumbOut = true) // Neither palm nor fist
        // 7 open palm frames, then 3 neutral frames -> fails 8/10
        for (i in 0 until 7) {
            machine.processFrame(LandmarkFrame(i * 70L, "Right", makeOpenPalm()))
        }
        for (i in 7 until 10) {
            machine.processFrame(LandmarkFrame(i * 70L, "Right", neutral))
        }
        assertEquals(GestureState.IDLE, machine.state)
        assertTrue(machine.getMisTriggers().any { it.candidate == "OPEN_PALM" && it.matchedFrames == 7 })
    }

    @Test
    fun edge04_cooldown500msBlocksImmediateSecondTransition() {
        val machine = GestureStateMachine()
        // Trigger TRAY_OPEN around ts=429
        for (i in 0..14) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm()))
        assertEquals(GestureState.TRAY_OPEN, machine.state)
        val transitionTs = machine.getTransitions().last().ts

        // Feed 10 fist frames strictly within 400ms of transitionTs (< 500ms cooldown)
        for (i in 1..10) {
            machine.processFrame(LandmarkFrame(transitionTs + i * 35L, "Right", makeClosedFist()))
        }
        assertEquals(GestureState.TRAY_OPEN, machine.state)
    }

    @Test
    fun edge05_noHandFor2000msFromTrayOpenResetsToIdle() {
        val machine = GestureStateMachine()
        for (i in 0..14) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm()))
        assertEquals(GestureState.TRAY_OPEN, machine.state)

        // Drop hand for 2100ms
        machine.processFrame(LandmarkFrame(3000L, "Right", emptyList()))
        assertEquals(GestureState.IDLE, machine.state)
    }

    @Test
    fun edge06_noHandFor2000msFromHoldingResetsToIdle() {
        val machine = GestureStateMachine()
        for (i in 0..14) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm()))
        for (i in 0..12) machine.processFrame(LandmarkFrame(1200L + i * 33L, "Right", makeClosedFist()))
        assertEquals(GestureState.HOLDING, machine.state)

        machine.processFrame(LandmarkFrame(4000L, "Right", emptyList()))
        assertEquals(GestureState.IDLE, machine.state)
    }

    @Test
    fun edge07_noHandFor2000msFromArmedResetsToIdle() {
        val machine = GestureStateMachine()
        for (i in 0..14) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm()))
        for (i in 0..12) machine.processFrame(LandmarkFrame(1200L + i * 33L, "Right", makeClosedFist(0.5f, 0.72f)))
        for (i in 0..15) machine.processFrame(LandmarkFrame(2400L + i * 33L, "Right", makeClosedFist(0.5f, 0.20f)))
        assertEquals(GestureState.ARMED, machine.state)

        machine.processFrame(LandmarkFrame(5500L, "Right", emptyList()))
        assertEquals(GestureState.IDLE, machine.state)
    }

    @Test
    fun edge08_noHandUnder2000msDoesNotResetPrematurely() {
        val machine = GestureStateMachine()
        for (i in 0..14) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm()))
        assertEquals(GestureState.TRAY_OPEN, machine.state)
        val lastHandTs = 14 * 33L

        // 1900ms gap (< 2000ms) -> stays TRAY_OPEN
        machine.processFrame(LandmarkFrame(lastHandTs + 1900L, "Right", emptyList()))
        assertEquals(GestureState.TRAY_OPEN, machine.state)
    }

    @Test
    fun edge09_backOfHandFacingAwayRejected() {
        val backOfHand = makeOpenPalm(flippedAway = true)
        assertFalse(FingerLogic.isOpenPalmFacingCamera(LandmarkFrame(0L, "Right", backOfHand)))

        val machine = GestureStateMachine()
        for (i in 0..20) machine.processFrame(LandmarkFrame(i * 33L, "Right", backOfHand))
        assertEquals(GestureState.IDLE, machine.state)
    }

    @Test
    fun edge10_excessiveZSpreadNonPlanarPalmRejected() {
        val nonPlanarPalm = makeOpenPalm(zSpread = 0.25f)
        assertTrue(FingerLogic.computeMcpZStdDev(nonPlanarPalm) >= 0.08f)
        assertFalse(FingerLogic.isOpenPalmFacingCamera(LandmarkFrame(0L, "Right", nonPlanarPalm)))
    }

    @Test
    fun edge11_thumbOutWhileFingersCurledNotClassifiedAsFist() {
        val frame = LandmarkFrame(0L, "Right", makeClosedFist(thumbOut = true))
        assertFalse(FingerLogic.isClosedFist(frame))
        assertFalse(FingerLogic.isOpenPalmFacingCamera(frame))
    }

    @Test
    fun edge12_malformedOrNaNLandmarksHandledWithoutCrash() {
        val partial = LandmarkFrame(100L, "Right", makeOpenPalm().take(10))
        val nanFrame = LandmarkFrame(200L, "Right", List(21) { LandmarkPoint(Float.NaN, 0.5f, 0f) })
        val infFrame = LandmarkFrame(300L, "Right", List(21) { LandmarkPoint(Float.POSITIVE_INFINITY, 0.5f, 0f) })

        val machine = GestureStateMachine()
        assertEquals(GestureState.IDLE, machine.processFrame(partial))
        assertEquals(GestureState.IDLE, machine.processFrame(nanFrame))
        assertEquals(GestureState.IDLE, machine.processFrame(infFrame))
    }

    @Test
    fun edge13_outOfOrderTimestampsIgnoredSafely() {
        val machine = GestureStateMachine()
        for (i in 0..14) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm()))
        assertEquals(GestureState.TRAY_OPEN, machine.state)

        // Stale frame from ts=10ms ignored
        val stateAfterStale = machine.processFrame(LandmarkFrame(10L, "Right", emptyList()))
        assertEquals(GestureState.TRAY_OPEN, stateAfterStale)
    }

    @Test
    fun edge14_fistOutsideCardHitboxDoesNotGrab() {
        val machine = GestureStateMachine(
            isOverFileCard = { _, y -> y >= 0.65f }
        )
        for (i in 0..14) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm()))
        assertEquals(GestureState.TRAY_OPEN, machine.state)

        // Close fist at y=0.35 (outside card hitbox y >= 0.65)
        for (i in 0..12) machine.processFrame(LandmarkFrame(1200L + i * 33L, "Right", makeClosedFist(0.5f, 0.35f)))
        assertEquals(GestureState.TRAY_OPEN, machine.state)
    }

    @Test
    fun edge15_onTransferCompleteIgnoredOutsideSendingState() {
        val machine = GestureStateMachine()
        machine.onTransferComplete(500L)
        assertEquals(GestureState.IDLE, machine.state)

        for (i in 0..14) machine.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm()))
        machine.onTransferComplete(900L)
        assertEquals(GestureState.TRAY_OPEN, machine.state)
    }

    @Test
    fun selfieMirroredPalmAndCloseUpFistAreClassifiedAccurately() {
        // Horizontally mirror makeOpenPalm like MediaPipe selfie camera (postScale -1f, 1f)
        // while keeping MediaPipe selfie handedness ("Right" / "Left")
        val mirroredRightPalm = makeOpenPalm(handedness = "Right", flippedAway = false)
            .map { it.copy(x = 1f - it.x) }
        val mirroredRightBack = makeOpenPalm(handedness = "Right", flippedAway = true)
            .map { it.copy(x = 1f - it.x) }
        val mirroredLeftPalm = makeOpenPalm(handedness = "Left", flippedAway = false)
            .map { it.copy(x = 1f - it.x) }

        assertTrue(FingerLogic.isOpenPalmFacingCamera(LandmarkFrame(0L, "Right", mirroredRightPalm), isMirroredSelfie = true))
        assertFalse(FingerLogic.isOpenPalmFacingCamera(LandmarkFrame(0L, "Right", mirroredRightBack), isMirroredSelfie = true))
        assertTrue(FingerLogic.isOpenPalmFacingCamera(LandmarkFrame(0L, "Left", mirroredLeftPalm), isMirroredSelfie = true))

        // Close-up fist (2.5x larger than fixture) must still classify as closed fist via palm-scale normalization
        val closeUpFist = makeClosedFist(thumbOut = false).map { pt ->
            LandmarkPoint(
                0.5f + (pt.x - 0.5f) * 2.5f,
                0.65f + (pt.y - 0.72f) * 2.5f,
                pt.z * 2.5f
            )
        }
        assertTrue(FingerLogic.isClosedFist(LandmarkFrame(0L, "Right", closeUpFist)))
    }

    @Test
    fun crossDeviceCatchTrackerLocksFistThenTriggersOnPalmRelease() {
        val tracker = CrossDeviceCatchTracker()
        assertEquals(CatchPhase.INACTIVE, tracker.processPose(RecognizedPose.FIST, 1000L))

        tracker.onRemoteGrabHold("demo.pdf", 4096L, 1000L)
        assertEquals(CatchPhase.WAITING_FOR_FIST, tracker.phase)

        // Open palm alone before bringing fist does not fire prematurely
        assertEquals(CatchPhase.WAITING_FOR_FIST, tracker.processPose(RecognizedPose.OPEN_PALM, 1033L))

        // Bring fist to receiver camera (2 frames) -> FIST_DETECTED
        assertEquals(CatchPhase.WAITING_FOR_FIST, tracker.processPose(RecognizedPose.FIST, 1066L))
        assertEquals(CatchPhase.FIST_DETECTED, tracker.processPose(RecognizedPose.FIST, 1100L))

        // Release fist into open palm (2 frames) -> TRIGGERED
        assertEquals(CatchPhase.FIST_DETECTED, tracker.processPose(RecognizedPose.OPEN_PALM, 1133L))
        assertEquals(CatchPhase.TRIGGERED, tracker.processPose(RecognizedPose.OPEN_PALM, 1166L))
    }

    @Test
    fun crossDeviceEdge01_mirroredSelfieBackOfHandAndThumbOutFistRejected() {
        val mirroredRightPalm = makeOpenPalm(handedness = "Right", flippedAway = false).map { it.copy(x = 1f - it.x) }
        val mirroredRightBack = makeOpenPalm(handedness = "Right", flippedAway = true).map { it.copy(x = 1f - it.x) }
        val mirroredLeftPalm = makeOpenPalm(handedness = "Left", flippedAway = false).map { it.copy(x = 1f - it.x) }
        val mirroredLeftBack = makeOpenPalm(handedness = "Left", flippedAway = true).map { it.copy(x = 1f - it.x) }

        assertTrue(FingerLogic.isOpenPalmFacingCamera(LandmarkFrame(0L, "Right", mirroredRightPalm), isMirroredSelfie = true))
        assertFalse(FingerLogic.isOpenPalmFacingCamera(LandmarkFrame(0L, "Right", mirroredRightBack), isMirroredSelfie = true))
        assertTrue(FingerLogic.isOpenPalmFacingCamera(LandmarkFrame(0L, "Left", mirroredLeftPalm), isMirroredSelfie = true))
        assertFalse(FingerLogic.isOpenPalmFacingCamera(LandmarkFrame(0L, "Left", mirroredLeftBack), isMirroredSelfie = true))

        val thumbOutScaledFist = makeClosedFist(thumbOut = true).map { pt ->
            LandmarkPoint(0.5f + (pt.x - 0.5f) * 2.2f, 0.65f + (pt.y - 0.72f) * 2.2f, pt.z * 2.2f)
        }
        assertFalse(FingerLogic.isClosedFist(LandmarkFrame(0L, "Right", thumbOutScaledFist)))
    }

    @Test
    fun crossDeviceEdge02_receiverSuppressesPingPongAndExpiresStaleOffers() {
        val receiver = CrossDeviceCatchTracker()
        assertFalse(receiver.isCatchSuppressionActive(1000L))

        receiver.onRemoteGrabHold("clip.mp4", 1_048_576L, 1000L)
        assertTrue(receiver.isCatchSuppressionActive(1050L))
        // Premature open palm without fist first must NOT fire
        assertEquals(CatchPhase.WAITING_FOR_FIST, receiver.processPose(RecognizedPose.OPEN_PALM, 1100L))

        // Locking fist then timing out after 6s reverts cleanly to WAITING_FOR_FIST
        receiver.processPose(RecognizedPose.FIST, 1200L)
        assertEquals(CatchPhase.FIST_DETECTED, receiver.processPose(RecognizedPose.FIST, 1233L))
        assertEquals(CatchPhase.WAITING_FOR_FIST, receiver.processPose(RecognizedPose.NO_HAND, 8000L))

        // After 25s offer TTL expires -> INACTIVE
        assertEquals(CatchPhase.INACTIVE, receiver.processPose(RecognizedPose.FIST, 27_000L))
        assertFalse(receiver.isCatchSuppressionActive(27_000L))
    }

    @Test
    fun crossDeviceEdge03_quickPalmThenFistCarrySurvivesCameraGapUntil30s() {
        val senderHold = CrossDeviceHoldTracker()
        // Without file staged, cannot lock
        assertFalse(senderHold.processPose(RecognizedPose.FIST, null, 0L, canGrab = true, nowMs = 100L))

        // Quick open palm prime -> 2 fist frames lock immediately
        assertFalse(senderHold.processPose(RecognizedPose.OPEN_PALM, "notes.pdf", 2048L, canGrab = true, nowMs = 1000L))
        assertFalse(senderHold.processPose(RecognizedPose.FIST, "notes.pdf", 2048L, canGrab = true, nowMs = 1100L))
        assertTrue(senderHold.processPose(RecognizedPose.FIST, "notes.pdf", 2048L, canGrab = true, nowMs = 1133L))

        // Pulling hand away from camera for 12s (NO_HAND / NEUTRAL) keeps lock alive!
        senderHold.processPose(RecognizedPose.NO_HAND, "notes.pdf", 2048L, canGrab = true, nowMs = 5000L)
        senderHold.processPose(RecognizedPose.NEUTRAL, "notes.pdf", 2048L, canGrab = true, nowMs = 9000L)
        assertTrue(senderHold.isHeldActive(13_000L))
        assertEquals("notes.pdf", senderHold.heldFileName)

        // Past 30s TTL -> expires cleanly
        assertFalse(senderHold.isHeldActive(32_000L))
    }

    @Test
    fun crossDeviceEdge04_catchTriggersOnceWithCooldownSuppressionAndCleanReset() {
        val receiver = CrossDeviceCatchTracker()
        receiver.onRemoteGrabHold("photo.png", 5120L, 10_000L)

        assertEquals(CatchPhase.WAITING_FOR_FIST, receiver.processPose(RecognizedPose.FIST, 10_033L))
        assertEquals(CatchPhase.FIST_DETECTED, receiver.processPose(RecognizedPose.FIST, 10_066L))
        assertEquals(CatchPhase.FIST_DETECTED, receiver.processPose(RecognizedPose.OPEN_PALM, 10_100L))
        assertEquals(CatchPhase.TRIGGERED, receiver.processPose(RecognizedPose.OPEN_PALM, 10_133L))

        // Suppression stays active for 2.5s post-trigger so receiver doesn't re-grab back, then lifts
        assertTrue(receiver.isCatchSuppressionActive(11_000L))
        assertFalse(receiver.isCatchSuppressionActive(13_000L))

        // Subsequent frames stay INACTIVE without double-firing
        assertEquals(CatchPhase.INACTIVE, receiver.processPose(RecognizedPose.OPEN_PALM, 13_033L))
    }

    @Test
    fun crossDeviceEdge05_fullAndroidWindowsRoundTripConsumePreventsZeroPercentStall() {
        val senderHold = CrossDeviceHoldTracker()
        val receiverCatch = CrossDeviceCatchTracker()

        // Direct 4-frame fist hold on sender -> sends grab_hold
        for (i in 0 until 3) {
            assertFalse(senderHold.processPose(RecognizedPose.FIST, "bundle.zip", 10_240_000L, true, 100L + i * 33L))
        }
        assertTrue(senderHold.processPose(RecognizedPose.FIST, "bundle.zip", 10_240_000L, true, 200L))

        // Peer receives grab_hold while user walks fist over (3s gap)
        receiverCatch.onRemoteGrabHold(senderHold.heldFileName!!, senderHold.heldFileSize, 250L)
        senderHold.processPose(RecognizedPose.NO_HAND, "bundle.zip", 10_240_000L, true, 3200L)

        // Receiver sees fist -> open palm -> TRIGGERED -> sends grab_drop back to sender
        receiverCatch.processPose(RecognizedPose.FIST, 3500L)
        receiverCatch.processPose(RecognizedPose.FIST, 3533L)
        receiverCatch.processPose(RecognizedPose.OPEN_PALM, 3600L)
        assertEquals(CatchPhase.TRIGGERED, receiverCatch.processPose(RecognizedPose.OPEN_PALM, 3633L))

        // Sender consumes held file and clears lock; duplicate grab_drop does not double-send
        assertTrue(senderHold.consumeHeld(3660L))
        assertFalse(senderHold.consumeHeld(3700L))
    }

    @Test
    fun crossDeviceEdge06_tiltedOrJitteredFistReleaseTriggersReliablyOnceLocked() {
        val tracker = CrossDeviceCatchTracker()
        tracker.onRemoteGrabHold("video.mp4", 2048L, 1000L)

        // Lock fist with 2 frames
        val fistFrame = LandmarkFrame(1033L, "Right", makeClosedFist())
        assertEquals(CatchPhase.WAITING_FOR_FIST, tracker.processFrame(fistFrame, isMirroredSelfie = true, nowMs = 1033L))
        assertEquals(CatchPhase.FIST_DETECTED, tracker.processFrame(fistFrame.copy(timestampMs = 1066L), isMirroredSelfie = true, nowMs = 1066L))

        // Released hand tilted sideways (zSpread fails strict isOpenPalmFacingCamera, but 4 long fingers extended)
        val tiltedOpenLm = makeOpenPalm(zSpread = 0.25f).map { it.copy(x = 1f - it.x) }
        val tiltedOpenFrame = LandmarkFrame(1100L, "Right", tiltedOpenLm)
        assertFalse(FingerLogic.isOpenPalmFacingCamera(tiltedOpenFrame, isMirroredSelfie = true))
        assertTrue(FingerLogic.isHandReleasedOpen(tiltedOpenFrame, isMirroredSelfie = true))

        assertEquals(CatchPhase.FIST_DETECTED, tracker.processFrame(tiltedOpenFrame, isMirroredSelfie = true, nowMs = 1100L))
        // Single-frame FIST jitter mid-opening must NOT wipe openFrames progress
        assertEquals(CatchPhase.FIST_DETECTED, tracker.processFrame(fistFrame.copy(timestampMs = 1133L), isMirroredSelfie = true, nowMs = 1133L))
        assertEquals(CatchPhase.TRIGGERED, tracker.processFrame(tiltedOpenFrame.copy(timestampMs = 1166L), isMirroredSelfie = true, nowMs = 1166L))
    }

    @Test
    fun crossDeviceEdge07_multiTransferDailyUseRecoversFromClockSkewAbortAndRepeatsHold() {
        val sm = GestureStateMachine()
        val openLm = makeOpenPalm(cy = 0.7f)
        val armOpenLm = makeOpenPalm(cy = 0.25f)
        val fistLm = makeClosedFist(cy = 0.7f)
        val armFistLm = makeClosedFist(cy = 0.25f)

        // Cycle 1: drive to SENDING using uptimeMillis-like timestamps (~1,000..4,000ms)
        var t = 1_000L
        repeat(10) { sm.processFrame(LandmarkFrame(t, "Right", openLm)); t += 50L }
        assertEquals(GestureState.TRAY_OPEN, sm.state)
        t += 550L
        repeat(10) { sm.processFrame(LandmarkFrame(t, "Right", fistLm)); t += 50L }
        assertEquals(GestureState.HOLDING, sm.state)
        t += 550L
        repeat(10) { sm.processFrame(LandmarkFrame(t, "Right", armFistLm)); t += 50L }
        assertEquals(GestureState.ARMED, sm.state)
        t += 550L
        repeat(10) { sm.processFrame(LandmarkFrame(t, "Right", armOpenLm)); t += 50L }
        assertEquals(GestureState.SENDING, sm.state)

        // Simulate System.currentTimeMillis() epoch timestamp passed to onTransferComplete (1.79e12ms)
        sm.onTransferComplete(1_795_900_000_000L)
        assertEquals(GestureState.DONE, sm.state)

        // Next camera frames in uptimeMillis clock recover to IDLE after 1,000ms and allow Cycle 2 fist capture
        t += 1_050L
        sm.processFrame(LandmarkFrame(t, "Right", openLm))
        assertEquals(GestureState.IDLE, sm.state)

        t += 550L
        repeat(10) { sm.processFrame(LandmarkFrame(t, "Right", openLm)); t += 50L }
        assertEquals(GestureState.TRAY_OPEN, sm.state)
        t += 550L
        repeat(10) { sm.processFrame(LandmarkFrame(t, "Right", fistLm)); t += 50L }
        assertEquals(GestureState.HOLDING, sm.state)

        // Also verify abort resets SENDING -> IDLE and repeated CrossDeviceHoldTracker locks cleanly
        t += 550L
        repeat(10) { sm.processFrame(LandmarkFrame(t, "Right", armFistLm)); t += 50L }
        t += 550L
        repeat(10) { sm.processFrame(LandmarkFrame(t, "Right", armOpenLm)); t += 50L }
        assertEquals(GestureState.SENDING, sm.state)
        sm.onTransferAborted()
        assertEquals(GestureState.IDLE, sm.state)

        val hold = CrossDeviceHoldTracker()
        val catchTracker = CrossDeviceCatchTracker()
        repeat(2) { round ->
            val base = (round + 1) * 10_000L
            for (f in 0 until 4) hold.processPose(RecognizedPose.FIST, "file_$round.png", 1024L, true, base + f * 33L)
            assertEquals("file_$round.png", hold.heldFileName)
            catchTracker.onRemoteGrabHold("file_$round.png", 1024L, base + 200L)
            catchTracker.clear(resetSuppression = true)
            assertTrue(hold.consumeHeld(base + 300L))
            assertNull(hold.heldFileName)
        }
    }

    @Test
    fun refinedHandLogic_singleDropCloseUpPalmStaleGlitchAndHysteresis() {
        val closeUpPalm = makeOpenPalm(zSpread = 0.045f).map { p ->
            LandmarkPoint(0.5f + (p.x - 0.5f) * 2.5f, 0.65f + (p.y - 0.72f) * 2.5f, p.z * 2.5f)
        }
        assertTrue(FingerLogic.isOpenPalmFacingCamera(LandmarkFrame(0L, "Right", closeUpPalm)))

        val hold = CrossDeviceHoldTracker()
        assertFalse(hold.processPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 100L))
        assertFalse(hold.processPose(RecognizedPose.NO_HAND, "doc.pdf", 1024L, true, 2000L))
        assertFalse(hold.processPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 2033L))
        assertFalse(hold.processPose(RecognizedPose.NO_HAND, "doc.pdf", 1024L, true, 2066L))
        assertFalse(hold.processPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 2100L))
        assertFalse(hold.processPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 2133L))
        assertTrue(hold.processPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 2166L))

        assertTrue(hold.consumeHeld(2200L))
        for (i in 0 until 4) {
            assertFalse(hold.processPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 2300L + i * 33L))
        }
        for (i in 0 until 3) {
            assertFalse(hold.processPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 3300L + i * 33L))
        }
        assertTrue(hold.processPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 3400L))

        val catchTracker = CrossDeviceCatchTracker()
        catchTracker.onRemoteGrabHold("doc.pdf", 1024L, 5000L)
        assertEquals(CatchPhase.WAITING_FOR_FIST, catchTracker.processPose(RecognizedPose.FIST, 5033L))
        assertEquals(CatchPhase.WAITING_FOR_FIST, catchTracker.processPose(RecognizedPose.NO_HAND, 5066L))
        assertEquals(CatchPhase.FIST_DETECTED, catchTracker.processPose(RecognizedPose.FIST, 5100L))

        val sm = GestureStateMachine()
        for (i in 0..15) sm.processFrame(LandmarkFrame(i * 33L, "Right", makeOpenPalm(0.5f, 0.72f)))
        for (i in 0..12) sm.processFrame(LandmarkFrame(1100L + i * 33L, "Right", makeClosedFist(0.5f, 0.72f)))
        for (i in 0..15) sm.processFrame(LandmarkFrame(2200L + i * 33L, "Right", makeClosedFist(0.5f, 0.25f)))
        assertEquals(GestureState.ARMED, sm.state)
        for (i in 0..15) sm.processFrame(LandmarkFrame(3400L + i * 33L, "Right", makeClosedFist(0.5f, 0.52f)))
        assertEquals(GestureState.ARMED, sm.state)
    }
}
