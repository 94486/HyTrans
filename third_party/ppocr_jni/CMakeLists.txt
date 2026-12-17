cmake_minimum_required(VERSION 3.20)
project(ppocr_jni LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT DEFINED RAPIDOCRLITE_SRC_DIR)
  message(FATAL_ERROR "Pass -DRAPIDOCRLITE_SRC_DIR=/path/to/RapidOCRLite")
endif()
if(NOT DEFINED RAPIDOCRLITE_BUILD_DIR)
  message(FATAL_ERROR "Pass -DRAPIDOCRLITE_BUILD_DIR=/path/to/rapidocrlite-build")
endif()

add_library(ppocr_jni SHARED ppocr_jni.cpp)
target_include_directories(ppocr_jni PRIVATE "${RAPIDOCRLITE_SRC_DIR}/include")
target_link_libraries(ppocr_jni PRIVATE
  "${RAPIDOCRLITE_BUILD_DIR}/librapidocrlite.a"
  dl m
)
target_link_options(ppocr_jni PRIVATE "-Wl,-z,max-page-size=16384")
