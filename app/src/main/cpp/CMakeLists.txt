cmake_minimum_required(VERSION 3.22.1)
project(aura_native LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Enforce 16 KB page alignment required for modern Android arm64-v8a devices
set(AURA_PAGE_ALIGN_FLAGS "-Wl,-z,max-page-size=16384")

# ---------------------------------------------------------------------------
# 1. Needle 3 + Whistle Static Engine Wrapper -> libaura_needle.so
# ---------------------------------------------------------------------------
add_library(needle_static STATIC IMPORTED)
set_target_properties(needle_static PROPERTIES
    IMPORTED_LOCATION "${CMAKE_CURRENT_SOURCE_DIR}/lib/${ANDROID_ABI}/libneedle.a"
)

add_library(aura_needle SHARED
    needle_jni.cpp
)

target_include_directories(aura_needle PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/include"
)

target_link_options(aura_needle PRIVATE ${AURA_PAGE_ALIGN_FLAGS})

target_link_libraries(aura_needle
    needle_static
    android
    log
    m
)

# ---------------------------------------------------------------------------
# 2. GGUF / llama.cpp Chat Engine -> libaura_llama.so (Separate .so to avoid symbol clashes)
# ---------------------------------------------------------------------------
add_library(aura_llama SHARED
    llama_jni.cpp
)

target_compile_options(aura_llama PRIVATE -O3 -ffast-math)
target_link_options(aura_llama PRIVATE ${AURA_PAGE_ALIGN_FLAGS})

target_link_libraries(aura_llama
    android
    log
    m
)
