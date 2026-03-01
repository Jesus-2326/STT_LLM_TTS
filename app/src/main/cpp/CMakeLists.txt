cmake_minimum_required(VERSION 3.22.1)
project(whisper_android)

# ──────────────────────────────────────────────────────────────────────────────
# Convenience path variables (relative to this file = app/src/main/cpp/)
# ──────────────────────────────────────────────────────────────────────────────
set(WHISPER_ROOT ${CMAKE_CURRENT_SOURCE_DIR})
set(GGML_ROOT    ${CMAKE_CURRENT_SOURCE_DIR}/ggml)

# ──────────────────────────────────────────────────────────────────────────────
# ARM-specific CPU optimizations (quantize_mat_q8_0_4x4, NEON kernels, etc.)
# Resolved at configure time so the linker sees the symbols repack.cpp needs.
# ──────────────────────────────────────────────────────────────────────────────
file(GLOB GGML_ARCH_ARM_SOURCES
    "ggml/src/ggml-cpu/arch/arm/*.c"
    "ggml/src/ggml-cpu/arch/arm/*.cpp"
)

# ──────────────────────────────────────────────────────────────────────────────
# Shared library loaded via System.loadLibrary("whisper-jni")
# ──────────────────────────────────────────────────────────────────────────────
add_library(
    whisper-jni
    SHARED

    # JNI bridge
    whisper-jni.cpp

    # whisper.cpp core
    whisper.cpp

    # ggml core
    ggml/src/ggml.c
    ggml/src/ggml-alloc.c
    ggml/src/ggml-backend.cpp
    ggml/src/ggml-backend-reg.cpp
    ggml/src/ggml-backend-dl.cpp
    ggml/src/ggml-quants.c
    ggml/src/ggml-threading.cpp
    ggml/src/gguf.cpp

    # ggml CPU backend (required for on-device inference)
    ggml/src/ggml-cpu/ggml-cpu.c
    ggml/src/ggml-cpu/ggml-cpu.cpp
    ggml/src/ggml-cpu/ops.cpp
    ggml/src/ggml-cpu/unary-ops.cpp
    ggml/src/ggml-cpu/binary-ops.cpp
    ggml/src/ggml-cpu/vec.cpp
    ggml/src/ggml-cpu/traits.cpp
    ggml/src/ggml-cpu/repack.cpp
    ggml/src/ggml-cpu/quants.c

    # ARM architecture-specific sources (NEON / quantization kernels)
    ${GGML_ARCH_ARM_SOURCES}
)

# ──────────────────────────────────────────────────────────────────────────────
# Include directories
#   WHISPER_ROOT         → whisper.h
#   GGML_ROOT/include    → public headers: ggml.h, ggml-alloc.h, ggml-backend.h,
#                          ggml-cpu.h, gguf.h, …
#   GGML_ROOT/src        → internal headers: ggml-impl.h, ggml-common.h,
#                          ggml-backend-impl.h, ggml-quants.h, …
#   GGML_ROOT/src/ggml-cpu → CPU-internal headers: ggml-cpu-impl.h, common.h, …
# ──────────────────────────────────────────────────────────────────────────────
target_include_directories(
    whisper-jni
    PRIVATE
    ${WHISPER_ROOT}
    ${GGML_ROOT}/include
    ${GGML_ROOT}/src
    ${GGML_ROOT}/src/ggml-cpu
)

# ──────────────────────────────────────────────────────────────────────────────
# Compile definitions
#   GGML_USE_CPU      → activates the CPU backend registration
#   _XOPEN_SOURCE=600 → unlocks POSIX APIs used inside ggml (e.g. pthread attrs)
# ──────────────────────────────────────────────────────────────────────────────
target_compile_definitions(
    whisper-jni
    PRIVATE
    GGML_USE_CPU
    _XOPEN_SOURCE=600
)

# ──────────────────────────────────────────────────────────────────────────────
# Language standards
# ──────────────────────────────────────────────────────────────────────────────
set_target_properties(whisper-jni PROPERTIES
    C_STANDARD            11
    CXX_STANDARD          17
    CXX_STANDARD_REQUIRED ON
)

# ──────────────────────────────────────────────────────────────────────────────
# Link Android's native logging library (used for __android_log_print)
# ──────────────────────────────────────────────────────────────────────────────
find_library(log-lib log)
target_link_libraries(whisper-jni ${log-lib} dl)
