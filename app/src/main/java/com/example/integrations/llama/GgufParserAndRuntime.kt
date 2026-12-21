package com.example.integrations.llama

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.example.core.domain.InferenceEvent
import com.example.core.domain.InferenceRequest
import com.example.core.domain.InferenceRuntime
import com.example.core.domain.RuntimeCapabilities
import com.example.core.domain.RuntimeKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class GgufMetadata(
    val isValidGguf: Boolean,
    val formatVersion: Int = 0,
    val tensorCount: Long = 0,
    val kvCount: Long = 0,
    val architecture: String = "unknown",
    val modelName: String = "",
    val contextLength: Int? = null,
    val fileSizeBytes: Long = 0L,
    val quantizationGuess: String = "unknown",
    val warnings: List<String> = emptyList(),
    val error: String? = null,
)

/**
 * Genuine binary GGUF header and KV metadata inspector (little-endian per GGML GGUF v2/v3 spec).
 */
object GgufInspector {
    private const val GGUF_MAGIC = 0x46554747 // "GGUF" in little-endian

    fun inspect(file: File, deviceAvailableRamMb: Long? = null): GgufMetadata {
        if (!file.exists() || !file.canRead()) {
            return GgufMetadata(isValidGguf = false, error = "File does not exist or cannot be read")
        }
        val sizeBytes = file.length()
        if (sizeBytes < 24) {
            return GgufMetadata(isValidGguf = false, fileSizeBytes = sizeBytes, error = "File too small to be a valid GGUF model")
        }
        val warnings = mutableListOf<String>()
        return try {
            FileInputStream(file).use { fis ->
                val dis = DataInputStream(fis)
                val magic = readIntLE(dis)
                if (magic != GGUF_MAGIC) {
                    return GgufMetadata(
                        isValidGguf = false,
                        fileSizeBytes = sizeBytes,
                        error = "Invalid GGUF magic header (expected GGUF).",
                    )
                }
                val version = readIntLE(dis)
                if (version !in 2..3) {
                    warnings.add("GGUF version $version may not match standard v2/v3 llama.cpp loaders.")
                }
                val tensorCount = readLongLE(dis)
                val kvCount = readLongLE(dis)
                var arch = "unknown"
                var name = file.nameWithoutExtension
                var ctxLen: Int? = null

                val maxKvToScan = kvCount.coerceAtMost(48).toInt()
                for (i in 0 until maxKvToScan) {
                    val key = runCatching { readGgufString(dis) }.getOrNull() ?: break
                    val valType = runCatching { readIntLE(dis) }.getOrNull() ?: break
                    when (valType) {
                        8 -> { // String
                            val s = runCatching { readGgufString(dis) }.getOrNull() ?: break
                            when (key) {
                                "general.architecture" -> arch = s
                                "general.name" -> name = s
                            }
                        }
                        4 -> { // uint32
                            val v = readIntLE(dis)
                            if (key.endsWith(".context_length")) ctxLen = v
                        }
                        5 -> { // int32
                            val v = readIntLE(dis)
                            if (key.endsWith(".context_length")) ctxLen = v
                        }
                        else -> break // Stop scanning safely on complex arrays to avoid over-read
                    }
                }

                val quantGuess = Regex("""(Q[2-8]_[A-Z0-9_]+|F16|F32|BF16|IQ[1-4]_[A-Z]+)""", RegexOption.IGNORE_CASE)
                    .find(file.name)?.value?.uppercase() ?: "unknown"

                val estimatedRamMb = (sizeBytes / (1024L * 1024L)) + 512L
                if (deviceAvailableRamMb != null && estimatedRamMb > deviceAvailableRamMb) {
                    warnings.add("Model + KV overhead (~${estimatedRamMb} MB) exceeds currently free RAM (~${deviceAvailableRamMb} MB).")
                }
                val abis = Build.SUPPORTED_ABIS ?: emptyArray()
                if (abis.isNotEmpty() && abis.none { it == "arm64-v8a" }) {
                    warnings.add("Device ABI lacks arm64-v8a; llama.cpp performance or support may be limited.")
                }
                if (arch == "unknown") {
                    warnings.add("Architecture tag not found in initial header scan; verify manually before loading.")
                }

                GgufMetadata(
                    isValidGguf = true,
                    formatVersion = version,
                    tensorCount = tensorCount,
                    kvCount = kvCount,
                    architecture = arch,
                    modelName = name,
                    contextLength = ctxLen,
                    fileSizeBytes = sizeBytes,
                    quantizationGuess = quantGuess,
                    warnings = warnings,
                )
            }
        } catch (e: Exception) {
            GgufMetadata(
                isValidGguf = false,
                fileSizeBytes = sizeBytes,
                error = "Failed reading GGUF header: ${e.message}",
            )
        }
    }

    private fun readIntLE(dis: DataInputStream): Int {
        val bytes = ByteArray(4)
        dis.readFully(bytes)
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int
    }

    private fun readLongLE(dis: DataInputStream): Long {
        val bytes = ByteArray(8)
        dis.readFully(bytes)
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).long
    }

    private fun readGgufString(dis: DataInputStream): String {
        val len = readLongLE(dis)
        if (len < 0 || len > 16_384) error("Unsupported string length: $len")
        val bytes = ByteArray(len.toInt())
        dis.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }
}

/**
 * JNI bridge targeting libneuron_llama.so compiled from app/src/main/cpp/neuron_llama_jni.cpp
 * against the official llama.cpp C++ library.
 * Reports availability honestly without simulating inference.
 */
object LlamaNativeBridge {
    val isNativeLibraryLoaded: Boolean = try {
        System.loadLibrary("neuron_llama")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    external fun nativeLoadModel(path: String, contextLength: Int, threads: Int): Long
    external fun nativeUnloadModel(handle: Long)
    external fun nativeCancel(handle: Long)
    external fun nativeGenerate(
        handle: Long,
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        onToken: (String) -> Unit,
    ): Int
    external fun nativeGetSystemInfo(): String
}

data class DeviceResourceSnapshot(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val freeStorageMb: Long,
    val supportedAbis: List<String>,
    val cpuCores: Int,
    val nativeBridgeAvailable: Boolean,
)

object DeviceResourceInspector {
    fun capture(context: Context): DeviceResourceSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return DeviceResourceSnapshot(
            totalRamMb = mi.totalMem / (1024L * 1024L),
            availableRamMb = mi.availMem / (1024L * 1024L),
            freeStorageMb = context.filesDir.usableSpace / (1024L * 1024L),
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            cpuCores = Runtime.getRuntime().availableProcessors(),
            nativeBridgeAvailable = LlamaNativeBridge.isNativeLibraryLoaded,
        )
    }
}

class LocalLlamaRuntime : InferenceRuntime {
    override val runtimeId: String = "llama_cpp_local"
    private var modelHandle: Long = 0L
    private var loadedModelPath: String? = null

    override suspend fun getCapabilities(): RuntimeCapabilities {
        val available = LlamaNativeBridge.isNativeLibraryLoaded
        return RuntimeCapabilities(
            runtimeId = runtimeId,
            runtimeKind = RuntimeKind.LOCAL_GGUF,
            available = available,
            supportsStreaming = available,
            supportsCancellation = available,
            supportsEmbeddings = false,
            unavailableReason = if (available) {
                null
            } else {
                "Native libneuron_llama.so is not bundled in this build. Compile with Android NDK + llama.cpp (see docs/LOCAL_AI.md). GGUF inspection and registration remain fully active."
            },
        )
    }

    suspend fun loadModel(path: String, contextLength: Int, threads: Int): Result<Unit> = withContext(Dispatchers.IO) {
        if (!LlamaNativeBridge.isNativeLibraryLoaded) {
            return@withContext Result.failure(
                IllegalStateException("Native llama.cpp library (libneuron_llama.so) is not compiled in this APK. No fallback to cloud will occur."),
            )
        }
        val file = File(path)
        if (!file.exists()) return@withContext Result.failure(IllegalArgumentException("Model file not found at $path"))
        if (modelHandle != 0L) LlamaNativeBridge.nativeUnloadModel(modelHandle)
        val handle = LlamaNativeBridge.nativeLoadModel(path, contextLength, threads)
        if (handle == 0L) {
            Result.failure(IllegalStateException("Native runtime failed to load GGUF model (check RAM/architecture compatibility)."))
        } else {
            modelHandle = handle
            loadedModelPath = path
            Result.success(Unit)
        }
    }

    override fun generate(request: InferenceRequest): Flow<InferenceEvent> = flow {
        if (!LlamaNativeBridge.isNativeLibraryLoaded) {
            emit(
                InferenceEvent.Failure(
                    message = "Native llama.cpp runtime is unavailable in this build. NEURON will NOT silently fall back to cloud inference.",
                    category = "NATIVE_UNAVAILABLE",
                ),
            )
            return@flow
        }
        if (modelHandle == 0L) {
            val loaded = loadModel(request.modelPathOrId, request.contextLength, threads = 4)
            if (loaded.isFailure) {
                emit(InferenceEvent.Failure(loaded.exceptionOrNull()?.message ?: "Model load failed", "MODEL_LOAD_ERROR"))
                return@flow
            }
        }
        val start = System.currentTimeMillis()
        val emitted = mutableListOf<String>()
        try {
            val count = LlamaNativeBridge.nativeGenerate(
                handle = modelHandle,
                prompt = if (request.systemPrompt.isNullOrBlank()) request.prompt else "${request.systemPrompt}\n\n${request.prompt}",
                maxTokens = request.maxTokens,
                temperature = request.temperature,
            ) { tok -> emitted.add(tok) }
            emitted.forEach { emit(InferenceEvent.TokenDelta(it)) }
            emit(InferenceEvent.Completed(generatedTokens = count, elapsedMs = System.currentTimeMillis() - start))
        } catch (e: Exception) {
            emit(InferenceEvent.Failure(e.message ?: "Local generation error", "NATIVE_ERROR"))
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun cancel(requestId: String) {
        if (LlamaNativeBridge.isNativeLibraryLoaded && modelHandle != 0L) {
            LlamaNativeBridge.nativeCancel(modelHandle)
        }
    }

    override suspend fun release() {
        if (LlamaNativeBridge.isNativeLibraryLoaded && modelHandle != 0L) {
            LlamaNativeBridge.nativeUnloadModel(modelHandle)
            modelHandle = 0L
            loadedModelPath = null
        }
    }

    fun currentLoadedPath(): String? = loadedModelPath
}
