# Alpha+ TUN engine JNI wrapper (optional; NOT built by CI — CI ships the
# tun2socks binary instead, which covers TUN mode together with the
# compatible proxy fallback).
#
# To build manually, clone https://github.com/heiher/hev-socks5-tunnel with
# submodules into app/src/main/jni/hev-socks5-tunnel and run this file with
# the Android NDK toolchain (ANDROID_ABI=arm64-v8a).
cmake_minimum_required(VERSION 3.22.1)
project(alphaplus_tun C)

set(HEV_DIR ${CMAKE_CURRENT_SOURCE_DIR}/hev-socks5-tunnel)

file(GLOB HEV_SRCS
    ${HEV_DIR}/src/*.c
    ${HEV_DIR}/src/core/*.c
    ${HEV_DIR}/third-part/hev-task-system/src/*.c
    ${HEV_DIR}/third-part/hev-task-system/src/kiss/*.c
    ${HEV_DIR}/third-part/hev-task-system/src/arch/*.c
    ${HEV_DIR}/third-part/hev-task-system/src/misc/*.c
)

add_library(alphaplus_tun SHARED
    ${CMAKE_CURRENT_SOURCE_DIR}/alphaplus_tun.c
    ${HEV_SRCS}
)

target_include_directories(alphaplus_tun PRIVATE
    ${HEV_DIR}/src
    ${HEV_DIR}/third-part/hev-task-system/include
)

find_library(log-lib log)
target_link_libraries(alphaplus_tun ${log-lib})
