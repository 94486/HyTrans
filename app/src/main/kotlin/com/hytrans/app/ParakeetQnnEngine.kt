package com.hytrans.app

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.QnnConfig

/**
 * 骁龙 Hexagon NPU 版 Parakeet TDT 0.6B v3（sherpa-onnx provider=qnn, model_type=nemo_transducer）。
 * 仅 VoxTrans（voxnexus flavor）在支持的骁龙平台且模型文件就绪时启用；
 * 首次加载会在应用内部存储生成 QNN context 缓存（约 30 秒），之后加载约 2 秒。
 */
object ParakeetQnnEngine {
    private const val MAX_WINDOW_SAMPLES = 10 * 16000

    @Volatile
    private var recognizer: OfflineRecognizer? = null

    @Volatile
    var lastError: String = ""
        private set

    val isReady: Boolean
        get() = recognizer != null

    @Synchronized
    fun init(modelDir: String, nativeLibDir: String, debug: Boolean = false): String {
        if (recognizer != null) return ""
        val dir = modelDir.trimEnd('/')
        val libDir = nativeLibDir.trimEnd('/')
        return try {
            OfflineRecognizer.prependAdspLibraryPath(libDir)
            val config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                modelConfig = OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(
                        encoder = "$dir/libencoder.so",
                        decoder = "$dir/libdecoder.so",
                        joiner = "$dir/libjoiner.so",
                        qnnConfig = QnnConfig(
                            backendLib = "$libDir/libQnnHtp.so",
                            systemLib = "$libDir/libQnnSystem.so",
                            contextBinary = "$dir/encoder.bin,$dir/decoder.bin,$dir/joiner.bin",
                            htpPerfMode = true,
                        ),
                    ),
                    tokens = "$dir/tokens.txt",
                    numThreads = 2,
                    provider = "qnn",
                    modelType = "nemo_transducer",
                    debug = debug,
                ),
                decodingMethod = "greedy_search",
            )
            recognizer = OfflineRecognizer(config = config)
            lastError = ""
            ""
        } catch (t: Throwable) {
            try {
                recognizer?.release()
            } catch (_: Throwable) {
            }
            recognizer = null
            val msg = t.message ?: t.toString()
            lastError = msg
            msg
        }
    }

    @Synchronized
    fun recognize(samples: FloatArray, sampleRate: Int = 16000): String {
        val r = recognizer ?: throw IllegalStateException(lastError.ifEmpty { "Parakeet QNN 模型尚未加载" })
        if (samples.size <= MAX_WINDOW_SAMPLES) {
            return decode(r, samples, sampleRate)
        }
        val parts = ArrayList<String>()
        var offset = 0
        while (offset < samples.size) {
            val end = minOf(offset + MAX_WINDOW_SAMPLES, samples.size)
            val chunk = samples.copyOfRange(offset, end)
            val text = decode(r, chunk, sampleRate).trim()
            if (text.isNotEmpty()) parts.add(text)
            offset = end
        }
        return parts.joinToString(" ").trim()
    }

    private fun decode(r: OfflineRecognizer, samples: FloatArray, sampleRate: Int): String {
        val stream = r.createStream()
        return try {
            stream.acceptWaveform(samples, sampleRate)
            r.decode(stream)
            r.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    @Synchronized
    fun reset() {
        try {
            recognizer?.release()
        } catch (_: Throwable) {
        }
        recognizer = null
        lastError = ""
    }
}
