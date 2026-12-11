cmake_minimum_required(VERSION 3.22.1)
project(siney_llama CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# llama.cpp diambil saat build (GitHub Actions), bukan submodule/binary di repo,
# supaya semua file project tetap teks dan bisa di-push lewat snapshot push.
# Dipin ke tag stabil v1.0.0: API publik llama.h di tag ini yang dipakai
# llama_jni.cpp (llama_model_load_from_file, llama_init_from_model,
# llama_sampler_chain_*, llama_tokenize, llama_token_to_piece, dst).
include(FetchContent)

set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
# Cross-compile Android: jangan pakai -march=native host, jangan OpenMP
# (linking OpenMP di NDK sering bermasalah; llama.cpp tetap multithread
# lewat threadpool ggml sendiri).
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG v1.0.0
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(llama_cpp)

add_library(siney_llama SHARED llama_jni.cpp)
target_compile_options(siney_llama PRIVATE -O3 -Wall -Wextra)
target_link_libraries(siney_llama PRIVATE llama android log)
