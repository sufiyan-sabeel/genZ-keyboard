# Собирает whisper.cpp ровно так же, как это делает Android-сборка: не как самостоятельный
# проект, а как подкаталог. Поэтому не нужны файлы bindings/javascript, которых в vendored
# дереве нет, и настройки совпадают с app/src/main/cpp/CMakeLists.txt.
cmake_minimum_required(VERSION 3.18)
project(hostwhisper LANGUAGES C CXX)

set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP            OFF CACHE BOOL "" FORCE)
set(GGML_CCACHE            OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS      OFF CACHE BOOL "" FORCE)
# архивы линкуются в .so JNI, поэтому нужен PIC
set(CMAKE_POSITION_INDEPENDENT_CODE ON CACHE BOOL "" FORCE)

add_subdirectory(../../app/src/main/cpp/whisper.cpp whisper.cpp)
