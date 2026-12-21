# Third-Party Notices

HyTrans / VoxTrans 原创代码采用 **MITNC-1.0（MIT + NO CLAUDE License，SPDX：`LicenseRef-MITNC-1.0`）**，见根目录 `LICENSE`。

HyTrans / VoxTrans 包含或依赖以下第三方组件。分发本应用或其二进制时请保留本说明，并遵守对应许可证原文。

## Native libraries
- **HyTrans（hymt flavor）**：`app/src/hymt/jniLibs/arm64-v8a/`
- **VoxTrans（voxnexus flavor）**：`app/src/voxnexus/jniLibs/arm64-v8a/`

| 组件 | 版本/来源 | 许可证 |
|---|---|---|
| llama.cpp / ggml（llama-server、CPU / Hexagon / RPC 后端、mtmd） | b13368；llama.cpp 官方 `llama-b13368-bin-android-arm64-snapdragon.tar.gz` 构建（去除调试段与 OpenCL 链接） | MIT License |
| llama.cpp / ggml（CPU 变体 armv8.0/8.2/8.6/9.0/9.2，KleidiAI） | b13368 源码 + Android NDK r29 + ARM KleidiAI v1.32.0（Apache-2.0）编译，去调试段 | MIT License |
| OpenSSL (libssl.so, libcrypto.so) | 3.6.5；Termux `openssl3` aarch64 | Apache License 2.0 |
| LLVM libc++ (libc++_shared.so) | Termux `libc++ 30` aarch64 | Apache License 2.0 with LLVM Exceptions |
| sherpa-onnx (libsherpa-onnx-jni.so + Kotlin API under `com.k2fsa.sherpa.onnx`) | 2.0.2；hymt 使用 npm `@siteed/sherpa-onnx.rn@2.0.2` CPU 构建；voxnexus 使用官方 sherpa-onnx 2.0.2 QNN 预编译构建（`provider=qnn`） | Apache License 2.0 |
| ONNX Runtime (libonnxruntime.so) | bundled by sherpa-onnx 2.0.2（两 flavor 相同） | MIT License |
| Qualcomm QNN 运行库（voxnexus only：libQnnHtp.so、libQnnHtpPrepare.so、libQnnSystem.so、libQnnHtpV75Stub.so、libQnnHtpV75Skel.so） | Qualcomm AI Runtime / QNN 2.51.0；取自官方 sherpa-onnx 2.0.2 QNN 预编译 APK | Qualcomm Technologies 专有许可（NOTICE 与 LICENSE 见 `resources/licenses/qnn/NOTICE.txt`、`LICENSE.pdf`，来源 `com.qualcomm.qti:qnn-runtime:2.51.0` AAR）；再分发须遵守 Qualcomm 条款 |
| VoxNexus-MT engine (voxnexus flavor only: libvoxnexus_cli.so, libvoxnexus-mt.so, libllama.so, libggml*.so, 7 个 libggml-cpu-android_*.so, libc++_shared.so) | VoxNexus MT v0.1.3 android-arm64-v8a 官方包 | Engine: MIT License（原文件见 `resources/licenses/voxnexus-mt/ENGINE-LICENSE`） |
| transcribe.cpp / ggml (libparakeet_jni.so, both flavors) | transcribe.cpp v0.6.0 + bundled ggml；Android NDK r29 + CMake 静态编译（CPU 后端） | MIT License |
| RapidOCRLite (libppocr_jni.so, both flavors) | RapidAI/RapidOCRLite v5.0.0a18（纯 C++20 OCR 引擎，无 ONNX Runtime/OpenCV）+ 本工程 `third_party/ppocr_jni/` JNI 包装；Android NDK r29 + CMake 静态链接 | Apache License 2.0（原文见 `resources/licenses/rapidocrlite/LICENSE`） |

注：v1.6.0 起 `libllama_server.so` 为官方 `bin/llama-server` 改名，OpenCL 后端未参与链接/未随包分发；各 arm64 库的 `.debug*` 调试段已移除。`libssl.so`/`libcrypto.so` 由 Termux `libssl.so.4`/`libcrypto.so.4` 改名并修正依赖字符串。

## Models（v1.9.9 / v1.4.5 起 APK 不内置模型，模型通过 `resources/packs/` 的两个 FullPack 分发并由 App 导入；`resources/models/` 保留原始模型便于打包与手动导入）
| 模型 | 来源 | 许可证 / 说明 |
|---|---|---|
| Hy-MT3-1.8B-GGUF (`Hy-MT3-1.8B-Q4_K_M.gguf`) | Tencent Hunyuan，https://modelscope.cn/models/Tencent-Hunyuan/Hy-MT3-1.8B-GGUF | Apache License 2.0（据官方仓库说明） |
| SenseVoice-Small (`model.int8.onnx`, `tokens.txt`) | FunAudioLLM / sherpa-onnx ONNX 导出；https://modelscope.cn/models/pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue；**随 FullPack 模型包分发** | 以模型原始仓库许可证为准（FunAudioLLM/SenseVoice）；对外分发含该模型的模型包/APK 前请随附上游许可/署名 |
| VoxNexus-MT-0.6B-Q4_0 (`VoxNexus-MT-0.6B-Q4_0.gguf`) | VoxNexus MT 0.6B（T5Gemma2，33 语言）；https://huggingface.co/VoxNexus/VoxNexus-MT-0.6B-GGUF；**随 VoxTrans-FullPack 模型包分发** | VoxNexus MT Community License 1.0 + Gemma Terms of Use：非商业及评估免费；商业化需注册且年营收 ≤ 100 万美元并署名 “Powered by VoxNexus”，超过需企业许可；再分发与衍生模型受限（详见 `resources/licenses/voxnexus-mt/`）；对外分发含该模型的模型包/APK 前请核对并随附许可文本 |
| Huihui-HY-MT1.5-1.8B-abliterated (`Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf`) | huihui-ai / mradermacher GGUF；仅作为可选本地模型资源 | 以模型上游仓库许可证为准（基于 Hunyuan HY-MT1.5，请自行核对模型卡条款） |
| Parakeet TDT 0.6B v3 Q4_K_M (`parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf`) | NVIDIA `nvidia/parakeet-tdt-0.6b-v3`（25 种欧洲语言）；GGUF 量化来自 `handy-computer/parakeet-tdt-0.6b-v3-gguf` | **CC-BY-4.0**（允许商用与再分发，需署名；完整许可与 NOTICE 见 `resources/models/parakeet/`） |
| Parakeet TDT 0.6B v3 QNN (`parakeet_qnn/libencoder.so`, `libdecoder.so`, `libjoiner.so`, `tokens.txt`) | sherpa-onnx Release `asr-models-qnn-2`：`sherpa-onnx-qnn-parakeet-tdt-0.6b-v3-10s-android-aarch64`（源自 NVIDIA Parakeet TDT 0.6B v3）；仅 VoxTrans 骁龙 HTP v75 可选 | **CC-BY-4.0**（需署名；NVIDIA 模型许可与 NOTICE 见 `resources/models/parakeet/`） |
| PP-OCRv6 small 检测/识别/字典 (`ppocr/PP-OCRv6_det_small.onnx`, `PP-OCRv6_rec_small.onnx`, `ppocrv6_dict.txt`) 与 PP-OCRv4 mobile cls (`ch_ppocr_mobile_v2.0_cls_mobile.onnx`) | RapidAI/RapidOCR ModelScope v3.10.0 / v3.9.2（上游 PaddleOCR）；**随 FullPack 模型包分发** | Apache License 2.0（见 `resources/licenses/rapidocrlite/`） |

## Fonts / UI
- 界面未内置第三方字体或图标库；图标为自制内联 SVG / Android 矢量图。

## Note
本文件为开发工程内的合规提示，不构成法律意见；正式分发前请按上游仓库随附的 LICENSE 文本核对并附上完整许可证。
