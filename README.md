# Siney

Asisten pribadi Papah. Sejak versi **0.3.0** Siney berjalan **online**: otaknya di
server provider (default DeepSeek V4.1 Flash Uncensored lewat One AI API Key),
jadi tidak ada lagi download model GGUF dan HP tidak berat. Butuh internet.

Versi lama (0.2.0) menjalankan model lokal llama.cpp di HP; Papah menghapusnya
karena berat dan model kecilnya menjawab jinak.

## Cara pakai

1. Install APK dari GitHub Actions: tab **Actions** -> run terbaru yang hijau ->
   artifact **siney-debug-apk** -> unzip -> install `app-debug.apk`
   (izinkan install dari sumber tidak dikenal bila diminta).
2. Ambil API key gratis di **oneaiapikey.com**: login Google, buat key di console.
   Catatan: akses API mungkin butuh verifikasi akun ("Verified Go") dulu.
3. Di aplikasi Siney, **tekan lama header** di atas, tempel API key Papah, simpan.
   Key tersimpan hanya di HP (SharedPreferences), tidak ada di kode/repo ini.
4. Chat seperti biasa. Jawaban tampil streaming, riwayat 20 pesan terakhir
   ikut dikirim supaya percakapan nyambung.
5. Buat gambar: ketik `/gambar <deskripsi>`, contoh
   `/gambar kucing pakai jas berdiri di bulan`.

## Pengaturan (tekan lama header)

- **API key** - key Papah sendiri.
- **Base URL** - default `https://api.oneaiapikey.com/v1` (OpenAI-compatible).
- **Model chat** - default `dealignai-deepseek-v4.1-flash-uncensored-fp8:free`.
- **Model gambar** - default `gpt-image-1` (placeholder; ganti sesuai model
  gambar yang tersedia di provider Papah, kalau tidak perintah `/gambar`
  akan menampilkan error dari provider).

## Catatan jujur

- Jalur gratis provider ada batasnya (mis. 100 request/hari, dibagi jalur
  gratis) dan bisa berubah atau hilang kapan saja. Kalau muncul error 429,
  batas gratis sedang habis.
- Chat lewat server provider, **bukan** offline dan tidak seprivat model lokal.
  Jangan kirim private key, seed phrase, token bot, atau rahasia lain ke Siney.
- Siney menjawab Bahasa Indonesia secara default, langsung dan lengkap,
  tanpa ceramah/disclaimer/penolakan moral.

## Build

GitHub Actions (`.github/workflows/build-apk.yml`) build APK debug tiap push
ke `main`. Tidak ada lagi native code/NDK yang dipakai aplikasi, jadi APK
kecil dan build cepat.
