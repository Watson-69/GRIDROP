package local.gripdrop.android.gesture

import kotlin.math.sqrt

/**
 * Geometric finger & palm classification matching spec/fingerlogic.md.
 */
object FingerLogic {

    const val WRIST = 0
    const val THUMB_CMC = 1
    const val THUMB_MCP = 2
    const val THUMB_IP = 3
    const val THUMB_TIP = 4
    const val INDEX_MCP = 5
    const val INDEX_PIP = 6
    const val INDEX_TIP = 8
    const val MIDDLE_MCP = 9
    const val MIDDLE_PIP = 10
    const val MIDDLE_TIP = 12
    const val RING_MCP = 13
    const val RING_PIP = 14
    const val RING_TIP = 16
    const val PINKY_MCP = 17
    const val PINKY_PIP = 18
    const val PINKY_TIP = 20

    private val MCP_INDICES = intArrayOf(THUMB_CMC, INDEX_MCP, MIDDLE_MCP, RING_MCP, PINKY_MCP)
    private val LONG_FINGER_PAIRS = arrayOf(
        INDEX_TIP to INDEX_PIP,
        MIDDLE_TIP to MIDDLE_PIP,
        RING_TIP to RING_PIP,
        PINKY_TIP to PINKY_PIP
    )

    fun distance(a: LandmarkPoint, b: LandmarkPoint): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /**
     * A long finger is extended iff dist(Tip, Wrist) > dist(PIP, Wrist).
     */
    fun isFingerExtended(landmarks: List<LandmarkPoint>, tipIdx: Int, pipIdx: Int): Boolean {
        if (landmarks.size != 21) return false
        val wrist = landmarks[WRIST]
        return distance(landmarks[tipIdx], wrist) > distance(landmarks[pipIdx], wrist)
    }

    /**
     * Thumb extension measured relative to Pinky MCP (Landmark 17):
     * dist(Landmark[4], Landmark[17]) > dist(Landmark[3], Landmark[17]).
     */
    fun isThumbExtended(landmarks: List<LandmarkPoint>): Boolean {
        if (landmarks.size != 21) return false
        val pinkyMcp = landmarks[PINKY_MCP]
        return distance(landmarks[THUMB_TIP], pinkyMcp) > distance(landmarks[THUMB_IP], pinkyMcp)
    }

    /**
     * Computes the normalized z-component of the palm normal vector.
     * Negative values (< -0.2) indicate the palm faces the camera.
     * When [isMirroredSelfie] is true (horizontally flipped front-camera stream
     * paired with MediaPipe selfie-mode handedness), the image X axis is inverted
     * so the cross-product winding swaps to match anatomical palm orientation.
     */
    fun computePalmNormalZ(
        landmarks: List<LandmarkPoint>,
        handedness: String = "Right",
        isMirroredSelfie: Boolean = false
    ): Float {
        if (landmarks.size != 21) return 0f
        val wrist = landmarks[WRIST]
        val indexMcp = landmarks[INDEX_MCP]
        val pinkyMcp = landmarks[PINKY_MCP]

        val ux = indexMcp.x - wrist.x
        val uy = indexMcp.y - wrist.y
        val uz = indexMcp.z - wrist.z

        val vx = pinkyMcp.x - wrist.x
        val vy = pinkyMcp.y - wrist.y
        val vz = pinkyMcp.z - wrist.z

        // Right hand: u x v; Left hand: v x u (inverted on mirrored selfie frames)
        val isLeft = handedness.equals("Left", ignoreCase = true) xor isMirroredSelfie
        val ax = if (isLeft) vx else ux
        val ay = if (isLeft) vy else uy
        val az = if (isLeft) vz else uz

        val bx = if (isLeft) ux else vx
        val by = if (isLeft) uy else vy
        val bz = if (isLeft) uz else vz

        val nx = ay * bz - az * by
        val ny = az * bx - ax * bz
        val nz = ax * by - ay * bx

        val norm = sqrt(nx * nx + ny * ny + nz * nz)
        return if (norm < 1e-6f) 0f else nz / norm
    }

    /**
     * Standard deviation of Z coordinates across the 5 MCP/CMC joints (1, 5, 9, 13, 17).
     */
    fun computeMcpZStdDev(landmarks: List<LandmarkPoint>): Float {
        if (landmarks.size != 21) return Float.MAX_VALUE
        var sum = 0f
        for (idx in MCP_INDICES) sum += landmarks[idx].z
        val mean = sum / MCP_INDICES.size

        var sqSum = 0f
        for (idx in MCP_INDICES) {
            val d = landmarks[idx].z - mean
            sqSum += d * d
        }
        return sqrt(sqSum / MCP_INDICES.size)
    }

    fun isOpenPalmFacingCamera(frame: LandmarkFrame, isMirroredSelfie: Boolean = false): Boolean {
        if (!frame.hasValidHand) return false
        val lm = frame.landmarks
        val allLongExtended = LONG_FINGER_PAIRS.all { (tip, pip) -> isFingerExtended(lm, tip, pip) }
        if (!allLongExtended) return false
        if (!isThumbExtended(lm)) return false

        val normalZ = computePalmNormalZ(lm, frame.handedness, isMirroredSelfie)
        if (normalZ >= -0.15f) return false

        val palmScale = distance(lm[WRIST], lm[MIDDLE_MCP])
        val maxZStdDev = maxOf(0.08f, palmScale * 0.50f)
        val zStdDev = computeMcpZStdDev(lm)
        return zStdDev < maxZStdDev
    }

    fun isClosedFist(frame: LandmarkFrame): Boolean {
        if (!frame.hasValidHand) return false
        val lm = frame.landmarks
        val wrist = lm[WRIST]
        var strictlyCurled = 0
        var totalTipToWrist = 0f

        for ((tip, pip) in LONG_FINGER_PAIRS) {
            val tipDist = distance(lm[tip], wrist)
            val pipDist = distance(lm[pip], wrist)
            totalTipToWrist += tipDist

            // Any clearly extended/pointing finger disqualifies a closed fist
            if (tipDist > pipDist * 1.10f) return false
            if (tipDist <= pipDist * 1.03f) strictlyCurled++
        }
        // Tolerate at most 1 slightly loose curled finger on fast grabs, never >1
        if (strictlyCurled < 3) return false

        val palmScale = distance(wrist, lm[MIDDLE_MCP])
        if ((totalTipToWrist / LONG_FINGER_PAIRS.size) > palmScale * 1.50f) return false

        val maxThumbDist = maxOf(0.12f, palmScale * 0.95f)
        val thumbToIndexPip = distance(lm[THUMB_TIP], lm[INDEX_PIP])
        val thumbToMiddlePip = distance(lm[THUMB_TIP], lm[MIDDLE_PIP])
        val thumbToIndexMcp = distance(lm[THUMB_TIP], lm[INDEX_MCP])
        return thumbToIndexPip < maxThumbDist ||
            thumbToMiddlePip < maxThumbDist ||
            thumbToIndexMcp < maxThumbDist * 0.90f
    }

    /**
     * Tilt-tolerant release check used after a closed fist has locked or while ARMED:
     * triggers cleanly if strict open palm passes, >= 3 long fingers clearly uncurl past PIP,
     * or >= 2 long fingers clearly uncurl alongside an extended thumb.
     */
    fun isHandReleasedOpen(frame: LandmarkFrame, isMirroredSelfie: Boolean = false): Boolean {
        if (!frame.hasValidHand) return false
        if (isOpenPalmFacingCamera(frame, isMirroredSelfie)) return true
        val lm = frame.landmarks
        val wrist = lm[WRIST]
        val extendedCount = LONG_FINGER_PAIRS.count { (tip, pip) ->
            distance(lm[tip], wrist) > distance(lm[pip], wrist) * 1.03f
        }
        if (extendedCount >= 3) return true
        val clearlyExtended = LONG_FINGER_PAIRS.count { (tip, pip) ->
            distance(lm[tip], wrist) > distance(lm[pip], wrist) * 1.08f
        }
        return clearlyExtended >= 2 && isThumbExtended(lm)
    }

    /**
     * Cursor anchor = centroid of Wrist(0), Index MCP(5), Middle MCP(9).
     */
    fun computeAnchorCentroid(landmarks: List<LandmarkPoint>): LandmarkPoint {
        if (landmarks.size != 21) return LandmarkPoint(0.5f, 0.5f, 0f)
        val w = landmarks[WRIST]
        val i = landmarks[INDEX_MCP]
        val m = landmarks[MIDDLE_MCP]
        return LandmarkPoint(
            x = (w.x + i.x + m.x) / 3f,
            y = (w.y + i.y + m.y) / 3f,
            z = (w.z + i.z + m.z) / 3f
        )
    }

    fun lerp(prev: LandmarkPoint, target: LandmarkPoint, alpha: Float = 0.25f): LandmarkPoint {
        val clamped = alpha.coerceIn(0f, 1f)
        return LandmarkPoint(
            x = prev.x + clamped * (target.x - prev.x),
            y = prev.y + clamped * (target.y - prev.y),
            z = prev.z + clamped * (target.z - prev.z)
        )
    }
}
