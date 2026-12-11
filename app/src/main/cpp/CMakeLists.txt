cmake_minimum_required(VERSION 3.22.1)
project(siney)
# INTEGRATION POINT: butuh submodule llama.cpp di app/src/main/cpp/llama.cpp
#   git submodule add https://github.com/ggml-org/llama.cpp app/src/main/cpp/llama.cpp
add_subdirectory(llama.cpp)
add_library(siney_llama SHARED llama_jni.cpp)
target_link_libraries(siney_llama llama android log)
