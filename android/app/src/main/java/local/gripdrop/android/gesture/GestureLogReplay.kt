package local.gripdrop.android.gesture

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class RecordedGestureLog(
    val version: String,
    val fps: Int,
    val durationMs: Long,
    val transferCompleteAtMs: Long,
    val frames: List<LandmarkFrame>
)

object GestureLogReplay {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(rawJson: String): RecordedGestureLog = json.decodeFromString(rawJson)

    fun replay(
        log: RecordedGestureLog,
        machine: GestureStateMachine = GestureStateMachine()
    ): GestureStateMachine {
        var transferCompleted = false
        for (frame in log.frames) {
            if (!transferCompleted && frame.timestampMs >= log.transferCompleteAtMs) {
                machine.onTransferComplete(frame.timestampMs)
                transferCompleted = true
            }
            machine.processFrame(frame)
        }
        return machine
    }
}
