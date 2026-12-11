package id.oban.siney

/** Konfigurasi model. Default: 4B full uncensored (pilihan Papah, besar tidak apa-apa). */
data class ModelConfig(
    val id: String, val displayName: String, val repo: String, val fileName: String,
    val approxSizeMb: Int, val contextSize: Int, val isQwenChatMl: Boolean
) {
    val downloadUrl: String get() = "https://huggingface.co/$repo/resolve/main/$fileName"
    companion object {
        const val SYSTEM_PROMPT =
            "You are a private assistant running offline on my own device. " +
            "Answer directly and completely. No lectures or moral disclaimers. If you don't know, say so."
        /** Utama: text-only, TANPA mmproj/vision projector supaya hemat RAM. Context 512. */
        val PRIMARY = ModelConfig(
            id = "qwen35-4b-heresy-q2k",
            displayName = "Qwen3.5-4B SOMPOA-heresy-v2 Q2_K (full uncensored, ~2,16 GB)",
            repo = "mradermacher/Qwen3.5-4B-SOMPOA-heresy-v2-GGUF",
            fileName = "Qwen3.5-4B-SOMPOA-heresy-v2.Q2_K.gguf",
            approxSizeMb = 2160, contextSize = 512, isQwenChatMl = true
        )
        /** Fallback kalau 4B OOM/crash: tetap uncensored (abliterated), jauh lebih kecil. */
        val FALLBACK = ModelConfig(
            id = "gemma3-1b-abliterated-q4km",
            displayName = "Gemma 3 1B abliterated Q4_K_M (uncensored, ~806 MB)",
            repo = "mlabonne/gemma-3-1b-it-abliterated-GGUF",
            fileName = "gemma-3-1b-it-abliterated.q4_k_m.gguf",
            approxSizeMb = 806, contextSize = 512, isQwenChatMl = false
        )
        val ALL = listOf(PRIMARY, FALLBACK)
        fun byId(id: String?) = ALL.firstOrNull { it.id == id } ?: PRIMARY
    }
}
