package com.hytrans.app

/**
 * PP-OCRv6 small（RapidOCRLite 纯 C++ 引擎）封装。
 * 输入为 RGB 紧凑字节数组；返回 JSON 字符串 {ok, error, lines:[{text, confidence, x, y, w, h}]}。
 */
object OcrEngine {
    init {
        System.loadLibrary("ppocr_jni")
    }

    @Volatile
    private var ready = false

    @Volatile
    var lastError: String = ""
        private set

    @Synchronized
    fun init(detPath: String, recPath: String, dictPath: String, clsPath: String, threads: Int = 4): String {
        if (ready) return ""
        val err = try {
            nativeInit(detPath, recPath, dictPath, clsPath, threads.coerceIn(1, 8))
        } catch (t: Throwable) {
            t.message ?: t.toString()
        }
        if (err.isEmpty()) {
            ready = true
            lastError = ""
        } else {
            lastError = err
        }
        return err
    }

    @Synchronized
    fun recognize(rgb: ByteArray, width: Int, height: Int): String {
        if (!ready) {
            return "{\"ok\":false,\"lines\":[],\"error\":\"OCR 模型尚未加载\"}"
        }
        return nativeRecognize(rgb, width, height)
    }

    @Synchronized
    fun reset() {
        try {
            nativeRelease()
        } catch (_: Throwable) {
        }
        ready = false
        lastError = ""
    }

    val isReady: Boolean
        get() = ready

    private external fun nativeInit(detPath: String, recPath: String, dictPath: String, clsPath: String, threads: Int): String
    private external fun nativeRecognize(rgb: ByteArray, width: Int, height: Int): String
    private external fun nativeRelease()
}
