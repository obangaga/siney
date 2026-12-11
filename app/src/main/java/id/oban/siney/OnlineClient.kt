package id.oban.siney

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException

data class ChatTurn(val fromUser: Boolean, val text: String, val imageUrl: String? = null)

class SineyException(message: String) : Exception(message)

/** Klien OpenAI-compatible memakai HttpURLConnection + org.json bawaan Android. */
object OnlineClient {

    private fun open(settings: Settings, path: String): HttpURLConnection {
        if (settings.apiKey.isBlank())
            throw SineyException("API key belum diisi, Pah. Tekan lama header Siney, tempel API key Papah di situ.")
        val conn = URL(settings.baseUrl + path).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 30_000
        conn.readTimeout = 180_000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Authorization", "Bearer ${settings.apiKey}")
        return conn
    }

    private fun friendlyError(code: Int, body: String): SineyException {
        val detail = try {
            JSONObject(body).optJSONObject("error")?.optString("message") ?: body.take(200)
        } catch (e: Exception) { body.take(200) }
        return SineyException(when (code) {
            401, 403 -> "API key ditolak provider (HTTP $code), Pah. Cek lagi key-nya, atau akun Papah mungkin perlu verifikasi (Verified Go) dulu. Detail: $detail"
            404 -> "Model atau endpoint tidak ditemukan (HTTP 404), Pah. Cek nama model di pengaturan. Detail: $detail"
            429 -> "Batas gratisan habis / terlalu cepat (HTTP 429), Pah. Tunggu sebentar atau coba lagi besok. Detail: $detail"
            in 500..599 -> "Server provider lagi bermasalah (HTTP $code), Pah. Coba lagi nanti. Detail: $detail"
            else -> "Provider menolak permintaan (HTTP $code), Pah. Detail: $detail"
        })
    }

    /** Chat streaming SSE. onPiece dipanggil dari thread latar untuk tiap potongan teks. */
    fun chat(settings: Settings, history: List<ChatTurn>, onPiece: (String) -> Unit): String {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", Settings.SYSTEM_PROMPT))
        history.takeLast(20).forEach { turn ->
            if (turn.text.isNotBlank())
                messages.put(JSONObject()
                    .put("role", if (turn.fromUser) "user" else "assistant")
                    .put("content", turn.text))
        }
        val payload = JSONObject()
            .put("model", settings.chatModel)
            .put("messages", messages)
            .put("stream", true)
        val conn = try { open(settings, "/chat/completions") }
            catch (e: SineyException) { throw e }
            catch (e: Exception) { throw SineyException("Alamat server tidak valid, Pah. Cek base URL di pengaturan.") }
        try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val body = conn.errorStream?.bufferedReader()?.readText() ?: ""
                throw friendlyError(code, body)
            }
            val full = StringBuilder()
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    try {
                        val delta = JSONObject(data).optJSONArray("choices")
                            ?.optJSONObject(0)?.optJSONObject("delta")
                        val piece = delta?.optString("content") ?: ""
                        if (piece.isNotEmpty()) { full.append(piece); onPiece(piece) }
                    } catch (e: Exception) { /* baris SSE tidak dikenal, lewati */ }
                }
            }
            if (full.isEmpty()) throw SineyException("Server menjawab kosong, Pah. Coba kirim lagi.")
            return full.toString()
        } catch (e: SineyException) { throw e }
        catch (e: UnknownHostException) {
            throw SineyException("Tidak ada internet, Pah. Siney online butuh koneksi.")
        } catch (e: Exception) {
            throw SineyException("Gagal menghubungi server, Pah: ${e.message}")
        } finally { conn.disconnect() }
    }

    /** Buat gambar. Mengembalikan URL gambar, atau data URI base64. */
    fun image(settings: Settings, prompt: String): String {
        val payload = JSONObject()
            .put("model", settings.imageModel)
            .put("prompt", prompt)
            .put("n", 1)
        val conn = open(settings, "/images/generations")
        try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText() ?: ""
            if (code !in 200..299) throw friendlyError(code, body)
            val first = JSONObject(body).optJSONArray("data")?.optJSONObject(0)
                ?: throw SineyException("Server tidak mengembalikan gambar, Pah.")
            val url = first.optString("url")
            if (url.isNotBlank()) return url
            val b64 = first.optString("b64_json")
            if (b64.isNotBlank()) return "data:image/png;base64,$b64"
            throw SineyException("Format gambar dari server tidak dikenal, Pah.")
        } catch (e: SineyException) { throw e }
        catch (e: UnknownHostException) {
            throw SineyException("Tidak ada internet, Pah. Siney online butuh koneksi.")
        } catch (e: Exception) {
            throw SineyException("Gagal membuat gambar, Pah: ${e.message}")
        } finally { conn.disconnect() }
    }
}
