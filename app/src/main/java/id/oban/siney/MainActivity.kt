package id.oban.siney

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private val turns = mutableListOf<ChatTurn>()
    private lateinit var adapter: ChatAdapter
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var models: ModelManager
    private var engine: LlamaEngine = NativeLlamaEngine()
    private var busy = false
    @Volatile private var generating = false

    private val prefs get() = getSharedPreferences("siney", Context.MODE_PRIVATE)
    private var cfg: ModelConfig
        get() = ModelConfig.byId(prefs.getString("model_id", null))
        set(v) = prefs.edit().putString("model_id", v.id).apply()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        models = ModelManager(this)
        status = findViewById(R.id.statusText)
        input = findViewById(R.id.inputText)
        val list = findViewById<RecyclerView>(R.id.chatList)
        adapter = ChatAdapter(turns)
        list.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        list.adapter = adapter
        findViewById<View>(R.id.sendButton).setOnClickListener { send() }
        findViewById<View>(R.id.attachButton).setOnClickListener {
            Toast.makeText(this, "Lampiran belum aktif — Siney versi ini text saja, tanpa vision, biar hemat RAM.", Toast.LENGTH_LONG).show()
        }
        // Tekan lama header = ganti model (4B utama <-> fallback 1B).
        findViewById<View>(R.id.headerCard).setOnLongClickListener { showModelChooser(); true }
        refreshStatus()
        if (!models.isDownloaded(cfg)) showFirstLaunchDialog()
    }

    private fun refreshStatus(extra: String? = null) {
        status.text = extra ?: if (models.isDownloaded(cfg)) "Online • Siap membantu"
            else "Online • Model belum terdownload"
    }

    private fun showFirstLaunchDialog() {
        AlertDialog.Builder(this)
            .setTitle("Download model Siney?")
            .setMessage(
                "Siney jalan lokal dan offline, full uncensored. Model utama " +
                "${ModelConfig.PRIMARY.displayName} akan di-download sekali dari Hugging Face " +
                "(sekitar 2,16 GB, pakai Wi-Fi ya, Pah).\n\n" +
                "Peringatan RAM: model 4B ini pernah crash di PocketPal di HP Papah. " +
                "Di aplikasi ini dia text-only tanpa vision dan context cuma 512 supaya lebih ringan, " +
                "tapi tetap bisa keluar sendiri kalau RAM tidak cukup. Kalau itu terjadi, ganti ke fallback " +
                "Gemma 1B abliterated (tetap uncensored, ~806 MB) dengan tekan lama header Siney."
            )
            .setPositiveButton("Download 4B") { _, _ -> cfg = ModelConfig.PRIMARY; downloadModel() }
            .setNeutralButton("Pakai fallback 1B") { _, _ -> cfg = ModelConfig.FALLBACK; downloadModel() }
            .setNegativeButton("Nanti", null)
            .show()
    }

    private fun showModelChooser() {
        val names = ModelConfig.ALL.map { it.displayName }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Pilih model (keduanya uncensored)")
            .setItems(names) { _, i ->
                cfg = ModelConfig.ALL[i]; engine.cancel(); engine.close(); refreshStatus()
                if (!models.isDownloaded(cfg)) downloadModel()
                else Toast.makeText(this, "Model diganti: ${cfg.displayName}", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun downloadModel() {
        if (busy) return; busy = true
        val c = cfg
        refreshStatus("Mengunduh model… 0%")
        thread {
            try {
                val f = models.download(c) { pct ->
                    runOnUiThread { refreshStatus(if (pct >= 0) "Mengunduh model… $pct%" else "Mengunduh model…") }
                }
                engine.load(f, c).getOrThrow()
                runOnUiThread { busy = false; refreshStatus(); toast("Model siap: ${c.displayName}") }
            } catch (e: Exception) {
                runOnUiThread { busy = false; refreshStatus(); toast(e.message ?: "Download/load model gagal") }
            }
        }
    }

    private fun send() {
        // Tap kirim saat Siney menjawab = berhenti generate (tampilan tidak berubah).
        if (generating) { engine.cancel(); return }
        val text = input.text.toString().trim()
        if (text.isEmpty() || busy) return
        if (!models.isDownloaded(cfg)) { showFirstLaunchDialog(); return }
        input.text.clear()
        turns += ChatTurn(true, text)
        val replyIndex = turns.size
        turns += ChatTurn(false, "…")
        adapter.notifyItemRangeInserted(replyIndex - 1, 2)
        scrollToBottom()
        busy = true; generating = true; refreshStatus("Siney berpikir… (tap kirim untuk berhenti)")
        val history = turns.dropLast(1)
        val streamed = StringBuilder()
        thread {
            try {
                if (!engine.isLoaded) engine.load(models.modelFile(cfg), cfg).getOrThrow()
                val reply = engine.generate(history) { piece ->
                    streamed.append(piece)
                    val partial = streamed.toString()
                    runOnUiThread {
                        if (replyIndex < turns.size) {
                            turns[replyIndex] = ChatTurn(false, partial)
                            adapter.notifyItemChanged(replyIndex); scrollToBottom()
                        }
                    }
                }
                runOnUiThread {
                    turns[replyIndex] = ChatTurn(false, reply)
                    adapter.notifyItemChanged(replyIndex); scrollToBottom()
                    busy = false; generating = false; refreshStatus()
                }
            } catch (e: OutOfMemoryError) {
                runOnUiThread {
                    turns[replyIndex] = ChatTurn(false,
                        "RAM tidak cukup buat model ini, Pah. Tekan lama header Siney, ganti ke fallback Gemma 1B abliterated.")
                    adapter.notifyItemChanged(replyIndex); busy = false; generating = false; refreshStatus()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    turns[replyIndex] = ChatTurn(false, "Error: ${e.message}")
                    adapter.notifyItemChanged(replyIndex); busy = false; generating = false; refreshStatus()
                }
            }
        }
    }

    private fun scrollToBottom() {
        val list = findViewById<RecyclerView>(R.id.chatList)
        if (turns.isNotEmpty()) list.scrollToPosition(turns.size - 1)
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    override fun onDestroy() { engine.cancel(); engine.close(); super.onDestroy() }

    class ChatAdapter(private val items: List<ChatTurn>) :
        RecyclerView.Adapter<ChatAdapter.Holder>() {
        class Holder(v: View) : RecyclerView.ViewHolder(v) {
            val text: TextView = v.findViewById(R.id.messageText)
        }
        override fun getItemViewType(pos: Int) = if (items[pos].fromUser) 1 else 0
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val layout = if (viewType == 1) R.layout.item_message_user else R.layout.item_message_siney
            return Holder(LayoutInflater.from(parent.context).inflate(layout, parent, false))
        }
        override fun onBindViewHolder(holder: Holder, pos: Int) { holder.text.text = items[pos].text }
        override fun getItemCount() = items.size
    }
}
