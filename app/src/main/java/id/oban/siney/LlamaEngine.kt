package id.oban.siney

import java.io.File

data class ChatTurn(val fromUser: Boolean, val text: String)

/**
 * INTEGRATION POINT — inference lokal llama.cpp.
 *
 * UI, download model, prompt, dan pilihan fallback sudah lengkap.
 * Yang belum terhubung: pemanggilan native llama.cpp lewat JNI,
 * karena di VM pembuatan project ini tidak ada Android SDK/NDK
 * untuk memverifikasi build native (lihat README, bagian "Status verifikasi").
 *
 * Untuk mengaktifkan inference sungguhan:
 *  1. git submodule add https://github.com/ggml-org/llama.cpp app/src/main/cpp/llama.cpp
 *  2. Aktifkan externalNativeBuild di app/build.gradle.kts (sudah disiapkan, masih dikomentari)
 *  3. Lengkapi app/src/main/cpp/llama_jni.cpp memakai API llama.cpp
 *     (llama_model_load_from_file, llama_init_from_model dengan n_ctx = contextSize,
 *      llama_sampler_chain, decode token demi token), lalu ganti StubLlamaEngine
 *     di bawah dengan pemanggilan JNI tersebut. Antarmuka ini tidak perlu berubah.
 */
interface LlamaEngine {
    fun load(modelFile: File, cfg: ModelConfig): Result<Unit>
    fun generate(history: List<ChatTurn>, onToken: (String) -> Unit): String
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

/** Placeholder jujur sampai JNI llama.cpp diaktifkan; TIDAK berpura-pura jadi AI. */
class StubLlamaEngine : LlamaEngine {
    private var cfg: ModelConfig? = null
    private var file: File? = null
    override val isLoaded get() = file != null
    override fun load(modelFile: File, cfg: ModelConfig): Result<Unit> {
        this.file = modelFile; this.cfg = cfg; return Result.success(Unit)
    }
    override fun generate(history: List<ChatTurn>, onToken: (String) -> Unit): String {
        val c = cfg ?: ModelConfig.PRIMARY
        val msg = "Model ${c.displayName} sudah terdownload di HP Papah " +
            "(${file?.length()?.div(1024*1024) ?: 0} MB, context ${c.contextSize}, text-only), " +
            "tapi mesin inference native llama.cpp di aplikasi ini belum diaktifkan, jadi Siney belum bisa menjawab. " +
            "Aktifkan JNI llama.cpp mengikuti README bagian 'Mengaktifkan inference'."
        onToken(msg); return msg
    }
    override fun close() { file = null; cfg = null }
}
