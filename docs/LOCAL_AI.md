# NEURON — Local AI (`llama.cpp` / GGUF) Guide

## What Is Built & Working Today
- Genuine binary **GGUF v2/v3 header & KV metadata parser** (`GgufInspector`): verifies `"GGUF"` magic bytes, format version, tensor count, KV count, `general.architecture`, `general.name`, context length, and filename quantization tag.
- **Device Resource Inspector** (`DeviceResourceInspector`): captures total/free RAM, free internal storage, CPU cores, and `Build.SUPPORTED_ABIS`.
- **Safe SAF Import**: copies selected `.gguf` files into app-private `filesDir/local_models/` with memory warnings.
- **JNI Bridge & CMake Source**: `app/src/main/cpp/CMakeLists.txt` and `app/src/main/cpp/neuron_llama_jni.cpp`.
- **Honest Runtime Status**: When `libneuron_llama.so` is not bundled in the APK, `LocalLlamaRuntime` reports `available = false` and **refuses to fake inference or silently fall back to cloud providers**.

## Compiling `libneuron_llama.so` with Android NDK
1. Clone upstream `llama.cpp` into `app/src/main/cpp/llama.cpp`.
2. Add `externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }` and `ndk { abiFilters += listOf("arm64-v8a") }` to `app/build.gradle.kts`.
3. Rebuild with Android NDK 26+ and CMake 3.22.1+.
4. Test on a physical `arm64-v8a` device (4GB+ free RAM recommended for 3B–4B Q4_K_M models).
