package local.gripdrop.shared.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator

/**
 * GripDrop protocol error codes enum per spec/protocol.md and shared/messages.schema.json.
 */
@Serializable
enum class ErrorCode {
    @SerialName("CODE_MISMATCH") CODE_MISMATCH,
    @SerialName("PEER_BUSY") PEER_BUSY,
    @SerialName("PEER_LEFT") PEER_LEFT,
    @SerialName("HASH_MISMATCH") HASH_MISMATCH,
    @SerialName("DISK_FULL") DISK_FULL,
    @SerialName("RESUME_FAILED") RESUME_FAILED,
    @SerialName("RATE_LIMITED") RATE_LIMITED
}

/**
 * Base polymorphic interface for all GripDrop wire messages.
 * Discriminated on "type".
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("type")
sealed interface GripDropMessage

@Serializable
@SerialName("hello")
data class HelloMessage(
    val devId: String,
    val name: String,
    val salt: String
) : GripDropMessage

@Serializable
@SerialName("welcome")
data class WelcomeMessage(
    val devId: String,
    val name: String,
    val salt: String,
    val codeTtlSec: Int
) : GripDropMessage

@Serializable
@SerialName("offer")
data class OfferMessage(
    val fileId: String,
    val name: String,
    val size: Long,
    val mime: String,
    val sha256: String,
    val chunks: Int
) : GripDropMessage

@Serializable
@SerialName("accept")
data class AcceptMessage(
    val fileId: String
) : GripDropMessage

@Serializable
@SerialName("reject")
data class RejectMessage(
    val fileId: String,
    val reason: String? = null
) : GripDropMessage

@Serializable
@SerialName("chunk")
data class ChunkMessage(
    val fileId: String,
    val seq: Int,
    val offset: Long,
    val bytes: String
) : GripDropMessage

@Serializable
@SerialName("ack")
data class AckMessage(
    val fileId: String,
    val seq: Int,
    val offset: Long
) : GripDropMessage

@Serializable
@SerialName("progress")
data class ProgressMessage(
    val fileId: String,
    val pct: Double,
    val bps: Double
) : GripDropMessage

@Serializable
@SerialName("pause")
data class PauseMessage(
    val fileId: String
) : GripDropMessage

@Serializable
@SerialName("resume")
data class ResumeMessage(
    val fileId: String,
    val offset: Long
) : GripDropMessage

@Serializable
@SerialName("cancel")
data class CancelMessage(
    val fileId: String,
    val reason: String? = null
) : GripDropMessage

@Serializable
@SerialName("done")
data class DoneMessage(
    val fileId: String,
    val sha256: String
) : GripDropMessage

@Serializable
@SerialName("error")
data class ErrorMessage(
    val code: ErrorCode,
    val detail: String? = null
) : GripDropMessage

@Serializable
@SerialName("leave")
data class LeaveMessage(
    val reason: String? = null
) : GripDropMessage

@Serializable
@SerialName("heartbeat")
class HeartbeatMessage : GripDropMessage {
    override fun equals(other: Any?): Boolean = other is HeartbeatMessage
    override fun hashCode(): Int = javaClass.hashCode()
}

@Serializable
@SerialName("heartbeat_ack")
class HeartbeatAckMessage : GripDropMessage {
    override fun equals(other: Any?): Boolean = other is HeartbeatAckMessage
    override fun hashCode(): Int = javaClass.hashCode()
}

/**
 * Protocol serialization helper configured per GripDrop specification.
 */
object GripDropProtocol {
    val json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        isLenient = false
    }

    fun encode(message: GripDropMessage): String = json.encodeToString(GripDropMessage.serializer(), message)
    fun decode(payload: String): GripDropMessage = json.decodeFromString(GripDropMessage.serializer(), payload)
}
