#include <jni.h>

#include <cstdio>
#include <mutex>
#include <string>

extern "C" {
#include "rapidocrlite/rapidocrlite.h"
}

namespace {

std::mutex g_mutex;
rpocr_ocr * g_ocr = nullptr;

std::string jstr(JNIEnv * env, jstring value) {
    if (value == nullptr) return std::string();
    const char * chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return std::string();
    std::string out(chars);
    env->ReleaseStringUTFChars(value, chars);
    return out;
}

std::string json_escape(const char * text) {
    std::string out;
    if (text == nullptr) return out;
    for (const unsigned char * p = reinterpret_cast<const unsigned char *>(text); *p; ++p) {
        unsigned char c = *p;
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out += static_cast<char>(c);
                }
        }
    }
    return out;
}

std::string error_json(const std::string & message) {
    return std::string("{\"ok\":false,\"lines\":[],\"error\":\"") + json_escape(message.c_str()) + "\"}";
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_hytrans_app_OcrEngine_nativeInit(JNIEnv * env, jobject /*thiz*/,
        jstring jdet, jstring jrec, jstring jdict, jstring jcls, jint threads) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_ocr != nullptr) {
        rpocr_destroy(g_ocr);
        g_ocr = nullptr;
    }
    std::string det = jstr(env, jdet);
    std::string rec = jstr(env, jrec);
    std::string dict = jstr(env, jdict);
    std::string cls = jstr(env, jcls);
    if (det.empty() || rec.empty() || dict.empty()) {
        return env->NewStringUTF("OCR 模型路径为空");
    }
    rpocr_options opt;
    rpocr_options_init(&opt);
    opt.backend = RPOCR_BACKEND_CPU;
    opt.model_type = RPOCR_MODEL_PPOCR;
    opt.rec_parallelism = threads > 0 ? static_cast<int>(threads) : 4;
    opt.use_cls = cls.empty() ? 0 : 1;
    opt.cls_model = cls.empty() ? nullptr : cls.c_str();
    g_ocr = rpocr_create(det.c_str(), rec.c_str(), dict.c_str(), &opt);
    if (g_ocr == nullptr) {
        const char * err = rpocr_last_error();
        return env->NewStringUTF(err == nullptr ? "OCR 引擎初始化失败" : err);
    }
    return env->NewStringUTF("");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hytrans_app_OcrEngine_nativeRecognize(JNIEnv * env, jobject /*thiz*/,
        jbyteArray jrgb, jint width, jint height) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_ocr == nullptr) return env->NewStringUTF(error_json("OCR 引擎尚未加载").c_str());
    if (jrgb == nullptr || width <= 0 || height <= 0) return env->NewStringUTF(error_json("图片数据无效").c_str());
    jbyte * rgb = env->GetByteArrayElements(jrgb, nullptr);
    if (rgb == nullptr) return env->NewStringUTF(error_json("读取图片数据失败").c_str());
    rpocr_image image;
    image.width = width;
    image.height = height;
    image.rgb = reinterpret_cast<const uint8_t *>(rgb);
    rpocr_result result{};
    int status = rpocr_recognize(g_ocr, &image, &result);
    if (status != RPOCR_OK) {
        std::string err = rpocr_last_error();
        env->ReleaseByteArrayElements(jrgb, rgb, JNI_ABORT);
        return env->NewStringUTF(error_json(err.empty() ? "OCR 识别失败" : err).c_str());
    }
    std::string out = "{\"ok\":true,\"error\":\"\",\"lines\":[";
    for (size_t i = 0; i < result.count; ++i) {
        const rpocr_text_box & box = result.items[i];
        if (i > 0) out += ",";
        out += "{\"text\":\"";
        out += json_escape(box.text);
        out += "\",\"confidence\":";
        out += std::to_string(box.confidence);
        out += ",\"x\":" + std::to_string(box.bbox_x);
        out += ",\"y\":" + std::to_string(box.bbox_y);
        out += ",\"w\":" + std::to_string(box.bbox_w);
        out += ",\"h\":" + std::to_string(box.bbox_h);
        out += "}";
    }
    out += "]}";
    rpocr_result_free(&result);
    env->ReleaseByteArrayElements(jrgb, rgb, JNI_ABORT);
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_hytrans_app_OcrEngine_nativeRelease(JNIEnv * /*env*/, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_ocr != nullptr) {
        rpocr_destroy(g_ocr);
        g_ocr = nullptr;
    }
}
