# Собирает whisper.cpp и JNI-мост в libgenzwhisper.so.
# Модели в APK не входят: они скачиваются в настройках (см. WhisperModelManager).
cmake_minimum_required(VERSION 3.18)
project(genzwhisper LANGUAGES C CXX)

set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP            OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS      OFF CACHE BOOL "" FORCE)

add_subdirectory(whisper.cpp)

add_library(genzwhisper SHARED whisper_jni.cpp)
target_include_directories(genzwhisper PRIVATE whisper.cpp/include whisper.cpp/ggml/include)
target_link_libraries(genzwhisper PRIVATE whisper log)
target_compile_features(genzwhisper PRIVATE cxx_std_17)
target_compile_options(genzwhisper PRIVATE -O3 -fvisibility=hidden)
