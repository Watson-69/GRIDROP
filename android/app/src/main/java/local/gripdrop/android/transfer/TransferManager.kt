package local.gripdrop.android.transfer

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import local.gripdrop.android.db.GripDropDatabase
import local.gripdrop.android.model.TransferEntity
import local.gripdrop.android.transport.SocketConnection

class TransferManager(val context: Context) {
    private val db = GripDropDatabase.getInstance(context)
    private val dao = db.transferDao()

    private val _activeTransfer = MutableStateFlow<TransferEntity?>(null)
    val activeTransfer = _activeTransfer.asStateFlow()

    private var activeSender: ChunkSender? = null
    private var activeReceiver: ChunkReceiver? = null

    val allTransfers = dao.getAllAsFlow()

    suspend fun sendFile(
        connection: SocketConnection,
        uri: Uri,
        peerName: String,
        onProgress: (Double) -> Unit
    ): TransferEntity = coroutineScope {
        val sender = ChunkSender(connection, context.contentResolver, uri)
        activeSender = sender

        val resolvedSendMime = context.contentResolver.getType(uri)
            ?: android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(sender.fileName.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"

        val entity = TransferEntity(
            id = sender.fileId,
            dir = "send",
            peer = peerName,
            name = sender.fileName,
            mime = resolvedSendMime,
            size = sender.fileSize,
            sha256 = "",
            status = "sending",
            pct = 0.0,
            ts = System.currentTimeMillis(),
            path = uri.toString()
        )
        dao.insertOrUpdate(entity)
        _activeTransfer.value = entity

        val progressJob = launch {
            sender.progress.collectLatest { pct ->
                onProgress(pct)
            }
        }

        try {
            val hash = sender.start()
            progressJob.cancel()
            onProgress(100.0)
            val completed = entity.copy(
                size = sender.fileSize,
                status = "done",
                pct = 100.0,
                sha256 = hash
            )
            dao.insertOrUpdate(completed)
            _activeTransfer.value = completed
            completed
        } catch (e: Exception) {
            progressJob.cancel()
            val failed = entity.copy(status = "failed")
            dao.insertOrUpdate(failed)
            _activeTransfer.value = failed
            throw e
        } finally {
            activeSender = null
        }
    }

    suspend fun receiveFile(
        connection: SocketConnection,
        peerName: String,
        onOffer: ((fileName: String, fileSize: Long) -> Unit)? = null,
        onProgress: (Double) -> Unit
    ): TransferEntity = coroutineScope {
        val receiver = ChunkReceiver(context, connection)
        activeReceiver = receiver

        val dummyId = "recv-${System.currentTimeMillis()}"
        var entity = TransferEntity(
            id = dummyId,
            dir = "receive",
            peer = peerName,
            name = "Incoming...",
            mime = "application/octet-stream",
            size = 0L,
            sha256 = "",
            status = "queued",
            pct = 0.0,
            ts = System.currentTimeMillis(),
            path = ""
        )

        var offerReceived = false
        val progressJob = launch {
            receiver.progress.collect { pct ->
                if (offerReceived) onProgress(pct)
            }
        }

        try {
            val finalUri = receiver.startReceive { fileName, fileSize ->
                offerReceived = true
                entity = entity.copy(
                    name = fileName,
                    mime = receiver.receivedMime,
                    size = fileSize,
                    status = "receiving"
                )
                onOffer?.invoke(fileName, fileSize)
            }
            progressJob.cancel()
            dao.insertOrUpdate(entity)
            onProgress(100.0)
            val completed = entity.copy(
                mime = receiver.receivedMime,
                status = "done",
                pct = 100.0,
                sha256 = receiver.receivedSha256 ?: "",
                path = finalUri.toString()
            )
            dao.insertOrUpdate(completed)
            _activeTransfer.value = completed
            completed
        } catch (e: Exception) {
            progressJob.cancel()
            if (entity.status == "receiving") {
                val failed = entity.copy(status = "failed")
                dao.insertOrUpdate(failed)
                _activeTransfer.value = failed
            }
            throw e
        } finally {
            activeReceiver = null
        }
    }

    fun pause() {
        activeSender?.pause()
    }

    fun resume() {
        activeSender?.resume()
    }

    fun cancel() {
        activeSender?.cancel()
    }

    suspend fun deleteTransfer(id: String) {
        val item = dao.getById(id)
        if (item != null) {
            dao.delete(item)
        }
    }
}
