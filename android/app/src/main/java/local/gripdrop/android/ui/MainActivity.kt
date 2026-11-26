package local.gripdrop.android.ui

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.gripdrop.android.R
import local.gripdrop.android.databinding.ActivityMainBinding
import local.gripdrop.android.model.TransferEntity
import local.gripdrop.android.service.TransferForegroundService
import local.gripdrop.android.transfer.TransferManager
import local.gripdrop.android.transport.HostServer
import local.gripdrop.android.transport.JoinerClient

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var transferManager: TransferManager

    private var hostServer: HostServer? = null
    private var joinerClient: JoinerClient? = null

    // SAF file picker
    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            sendFile(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        transferManager = TransferManager(this)

        setupButtons()
        observeTransfers()
    }

    private fun setupButtons() {
        binding.btnHost.setOnClickListener {
            startHostMode()
        }

        binding.btnJoin.setOnClickListener {
            startJoinerMode()
        }

        binding.btnConfirmCode.setOnClickListener {
            val code = binding.etCodeInput.text.toString().trim()
            if (code.length == 16) {
                confirmJoinCode(code)
            } else {
                showError("CODE_MISMATCH", "Code must be exactly 16 digits")
            }
        }

        binding.btnSelectFile.setOnClickListener {
            openDocumentLauncher.launch(arrayOf("*/*"))
        }

        binding.btnPauseResume.setOnClickListener {
            transferManager.pause()
        }

        binding.btnCancel.setOnClickListener {
            transferManager.cancel()
        }
    }

    private fun startHostMode() {
        binding.tvStatus.text = "Status: Hosting (Waiting for Joiner...)"
        binding.btnHost.isEnabled = false
        binding.btnJoin.isEnabled = false

        val host = HostServer()
        hostServer = host

        // Display 16-digit code in 4x4 format
        val c = host.code
        binding.tvCodeDisplay.text = "${c.substring(0, 4)}  ${c.substring(4, 8)}  ${c.substring(8, 12)}  ${c.substring(12, 16)}"

        host.onPairedCallback = { conn ->
            runOnUiThread {
                binding.tvStatus.text = "Status: Paired! Ready to transfer"
                binding.btnSelectFile.visibility = View.VISIBLE
                listenForIncoming(conn)
            }
        }

        host.onErrorCallback = { code, detail ->
            runOnUiThread {
                showError(code, detail)
            }
        }

        lifecycleScope.launch(Dispatchers.IO) {
            host.start(this)
        }
    }

    private fun startJoinerMode() {
        binding.tvStatus.text = "Status: Joiner Mode"
        binding.etCodeInput.visibility = View.VISIBLE
        binding.btnConfirmCode.visibility = View.VISIBLE
        binding.btnHost.isEnabled = false
        binding.btnJoin.isEnabled = false
    }

    private fun confirmJoinCode(code: String) {
        binding.tvStatus.text = "Status: Connecting to Host..."
        binding.btnConfirmCode.isEnabled = false

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val joiner = JoinerClient("127.0.0.1")
                joinerClient = joiner
                joiner.connectAndHandshake()
                joiner.submitCode(code)

                withContext(Dispatchers.Main) {
                    binding.tvStatus.text = "Status: Connected & Authenticated!"
                    binding.btnSelectFile.visibility = View.VISIBLE
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    binding.btnConfirmCode.isEnabled = true
                    showError("AUTH_ERROR", e.message ?: "Authentication failed")
                }
            }
        }
    }

    private fun sendFile(uri: Uri) {
        val conn = hostServer?.activeConnection ?: joinerClient?.connection ?: return

        binding.layoutTransfer.visibility = View.VISIBLE
        binding.tvTransferFile.text = "Sending: $uri"

        TransferForegroundService.startService(this, "Sending file")

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                transferManager.sendFile(conn, uri, "Peer") { pct ->
                    runOnUiThread {
                        binding.progressBar.progress = pct.toInt()
                        binding.tvProgressDetails.text = "${pct.toInt()}%"
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    showError("TRANSFER_ERROR", e.message ?: "Transfer failed")
                }
            } finally {
                TransferForegroundService.stopService(this@MainActivity)
            }
        }
    }

    private fun listenForIncoming(conn: local.gripdrop.android.transport.SocketConnection) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                TransferForegroundService.startService(this@MainActivity, "Receiving file")
                transferManager.receiveFile(conn, "Sender") { pct ->
                    runOnUiThread {
                        binding.layoutTransfer.visibility = View.VISIBLE
                        binding.progressBar.progress = pct.toInt()
                        binding.tvProgressDetails.text = "${pct.toInt()}%"
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    showError("RECEIVE_ERROR", e.message ?: "Receive failed")
                }
            } finally {
                TransferForegroundService.stopService(this@MainActivity)
            }
        }
    }

    private fun observeTransfers() {
        val adapter = HistoryAdapter { entity ->
            // Share file via FileProvider
            if (entity.path.isNotEmpty()) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = entity.mime
                    putExtra(Intent.EXTRA_STREAM, Uri.parse(entity.path))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(intent, "Share file"))
            }
        }
        binding.rvHistory.layoutManager = LinearLayoutManager(this)
        binding.rvHistory.adapter = adapter

        lifecycleScope.launch {
            transferManager.allTransfers.collectLatest { list ->
                adapter.submitList(list)
            }
        }
    }

    private fun showError(code: String, detail: String) {
        binding.tvErrorBanner.visibility = View.VISIBLE
        binding.tvErrorBanner.text = "Error [$code]: $detail"

        AlertDialog.Builder(this)
            .setTitle("Protocol Error: $code")
            .setMessage(detail)
            .setPositiveButton("OK", null)
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        hostServer?.stop()
        joinerClient?.disconnect()
    }
}

class HistoryAdapter(val onShare: (TransferEntity) -> Unit) :
    RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {

    private var items: List<TransferEntity> = emptyList()

    fun submitList(list: List<TransferEntity>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(
            android.R.layout.simple_list_item_2, parent, false
        )
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.text1.text = "${item.name} (${item.dir.uppercase()})"
        holder.text2.text = "Status: ${item.status} | Size: ${item.size} B | Hash: ${item.sha256.take(8)}..."
        holder.itemView.setOnClickListener { onShare(item) }
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val text1: TextView = view.findViewById(android.R.id.text1)
        val text2: TextView = view.findViewById(android.R.id.text2)
    }
}
