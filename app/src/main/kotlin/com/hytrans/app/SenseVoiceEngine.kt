package com.hytrans.app

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig

/**
 * 轻量封装 sherpa-onnx 的 SenseVoice-Small 离线识别。
 * 单实例、非流式：一次录音（16kHz 单声道 PCM）识别成文本。
 */
object SenseVoiceEngine {
    @Volatile
    private var recognizer: OfflineRecognizer? = null

    @Synchronized
    fun init(modelPath: String, tokensPath: String, threads: Int = 4) {
        if (recognizer != null) return
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = OfflineModelConfig(
                senseVoice = OfflineSenseVoiceModelConfig(
                    model = modelPath,
                    language = "auto",
                    useInverseTextNormalization = true,
                ),
                tokens = tokensPath,
                numThreads = threads.coerceIn(1, 8),
                provider = "cpu",
                debug = false,
            ),
            decodingMethod = "greedy_search",
        )
        recognizer = OfflineRecognizer(config = config)
    }

    @Synchronized
    fun reset() {
        try {
            recognizer?.release()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    @Synchronized
    fun recognize(samples: FloatArray, sampleRate: Int = 16000): String {
        val r = recognizer ?: throw IllegalStateException("语音模型尚未加载")
        val stream = r.createStream()
        return try {
            stream.acceptWaveform(samples, sampleRate)
            r.decode(stream)
            r.getResult(stream).text
        } finally {
            stream.release()
        }
    }
}
