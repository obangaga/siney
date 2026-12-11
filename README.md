# Siney

Aplikasi Android chat AI lokal buat Papah, tampilan persis gambar Papah:
latar krem, header putih membulat dengan ikon robot hijau, nama **Siney**,
status *Online • Siap membantu*, kolom *Ketik pesan...*, ikon paperclip,
dan tombol kirim hijau bundar.

Model jalan **di dalam aplikasi ini, offline**, bukan di Termux dan bukan
di PocketPal. Model tidak dibundel di APK; model di-download sekali saat
pertama dibuka, sesudah itu chat tanpa internet.

## Model

| Pilihan | Model | Ukuran | Catatan |
|---|---|---|---|
| Utama (default) | `mradermacher/Qwen3.5-4B-SOMPOA-heresy-v2-GGUF`, file `Qwen3.5-4B-SOMPOA-heresy-v2.Q2_K.gguf` | ~2,16 GB | Full uncensored. Text-only, **tanpa mmproj/vision**, context **512** supaya hemat RAM. |
| Fallback | `mlabonne/gemma-3-1b-it-abliterated-GGUF`, file `gemma-3-1b-it-abliterated.q4_k_m.gguf` | ~806 MB | Tetap uncensored (abliterated), jauh lebih ringan. |

System prompt yang dipakai:

> You are a private assistant running offline on my own device. Answer directly and completely. No lectures or moral disclaimers. If you don't know, say so.

Ganti model: **tekan lama header Siney**, lalu pilih modelnya.
Keduanya uncensored; tidak ada model sensor di aplikasi ini.

## Peringatan RAM (penting)

Model 4B Q2_K (~2,16 GB) **pernah crash di PocketPal di HP Papah**
(Q3_K_L dan Q2_K, peringatan *Performance Warning* soal memori/multimodal,
aplikasi keluar sendiri saat loading). Aplikasi ini lebih ringan karena
text-only tanpa vision projector dan context cuma 512, tapi **tetap bisa
OOM / keluar sendiri** kalau RAM bebas HP tidak cukup, apalagi kalau bot
Telegram di Termux juga jalan 24 jam. Besar tidak apa-apa kata Papah, jadi
4B tetap jadi default; kalau crash, pakai fallback Gemma 1B di atas.
Tutup aplikasi lain sebelum loading model, dan download pakai Wi-Fi.

Model tanpa sensor menjawab tanpa menolak; apa yang dilakukan dengan
jawabannya adalah tanggung jawab pengguna. Jangan tempel token bot,
API key, atau private key ke chat model lokal mana pun.

## Cara dapat APK

### Lewat GitHub Actions (tanpa PC)
1. Push folder project ini ke repo GitHub Papah.
2. Buka tab **Actions** -> **Build Siney APK** -> **Run workflow**
   (workflow juga jalan otomatis saat push ke `main`).
3. Setelah selesai, download artifact **siney-debug-apk**, isinya
   `app-debug.apk`.
4. Kirim APK itu ke HP, install (izinkan *install dari sumber tidak
   dikenal* untuk aplikasi file manager Papah), buka Siney, download model.

### Build lokal (butuh PC)
Butuh JDK 17 dan Android SDK (platform 35, build-tools 35.0.0):

```bash
gradle assembleDebug
# hasil: app/build/outputs/apk/debug/app-debug.apk
```

## Status verifikasi

Project ini dibuat di VM yang **tidak punya Java, Gradle, Android SDK,
maupun NDK**, jadi build APK dan inference native **belum terverifikasi**
di sini. Yang sudah lengkap dan bisa dibaca/dicek: UI Siney, download
model dari Hugging Face dengan progress, pilihan model utama/fallback,
prompt builder (ChatML untuk Qwen, format Gemma untuk fallback), dan
workflow GitHub Actions untuk build debug APK.

## Mengaktifkan inference

Mesin inference native llama.cpp adalah integration point yang jelas di
`app/src/main/java/id/oban/siney/LlamaEngine.kt`. Selama belum diaktifkan,
aplikasi jujur bilang model sudah terdownload tapi mesin native belum
aktif; aplikasi tidak berpura-pura menjawab sebagai AI.

Untuk mengaktifkan:
1. `git submodule add https://github.com/ggml-org/llama.cpp app/src/main/cpp/llama.cpp`
2. Aktifkan blok `externalNativeBuild` di `app/build.gradle.kts`
   (sudah disiapkan, masih dikomentari) dan `abiFilters arm64-v8a`.
3. Lengkapi `app/src/main/cpp/llama_jni.cpp` memakai API llama.cpp
   (`llama_model_load_from_file`, `llama_init_from_model` dengan
   `n_ctx = 512`, sampler chain, decode token demi token), buat kelas
   `NativeLlama` yang memanggilnya, lalu pakai kelas itu menggantikan
   `StubLlamaEngine` di `MainActivity`. Antarmuka `LlamaEngine` tidak
   perlu berubah.
4. Build lewat GitHub Actions, install, dan tes di HP Papah: mulai dari
   fallback 1B dulu untuk memastikan JNI jalan, baru naik ke 4B Q2_K.

## Struktur

- `app/src/main/java/id/oban/siney/MainActivity.kt` — UI chat Siney
- `app/src/main/java/id/oban/siney/ModelConfig.kt` — model utama/fallback + system prompt
- `app/src/main/java/id/oban/siney/ModelManager.kt` — download GGUF dari Hugging Face
- `app/src/main/java/id/oban/siney/LlamaEngine.kt` — antarmuka inference + prompt builder
- `app/src/main/cpp/` — skeleton JNI llama.cpp (belum diaktifkan)
- `.github/workflows/build-apk.yml` — build debug APK di GitHub Actions
