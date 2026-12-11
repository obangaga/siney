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

Build pertama di Actions akan lama (clone + compile llama.cpp native
arm64, bisa belasan menit). Workflow menginstall NDK 27.0.12077973 dan
CMake 3.22.1 lewat sdkmanager.

### Build lokal (butuh PC)
Butuh JDK 17, Android SDK (platform 35, build-tools 35.0.0),
NDK 27.0.12077973, CMake 3.22.1, dan internet untuk FetchContent
mengambil llama.cpp:

```bash
gradle assembleDebug
# hasil: app/build/outputs/apk/debug/app-debug.apk
```

## Inference (sudah diaktifkan)

Mesin inference native llama.cpp sudah terhubung sungguhan, bukan stub:

- `app/src/main/cpp/CMakeLists.txt` mengambil llama.cpp **tag v1.0.0**
  saat build lewat CMake FetchContent (tanpa submodule/binary di repo),
  build static, CPU saja, arm64-v8a saja.
- `app/src/main/cpp/llama_jni.cpp` me-load GGUF
  (`llama_model_load_from_file`, mmap, tanpa mlock), membuat context
  512 (`llama_init_from_model`), sampler top-k 40 / top-p 0,95 /
  temperature 0,7, tokenisasi prompt dengan token khusus dikenali,
  decode token demi token, streaming ke UI, dan bisa dibatalkan
  (tap tombol kirim saat Siney menjawab).
- `NativeLlamaEngine` di `LlamaEngine.kt` memanggil JNI itu; prompt
  ChatML (Qwen, thinking dimatikan) / format Gemma (fallback) dan
  system prompt uncensored tetap dari `ModelConfig`/`PromptBuilder`.
- Error load/generate (termasuk RAM tidak cukup) ditampilkan sebagai
  pesan di chat, bukan crash diam-diam — kecuali Android membunuh
  proses karena OOM, yang memang tidak bisa ditangkap aplikasi.

Jadi Siney uncensored karena dua hal: modelnya sendiri versi
heresy/abliterated yang penolakannya sudah dihapus, dan system
prompt-nya menyuruh jawab langsung tanpa ceramah/disclaimer.

## Status verifikasi

Project ini dibuat di VM yang **tidak punya Java, Gradle, Android SDK,
maupun NDK**, jadi build APK dan inference native di HP **belum
terverifikasi** di sini. Yang sudah dicek: JNI C++ lolos syntax-check
dengan stub header llama.h/jni.h, semua XML valid, semua file UTF-8,
dan API yang dipakai adalah API publik stabil llama.h v1.0.0.
Build native pertama di GitHub Actions tetap bisa gagal (misalnya
perbedaan opsi CMake llama.cpp/NDK) dan perlu dibaca log-nya.

Tes yang disarankan setelah APK jadi: install, tekan lama header,
pilih **fallback Gemma 1B dulu**, download, chat pendek untuk
memastikan JNI jalan; baru ganti ke **Qwen 4B Q2_K** dan tes lagi.
Kalau 4B keluar sendiri saat loading/generate, itu OOM RAM HP —
pakai fallback 1B.

## Struktur

- `app/src/main/java/id/oban/siney/MainActivity.kt` — UI chat Siney
- `app/src/main/java/id/oban/siney/ModelConfig.kt` — model utama/fallback + system prompt
- `app/src/main/java/id/oban/siney/ModelManager.kt` — download GGUF dari Hugging Face
- `app/src/main/java/id/oban/siney/LlamaEngine.kt` — antarmuka inference + prompt builder
- `app/src/main/cpp/` — JNI llama.cpp asli (FetchContent tag v1.0.0)
- `.github/workflows/build-apk.yml` — build debug APK di GitHub Actions
