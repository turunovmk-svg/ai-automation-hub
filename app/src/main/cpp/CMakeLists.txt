cmake_minimum_required(VERSION 3.31.6)

project("llama-diagnostic" VERSION 1.0.0 LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED true)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED true)

# --------------------------------------------------------------------------
# llama.cpp source directory
# Override with -DLLAMA_CPP_DIR=/path/to/llama.cpp
# --------------------------------------------------------------------------
# Resolution order:
#   1. local.cmake next to this file (written by build.gradle.kts when
#      -Pllama.cpp.dir=... is passed to Gradle)
#   2. -DLLAMA_CPP_DIR=... on the cmake command line
#   3. $ENV{LLAMA_CPP_DIR} (set by GitHub Actions)
if(EXISTS ${CMAKE_CURRENT_LIST_DIR}/local.cmake)
    include(${CMAKE_CURRENT_LIST_DIR}/local.cmake)
endif()

if(DEFINED LLAMA_CPP_DIR AND NOT LLAMA_CPP_DIR STREQUAL "")
    set(LLAMA_SRC ${LLAMA_CPP_DIR})
elseif(DEFINED ENV{LLAMA_CPP_DIR})
    set(LLAMA_SRC $ENV{LLAMA_CPP_DIR})
else()
    message(FATAL_ERROR
        "LLAMA_CPP_DIR is not set. Pass -Pllama.cpp.dir=/path/to/llama.cpp "
        "to Gradle or set the LLAMA_CPP_DIR environment variable.")
endif()

message(STATUS "Using llama.cpp source: ${LLAMA_SRC}")

# --------------------------------------------------------------------------
# Android ABI configuration — only arm64-v8a is supported by this prototype.
# --------------------------------------------------------------------------
if(DEFINED ANDROID_ABI)
    message(STATUS "Detected Android ABI: ${ANDROID_ABI}")
    if(NOT (ANDROID_ABI STREQUAL "arm64-v8a"))
        message(FATAL_ERROR "Unsupported ABI: ${ANDROID_ABI} (only arm64-v8a is supported)")
    endif()
endif()

# --------------------------------------------------------------------------
# Build llama.cpp as a subdirectory
# --------------------------------------------------------------------------
# --------------------------------------------------------------------------
# llama.cpp build options pinned for this diagnostic module.
# llama.cpp is included via add_subdirectory(), so its option() defaults are
# those of a subproject, not a standalone CLI build. They are pinned here
# BEFORE add_subdirectory() so they take effect (CMP0077: existing normal
# variables win over option() defaults):
#
#   LLAMA_BUILD_COMMON   ON   we link the llama-common target (default OFF
#                              when built as a subproject — CI breaker #1)
#   LLAMA_OPENSSL        OFF   cpp-httplib would require system OpenSSL on
#                               the NDK (missing) — CI breaker #2
#   GGML_NATIVE          OFF   cross-compiling from x86_64 host — no
#                               -march=native for the host arch
#   GGML_OPENMP          OFF   NDK sysroot has no OpenMP runtime
#   GGML_CPU_KLEIDIAI    OFF   avoid network FetchContent at configure time
#   GGML_CPU_ARM_ARCH    armv8.2-a — Poco M5 (Cortex-A76/A55): dotprod+i8mm+fp16
set(LLAMA_BUILD_COMMON ON)
set(LLAMA_BUILD_APP OFF)
set(LLAMA_BUILD_TESTS OFF)
set(LLAMA_BUILD_TOOLS OFF)
set(LLAMA_BUILD_EXAMPLES OFF)
set(LLAMA_OPENSSL OFF)
set(GGML_NATIVE OFF)
set(GGML_OPENMP OFF)
set(GGML_CPU_KLEIDIAI OFF)
set(GGML_CPU_ARM_ARCH armv8.2-a)

# --------------------------------------------------------------------------
# Build llama.cpp as a subdirectory
# --------------------------------------------------------------------------
add_subdirectory(${LLAMA_SRC} build-llama)

# --------------------------------------------------------------------------
# Diagnostic native library with JNI bindings
# --------------------------------------------------------------------------
add_library(llama-diagnostic SHARED
        ai_chat.cpp
        logging.h)

target_include_directories(llama-diagnostic PRIVATE
        ${LLAMA_SRC}
        ${LLAMA_SRC}/common
        ${LLAMA_SRC}/include
        ${LLAMA_SRC}/ggml/include
        ${LLAMA_SRC}/ggml/src)

target_link_libraries(llama-diagnostic
        llama
        llama-common
        android
        log)
