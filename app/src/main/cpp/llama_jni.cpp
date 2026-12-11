// JNI bridge llama.cpp untuk Siney — inference lokal sungguhan, offline.
//
// Model GGUF di-load dari file hasil download (lihat ModelManager.kt),
// text-only tanpa mmproj/vision, context kecil (512) supaya hemat RAM.
// Prompt sudah dibentuk di Kotlin (PromptBuilder: ChatML untuk Qwen,
// format Gemma untuk fallback) termasuk system prompt uncensored-nya;
// di sini prompt ditokenisasi dengan parse_special=true supaya token
// khusus seperti <|im_start|> dan <start_of_turn> dikenali.
//
// API yang dipakai adalah API publik stabil llama.h tag v1.0.0
// (dipin di CMakeLists.txt). Jangan pakai fungsi deprecated lama
// (llama_load_model_from_file, llama_new_context_with_model, dst).
#include <jni.h>
#include <android/log.h>

#include "llama.h"

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#define LOG_TAG "SineyLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

struct Engine {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_sampler * sampler = nullptr;
    int n_ctx = 512;
    std::atomic<bool> cancel{false};
    // generate() dan close() saling eksklusif; cancel() sengaja TIDAK
    // mengambil mutex ini supaya bisa menghentikan generate yang jalan.
    std::mutex mutex;
};

std::mutex g_error_mutex;
std::string g_last_error;

void set_error(const std::string & msg) {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    g_last_error = msg;
    LOGE("%s", msg.c_str());
}

void clear_error() {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    g_last_error.clear();
}

std::string get_string(JNIEnv * env, jstring s) {
    if (s == nullptr) return {};
    const char * chars = env->GetStringUTFChars(s, nullptr);
    if (chars == nullptr) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

// Panjang prefix yang merupakan UTF-8 lengkap. Token piece bisa memotong
// karakter multibyte di tengah; NewStringUTF tidak boleh diberi potongan
// seperti itu, jadi sisa byte ditahan sampai token berikutnya melengkapinya.
size_t utf8_complete_prefix(const std::string & s) {
    size_t i = 0;
    while (i < s.size()) {
        const unsigned char c = static_cast<unsigned char>(s[i]);
        size_t len = 0;
        if (c < 0x80) len = 1;
        else if ((c & 0xE0) == 0xC0) len = 2;
        else if ((c & 0xF0) == 0xE0) len = 3;
        else if ((c & 0xF8) == 0xF0) len = 4;
        else return i; // byte tidak valid: berhenti sebelum byte ini
        if (i + len > s.size()) return i; // belum lengkap
        i += len;
    }
    return i;
}

bool ends_with(const std::string & s, const char * suffix) {
    const size_t n = std::strlen(suffix);
    return s.size() >= n && s.compare(s.size() - n, n, suffix) == 0;
}

void free_engine(Engine * e) {
    if (e->sampler != nullptr) llama_sampler_free(e->sampler);
    if (e->ctx != nullptr) llama_free(e->ctx);
    if (e->model != nullptr) llama_model_free(e->model);
    delete e;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_id_oban_siney_NativeLlama_nativeLoad(
        JNIEnv * env, jobject /*thiz*/, jstring model_path, jint n_ctx, jint n_threads) {
    clear_error();
    const std::string path = get_string(env, model_path);
    if (path.empty()) {
        set_error("Path model kosong.");
        return 0;
    }

    static std::once_flag backend_once;
    std::call_once(backend_once, [] { llama_backend_init(); });

    auto * engine = new Engine();
    engine->n_ctx = std::max(128, static_cast<int>(n_ctx));

    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;   // CPU saja: paling kompatibel di HP
    // llama.cpp v1.0.0: use_mmap/use_mlock diganti load_mode.
    // MMAP = hemat RAM, file dipetakan dari storage, tanpa kunci RAM.
    model_params.load_mode = LLAMA_LOAD_MODE_MMAP;

    engine->model = llama_model_load_from_file(path.c_str(), model_params);
    if (engine->model == nullptr) {
        set_error("Gagal load model GGUF (file rusak/tidak lengkap, arsitektur "
                  "tidak didukung llama.cpp v1.0.0, atau RAM tidak cukup): " + path);
        delete engine;
        return 0;
    }
    engine->vocab = llama_model_get_vocab(engine->model);

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = static_cast<uint32_t>(engine->n_ctx);
    ctx_params.n_batch = static_cast<uint32_t>(engine->n_ctx);
    ctx_params.n_ubatch = 128;
    const int threads = std::clamp(static_cast<int>(n_threads), 1, 8);
    ctx_params.n_threads = threads;
    ctx_params.n_threads_batch = threads;

    engine->ctx = llama_init_from_model(engine->model, ctx_params);
    if (engine->ctx == nullptr) {
        set_error("Gagal membuat context llama.cpp (RAM tidak cukup untuk "
                  "KV cache context " + std::to_string(engine->n_ctx) + ").");
        free_engine(engine);
        return 0;
    }

    llama_sampler_chain_params sampler_params = llama_sampler_chain_default_params();
    engine->sampler = llama_sampler_chain_init(sampler_params);
    if (engine->sampler == nullptr) {
        set_error("Gagal membuat sampler llama.cpp.");
        free_engine(engine);
        return 0;
    }
    llama_sampler_chain_add(engine->sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(engine->sampler, llama_sampler_init_top_p(0.95f, 1));
    llama_sampler_chain_add(engine->sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(engine->sampler, llama_sampler_init_dist(1234));

    LOGI("Model terload: %s (n_ctx=%d, threads=%d)", path.c_str(), engine->n_ctx, threads);
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT jstring JNICALL
Java_id_oban_siney_NativeLlama_nativeGenerate(
        JNIEnv * env, jobject /*thiz*/, jlong handle, jstring prompt,
        jint max_tokens, jobject callback) {
    clear_error();
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (engine == nullptr || engine->ctx == nullptr || engine->sampler == nullptr) {
        set_error("Model belum terload.");
        return nullptr;
    }
    const std::string prompt_text = get_string(env, prompt);
    if (prompt_text.empty()) {
        set_error("Prompt kosong.");
        return nullptr;
    }

    // Method callback Kotlin: TokenCallback.onToken(String)
    jclass callback_class = nullptr;
    jmethodID on_token = nullptr;
    if (callback != nullptr) {
        callback_class = env->GetObjectClass(callback);
        if (callback_class != nullptr) {
            on_token = env->GetMethodID(callback_class, "onToken", "(Ljava/lang/String;)V");
            if (on_token == nullptr) env->ExceptionClear();
        }
    }

    std::lock_guard<std::mutex> lock(engine->mutex);
    engine->cancel.store(false);

    // Tokenisasi (add_special=true: BOS Gemma ditambahkan bila vocab memintanya;
    // parse_special=true: token ChatML/Gemma di prompt dikenali).
    int32_t needed = -llama_tokenize(
            engine->vocab, prompt_text.c_str(),
            static_cast<int32_t>(prompt_text.size()),
            nullptr, 0, true, true);
    if (needed <= 0) {
        set_error("Tokenisasi prompt gagal.");
        return nullptr;
    }
    std::vector<llama_token> tokens(static_cast<size_t>(needed));
    const int32_t n_tokens = llama_tokenize(
            engine->vocab, prompt_text.c_str(),
            static_cast<int32_t>(prompt_text.size()),
            tokens.data(), needed, true, true);
    if (n_tokens < 0) {
        set_error("Tokenisasi prompt gagal.");
        return nullptr;
    }
    tokens.resize(static_cast<size_t>(n_tokens));

    // Context cuma 512: sisakan ruang untuk jawaban. Kalau prompt kepanjangan,
    // buang token paling awal (riwayat lama) dan pertahankan ekor prompt
    // (pertanyaan terakhir + header assistant).
    const int reserve = 64;
    const int max_prompt = std::max(16, engine->n_ctx - reserve);
    if (static_cast<int>(tokens.size()) > max_prompt) {
        tokens.erase(tokens.begin(),
                     tokens.begin() + (static_cast<int>(tokens.size()) - max_prompt));
    }
    const int budget = std::clamp(static_cast<int>(max_tokens), 1,
                                  std::max(1, engine->n_ctx - static_cast<int>(tokens.size()) - 1));

    llama_memory_clear(llama_get_memory(engine->ctx), true);

    llama_batch batch = llama_batch_get_one(tokens.data(), static_cast<int32_t>(tokens.size()));
    if (llama_decode(engine->ctx, batch) != 0) {
        set_error("llama_decode gagal saat memproses prompt (mungkin RAM tidak cukup).");
        return nullptr;
    }

    std::string output;
    std::string pending; // byte UTF-8 yang belum lengkap untuk callback
    for (int i = 0; i < budget; ++i) {
        if (engine->cancel.load()) break;

        const llama_token token = llama_sampler_sample(engine->sampler, engine->ctx, -1);
        if (llama_vocab_is_eog(engine->vocab, token)) break;

        char buf[256];
        int32_t piece_len = llama_token_to_piece(
                engine->vocab, token, buf, static_cast<int32_t>(sizeof(buf)), 0, false);
        if (piece_len < 0) {
            std::vector<char> big(static_cast<size_t>(-piece_len));
            piece_len = llama_token_to_piece(
                    engine->vocab, token, big.data(),
                    static_cast<int32_t>(big.size()), 0, false);
            if (piece_len > 0) {
                output.append(big.data(), static_cast<size_t>(piece_len));
                pending.append(big.data(), static_cast<size_t>(piece_len));
            }
        } else if (piece_len > 0) {
            output.append(buf, static_cast<size_t>(piece_len));
            pending.append(buf, static_cast<size_t>(piece_len));
        }

        // Stop-string pengaman bila token akhir tidak terdaftar sebagai EOG.
        bool stop = false;
        for (const char * marker : {"<|im_end|>", "<end_of_turn>", "<|endoftext|>"}) {
            if (ends_with(output, marker)) {
                output.resize(output.size() - std::strlen(marker));
                stop = true;
                break;
            }
        }

        if (callback != nullptr && on_token != nullptr && !pending.empty()) {
            const size_t complete = utf8_complete_prefix(pending);
            if (complete > 0) {
                jstring piece = env->NewStringUTF(pending.substr(0, complete).c_str());
                if (piece != nullptr) {
                    env->CallVoidMethod(callback, on_token, piece);
                    env->DeleteLocalRef(piece);
                }
                if (env->ExceptionCheck()) env->ExceptionClear();
                pending.erase(0, complete);
            }
        }
        if (stop) break;

        llama_token next = token;
        llama_batch next_batch = llama_batch_get_one(&next, 1);
        if (llama_decode(engine->ctx, next_batch) != 0) {
            if (output.empty()) {
                set_error("llama_decode gagal saat generate (mungkin RAM tidak cukup).");
                return nullptr;
            }
            break; // kembalikan jawaban parsial yang sudah ada
        }
    }

    // Rapikan whitespace di awal/akhir jawaban.
    const size_t first = output.find_first_not_of(" \t\r\n");
    if (first == std::string::npos) output.clear();
    else {
        const size_t last = output.find_last_not_of(" \t\r\n");
        output = output.substr(first, last - first + 1);
    }
    return env->NewStringUTF(output.c_str());
}

JNIEXPORT void JNICALL
Java_id_oban_siney_NativeLlama_nativeCancel(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (engine != nullptr) engine->cancel.store(true);
}

JNIEXPORT void JNICALL
Java_id_oban_siney_NativeLlama_nativeClose(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (engine == nullptr) return;
    engine->cancel.store(true);
    // Tunggu generate yang sedang jalan selesai/dibatalkan sebelum free,
    // supaya tidak use-after-free.
    std::lock_guard<std::mutex> lock(engine->mutex);
    free_engine(engine);
}

JNIEXPORT jstring JNICALL
Java_id_oban_siney_NativeLlama_nativeLastError(JNIEnv * env, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    if (g_last_error.empty()) return nullptr;
    return env->NewStringUTF(g_last_error.c_str());
}

} // extern "C"
