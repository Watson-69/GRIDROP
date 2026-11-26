package local.gripdrop.android.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Transfers table data model matching MASTER CONTEXT specification:
 * transfers(id, dir, peer, name, mime, size, sha256, status, pct, ts, path)
 * status in {queued, sending, paused, done, failed}
 */
@Entity(tableName = "transfers")
data class TransferEntity(
    @PrimaryKey
    val id: String,
    val dir: String,       // "send" or "receive"
    val peer: String,      // Peer name or ID
    val name: String,      // File name
    val mime: String,      // MIME type
    val size: Long,        // Size in bytes
    val sha256: String,    // Expected/computed SHA-256 hash
    val status: String,    // "queued", "sending", "paused", "done", "failed"
    val pct: Double,       // Progress percentage 0.0 - 100.0
    val ts: Long,          // Timestamp (epoch millis)
    val path: String       // Destination or source path/uri
)
