cmake_minimum_required(VERSION 3.16)
project(parakeet_jni LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(NOT DEFINED TRANSCRIBE_SRC_DIR)
  message(FATAL_ERROR "Pass -DTRANSCRIBE_SRC_DIR=/path/to/transcribe.cpp")
endif()
if(NOT DEFINED TRANSCRIBE_BUILD_DIR)
  message(FATAL_ERROR "Pass -DTRANSCRIBE_BUILD_DIR=/path/to/transcribe-build")
endif()

add_library(parakeet_jni SHARED parakeet_jni.cpp)
target_include_directories(parakeet_jni PRIVATE "${TRANSCRIBE_SRC_DIR}/include")
target_link_libraries(parakeet_jni PRIVATE
  -Wl,--start-group
  "${TRANSCRIBE_BUILD_DIR}/src/libtranscribe.a"
  "${TRANSCRIBE_BUILD_DIR}/ggml/src/libggml.a"
  "${TRANSCRIBE_BUILD_DIR}/ggml/src/libggml-cpu.a"
  "${TRANSCRIBE_BUILD_DIR}/ggml/src/libggml-base.a"
  -Wl,--end-group
  log dl m
)
target_link_options(parakeet_jni PRIVATE "-Wl,-z,max-page-size=16384")
