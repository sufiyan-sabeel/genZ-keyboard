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

# --- TinyASR (Rust, C API) -------------------------------------------------
# Статическую библиотеку собирает CI: .github/workflows/tinyasr-native.yml кладёт
# libtinyasr.a и заголовки в tinyasr/<abi>/. Локальная сборка без Rust просто не
# собирает этот мост — остальные движки работают как раньше.
set(TINYASR_DIR "${CMAKE_CURRENT_SOURCE_DIR}/tinyasr/${ANDROID_ABI}")
if(EXISTS "${TINYASR_DIR}/libtinyasr.a")
    add_library(genztinyasr SHARED tinyasr_jni.cpp)
    target_include_directories(genztinyasr PRIVATE "${TINYASR_DIR}")
    target_link_libraries(genztinyasr PRIVATE "${TINYASR_DIR}/libtinyasr.a" log dl m)
    target_compile_features(genztinyasr PRIVATE cxx_std_17)
    target_compile_options(genztinyasr PRIVATE -O3 -fvisibility=hidden)
    message(STATUS "TinyASR: linking ${TINYASR_DIR}/libtinyasr.a")
else()
    message(STATUS "TinyASR: ${TINYASR_DIR}/libtinyasr.a not found — engine will report unavailable")
endif()
