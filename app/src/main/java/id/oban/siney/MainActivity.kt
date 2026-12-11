package id.oban.siney

import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private val turns = mutableListOf<ChatTurn>()
    private lateinit var adapter: ChatAdapter
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var settings: Settings
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        settings = Settings(this)
        status = findViewById(R.id.statusText)
        input = findViewById(R.id.inputText)
        val list = findViewById<RecyclerView>(R.id.chatList)
        adapter = ChatAdapter(turns)
        list.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        list.adapter = adapter
        findViewById<View>(R.id.sendButton).setOnClickListener { send() }
        findViewById<View>(R.id.attachButton).setOnClickListener {
            Toast.makeText(this,
                "Buat gambar pakai perintah: /gambar <deskripsi gambarnya>, Pah.",
                Toast.LENGTH_LONG).show()
        }
        // Tekan lama header = pengaturan (API key, server, model).
        findViewById<View>(R.id.headerCard).setOnLongClickListener { showSettings(); true }
        refreshStatus()
        if (settings.apiKey.isBlank()) showWelcome()
    }

    private fun refreshStatus(extra: String? = null) {
        status.text = extra ?: if (settings.apiKey.isBlank())
            "Online • Isi API key dulu (tekan lama header)"
        else "Online • Siap membantu"
    }

    private fun showWelcome() {
        AlertDialog.Builder(this)
            .setTitle("Siney sekarang online, Pah")
            .setMessage(
                "Siney tidak lagi download model gede di HP. Otaknya jalan di server provider " +
                "(DeepSeek V4.1 Flash Uncensored), jadi ringan dan pintar, tapi butuh internet.\n\n" +
                "Langkahnya:\n" +
                "1. Ambil API key gratis di oneaiapikey.com (login Google, buat key di console).\n" +
                "2. Tekan lama header Siney di atas, tempel API key Papah di situ.\n" +
                "3. Chat seperti biasa. Buat gambar: ketik /gambar <deskripsi>.\n\n" +
                "Catatan: chat lewat server provider, jadi jangan kirim private key, seed phrase, " +
                "atau token bot ke Siney ya, Pah."
            )
            .setPositiveButton("Isi API key") { _, _ -> showSettings() }
            .setNegativeButton("Nanti", null)
            .show()
    }

    private fun showSettings() {
        val pad = (16 * resources.displayMetrics.density).toInt()
        fun field(hint: String, value: String, password: Boolean = false): EditText =
            EditText(this).apply {
                this.hint = hint
                setText(value)
                if (password) inputType =
                    android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                setPadding(pad, pad / 2, pad, pad / 2)
            }
        val keyField = field("API key Papah", settings.apiKey, password = true)
        val baseField = field("Base URL server", settings.baseUrl)
        val chatField = field("Model chat", settings.chatModel)
        val imageField = field("Model gambar", settings.imageModel)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(TextView(this@MainActivity).apply { text = "API key (tersimpan hanya di HP ini)" })
            addView(keyField)
            addView(TextView(this@MainActivity).apply { text = "Base URL" })
            addView(baseField)
            addView(TextView(this@MainActivity).apply { text = "Model chat" })
            addView(chatField)
            addView(TextView(this@MainActivity).apply { text = "Model gambar (perintah /gambar)" })
            addView(imageField)
        }
        AlertDialog.Builder(this)
            .setTitle("Pengaturan Siney")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Simpan") { _, _ ->
                settings.apiKey = keyField.text.toString()
                settings.baseUrl = baseField.text.toString().ifBlank { Settings.DEFAULT_BASE }
                settings.chatModel = chatField.text.toString().ifBlank { Settings.DEFAULT_CHAT_MODEL }
                settings.imageModel = imageField.text.toString().ifBlank { Settings.DEFAULT_IMAGE_MODEL }
                refreshStatus()
                Toast.makeText(this, "Pengaturan tersimpan, Pah.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun send() {
        val text = input.text.toString().trim()
        if (text.isEmpty() || busy) return
        if (settings.apiKey.isBlank()) { showWelcome(); return }
        input.text.clear()
        turns += ChatTurn(true, text)
        val replyIndex = turns.size
        val isImage = text.startsWith("/gambar ", ignoreCase = true)
        turns += ChatTurn(false, if (isImage) "Siney membuat gambar…" else "Siney mengetik…")
        adapter.notifyItemRangeInserted(replyIndex - 1, 2)
        scrollToBottom()
        busy = true
        refreshStatus(if (isImage) "Siney membuat gambar…" else "Siney mengetik…")
        val history = turns.dropLast(1)
        thread {
            try {
                if (isImage) {
                    val prompt = text.substring(8).trim()
                    if (prompt.isEmpty()) throw SineyException(
                        "Tulis deskripsi gambarnya ya, Pah. Contoh: /gambar kucing pakai jas di bulan")
                    val url = OnlineClient.image(settings, prompt)
                    runOnUiThread {
                        turns[replyIndex] = ChatTurn(false, "Ini gambarnya, Pah:", url)
                        adapter.notifyItemChanged(replyIndex); scrollToBottom()
                        busy = false; refreshStatus()
                    }
                } else {
                    val streamed = StringBuilder()
                    val reply = OnlineClient.chat(settings, history) { piece ->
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
                        busy = false; refreshStatus()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    turns[replyIndex] = ChatTurn(false, e.message ?: "Ada error, Pah. Coba lagi.")
                    adapter.notifyItemChanged(replyIndex); scrollToBottom()
                    busy = false; refreshStatus()
                }
            }
        }
    }

    private fun scrollToBottom() {
        val list = findViewById<RecyclerView>(R.id.chatList)
        if (turns.isNotEmpty()) list.scrollToPosition(turns.size - 1)
    }

    class ChatAdapter(private val items: List<ChatTurn>) :
        RecyclerView.Adapter<ChatAdapter.Holder>() {
        class Holder(v: View) : RecyclerView.ViewHolder(v) {
            val text: TextView = v.findViewById(R.id.messageText)
            val image: ImageView? = v.findViewById(R.id.messageImage)
        }
        override fun getItemViewType(pos: Int) = if (items[pos].fromUser) 1 else 0
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val layout = if (viewType == 1) R.layout.item_message_user else R.layout.item_message_siney
            return Holder(LayoutInflater.from(parent.context).inflate(layout, parent, false))
        }
        override fun onBindViewHolder(holder: Holder, pos: Int) {
            val turn = items[pos]
            holder.text.text = turn.text
            val img = holder.image ?: return
            val url = turn.imageUrl
            if (url == null) { img.visibility = View.GONE; img.setImageBitmap(null); return }
            img.visibility = View.VISIBLE
            img.setImageBitmap(null)
            thread {
                try {
                    val bytes = if (url.startsWith("data:")) {
                        Base64.decode(url.substringAfter("base64,"), Base64.DEFAULT)
                    } else {
                        URL(url).openStream().use { it.readBytes() }
                    }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    img.post { if (bmp != null) img.setImageBitmap(bmp) }
                } catch (e: Exception) {
                    img.post {
                        img.visibility = View.GONE
                        holder.text.text = turn.text + "\n(Gambar gagal dimuat: ${e.message})"
                    }
                }
            }
        }
        override fun getItemCount() = items.size
    }
}
