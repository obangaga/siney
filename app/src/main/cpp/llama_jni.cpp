// INTEGRATION POINT — JNI bridge llama.cpp (belum diaktifkan, lihat README).
// Isi dengan API llama.cpp: llama_backend_init, llama_model_load_from_file,
// llama_init_from_model (n_ctx = 512, text-only, tanpa mmproj),
// tokenisasi prompt PromptBuilder, sampler chain, decode & kembalikan token.
// Fungsi di bawah sengaja mengembalikan nullptr sampai implementasi itu ditulis
// dan diverifikasi di perangkat asli, supaya tidak ada klaim palsu.
#include <jni.h>
extern "C" {
JNIEXPORT jlong JNICALL
Java_id_oban_siney_NativeLlama_nativeLoad(JNIEnv*, jobject, jstring, jint) { return 0; }
JNIEXPORT jstring JNICALL
Java_id_oban_siney_NativeLlama_nativeGenerate(JNIEnv* env, jobject, jlong, jstring) {
    return env->NewStringUTF("");
}
JNIEXPORT void JNICALL
Java_id_oban_siney_NativeLlama_nativeClose(JNIEnv*, jobject, jlong) {}
}
