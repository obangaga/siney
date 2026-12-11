package id.oban.siney

import java.io.File

data class ChatTurn(val fromUser: Boolean, val text: String)

/**
 * Inference lokal llama.cpp lewat JNI (app/src/main/cpp/llama_jni.cpp).
 * llama.cpp diambil saat build oleh CMake FetchContent (tag v1.0.0),
 * jadi tidak ada submodule/binary di repo ini.
 */
interface LlamaEngine {
    fun load(modelFile: File, cfg: ModelConfig): Result<Unit>
    /** Blocking; panggil dari background thread. onToken dipanggil per potongan teks. */
    fun generate(history: List<ChatTurn>, onToken: (String) -> Unit): String
    /** Minta generate yang sedang jalan berhenti; aman dipanggil dari thread lain. */
    fun cancel()
    fun close()
    val isLoaded: Boolean
}

object PromptBuilder {
    fun build(cfg: ModelConfig, history: List<ChatTurn>): String {
        val sys = ModelConfig.SYSTEM_PROMPT
        return if (cfg.isQwenChatMl) buildString {
            append("<|im_start|>system\n").append(sys).append("<|im_end|>\n")
            history.takeLast(6).forEach { t ->
                append("<|im_start|>").append(if (t.fromUser) "user" else "assistant")
                    .append("\n").append(t.text).append("<|im_end|>\n")
            }
            // Matikan thinking supaya hemat token/RAM di context 512.
            append("<|im_start|>assistant\n<think>\n\n</think>\n\n")
        } else buildString {
            var first = true
            history.takeLast(6).forEach { t ->
                append("<start_of_turn>").append(if (t.fromUser) "user" else "model").append("\n")
                if (first && t.fromUser) { append(sys).append("\n\n"); first = false }
                append(t.text).append("<end_of_turn>\n")
            }
            append("<start_of_turn>model\n")
        }
    }
}

/** Callback streaming dari native; nama method harus persis onToken(String). */
interface TokenCallback {
    fun onToken(piece: String)
}

/** Deklarasi JNI; nama kelas/method harus cocok dengan llama_jni.cpp. */
object NativeLlama {
    init {
        System.loadLibrary("siney_llama")
    }

    external fun nativeLoad(modelPath: String, nCtx: Int, nThreads: Int): Long
    external fun nativeGenerate(
        handle: Long, prompt: String, maxTokens: Int, callback: TokenCallback?
    ): String?
    external fun nativeCancel(handle: Long)
    external fun nativeClose(handle: Long)
    external fun nativeLastError(): String?
}

/**
 * Engine sungguhan: load GGUF uncensored dan generate token demi token,
 * offline, di dalam aplikasi. Text-only, context dari ModelConfig (512).
 */
class NativeLlamaEngine : LlamaEngine {
    private var handle: Long = 0L
    private var loadedFile: File? = null
    private var loadedCfg: ModelConfig? = null

    override val isLoaded: Boolean get() = handle != 0L

    @Synchronized
    override fun load(modelFile: File, cfg: ModelConfig): Result<Unit> {
        if (isLoaded && loadedFile == modelFile && loadedCfg?.id == cfg.id) {
            return Result.success(Unit)
        }
        closeLocked()
        if (!modelFile.exists() || modelFile.length() == 0L) {
            return Result.failure(
                IllegalStateException("File model belum terdownload: ${modelFile.name}")
            )
        }
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val h = try {
            NativeLlama.nativeLoad(modelFile.absolutePath, cfg.contextSize, threads)
        } catch (e: UnsatisfiedLinkError) {
            return Result.failure(
                IllegalStateException(
                    "Library native Siney tidak termuat (${e.message}). " +
                        "APK ini mungkin bukan build arm64-v8a."
                )
            )
        } catch (e: OutOfMemoryError) {
            return Result.failure(
                IllegalStateException(
                    "RAM tidak cukup buat load ${cfg.displayName}, Pah. " +
                        "Tekan lama header Siney, ganti ke fallback Gemma 1B abliterated."
                )
            )
        }
        if (h == 0L) {
            val detail = runCatching { NativeLlama.nativeLastError() }.getOrNull()
            return Result.failure(
                IllegalStateException(
                    "Gagal load model ${cfg.displayName}. " +
                        (detail ?: "Kemungkinan RAM tidak cukup atau file model rusak.")
                )
            )
        }
        handle = h
        loadedFile = modelFile
        loadedCfg = cfg
        return Result.success(Unit)
    }

    override fun generate(history: List<ChatTurn>, onToken: (String) -> Unit): String {
        val h = handle
        val cfg = loadedCfg ?: throw IllegalStateException("Model belum terload.")
        check(h != 0L) { "Model belum terload." }
        val prompt = PromptBuilder.build(cfg, history)
        val callback = object : TokenCallback {
            override fun onToken(piece: String) = onToken(piece)
        }
        // Context 512: jawaban dibatasi 256 token; native juga memangkas
        // prompt dan budget supaya totalnya tidak melewati context.
        val reply = NativeLlama.nativeGenerate(h, prompt, MAX_TOKENS, callback)
            ?: throw IllegalStateException(
                runCatching { NativeLlama.nativeLastError() }.getOrNull()
                    ?: "Generate gagal (mungkin RAM tidak cukup)."
            )
        return reply.ifBlank { "(Siney tidak menghasilkan jawaban. Coba tanya lagi, Pah.)" }
    }

    override fun cancel() {
        val h = handle
        if (h != 0L) runCatching { NativeLlama.nativeCancel(h) }
    }

    @Synchronized
    override fun close() = closeLocked()

    private fun closeLocked() {
        val h = handle
        handle = 0L
        loadedFile = null
        loadedCfg = null
        if (h != 0L) runCatching { NativeLlama.nativeClose(h) }
    }

    private companion object {
        const val MAX_TOKENS = 256
    }
}
