package local.gripdrop.android.gesture

import kotlinx.serialization.Serializable

@Serializable
data class LandmarkPoint(
    val x: Float,
    val y: Float,
    val z: Float
)

/**
 * Pure data seam between vision providers (CameraX/MediaPipe or recorded JSON replay)
 * and GestureStateMachine. Never contains raw pixel buffers or camera frames.
 */
@Serializable
data class LandmarkFrame(
    val timestampMs: Long,
    val handedness: String = "Right",
    val landmarks: List<LandmarkPoint> = emptyList()
) {
    val hasValidHand: Boolean
        get() = landmarks.size == 21 && landmarks.all {
            it.x.isFinite() && it.y.isFinite() && it.z.isFinite()
        }
}
