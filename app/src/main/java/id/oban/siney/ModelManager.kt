package id.oban.siney

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Download model GGUF sekali saat pertama dibuka. Model TIDAK dibundel di APK. */
class ModelManager(context: Context) {
    private val dir = File(context.filesDir, "models").apply { mkdirs() }
    fun modelFile(cfg: ModelConfig) = File(dir, cfg.fileName)
    fun isDownloaded(cfg: ModelConfig): Boolean {
        val f = modelFile(cfg)
        // Tolak file parsial: minimal 80% dari perkiraan ukuran.
        return f.exists() && f.length() > cfg.approxSizeMb * 1024L * 1024L * 8 / 10
    }
    /** Blocking; panggil dari background thread. onProgress: 0..100, -1 jika ukuran tidak diketahui. */
    fun download(cfg: ModelConfig, onProgress: (Int) -> Unit): File {
        val target = modelFile(cfg)
        if (isDownloaded(cfg)) return target
        val part = File(dir, cfg.fileName + ".part")
        var conn = URL(cfg.downloadUrl).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 30_000; conn.readTimeout = 60_000
        conn.setRequestProperty("User-Agent", "Siney/0.1.0 (Android)")
        // Ikuti redirect manual (Hugging Face -> CDN) bila perlu.
        var redirects = 0
        while (conn.responseCode in 301..308 && redirects < 5) {
            val loc = conn.getHeaderField("Location") ?: break
            conn.disconnect()
            conn = URL(loc).openConnection() as HttpURLConnection
            conn.connectTimeout = 30_000; conn.readTimeout = 60_000
            redirects++
        }
        check(conn.responseCode in 200..299) { "Download gagal: HTTP ${conn.responseCode}" }
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            part.outputStream().use { out ->
                val buf = ByteArray(256 * 1024); var done = 0L; var lastPct = -2
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    val pct = if (total > 0) (done * 100 / total).toInt() else -1
                    if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                }
            }
        }
        check(part.length() > 10 * 1024 * 1024) { "File model terlalu kecil, download tidak lengkap." }
        if (target.exists()) target.delete()
        check(part.renameTo(target)) { "Gagal menyimpan file model." }
        onProgress(100)
        return target
    }
    fun delete(cfg: ModelConfig) { modelFile(cfg).delete(); File(dir, cfg.fileName + ".part").delete() }
}
