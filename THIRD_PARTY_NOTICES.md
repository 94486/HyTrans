# Third-Party Notices（第三方许可与开源鸣谢）

HyTrans / VoxTrans 原创代码采用 **MITNC-1.0（MIT + NO CLAUDE License，SPDX：`LicenseRef-MITNC-1.0`）**，见根目录 `LICENSE`。

本文件是两个 App 全部第三方组件、许可与署名/随附义务的唯一清单；逐项审查结论、已修正问题与发布前待办见 [`docs/OPEN_SOURCE_REVIEW.md`](docs/OPEN_SOURCE_REVIEW.md)。

## 1. App 内展示（关于与开源鸣谢）

- **关于卡片**（设置页底部）：展示软件名称（关于 HyTrans / 关于 VoxTrans）、版本号、作者「略懂的大龙猫」、开源地址 `https://github.com/94486/HyTrans`（可点击打开）、开源协议 **MITNC-1.0（MIT + NO CLAUDE License）**；另有应用内存/系统可用内存与「开源鸣谢」「复制诊断信息」入口。关于卡片不展示第三方许可内容。
- **「开源鸣谢」弹窗**（`#licenseMask`，两个版本共用同一份 HTML，按 `[data-only]` 只显示当前版本实际引入的条目）：按「翻译模型 / 语音与 OCR 模型 / 推理引擎与原生库」三组，每条只列**模块名称与开源许可协议**，不展示来源链接、义务说明与许可全文。
- **VoxNexus 署名**：VoxTrans 的 VoxNexus-MT-0.6B 条目保留主色加粗 `Powered by VoxNexus` 与许可名称（VoxNexus MT Community License 1.0 + Gemma Terms of Use），满足 VoxNexus MT Community License 1.0 §5.2；HyTrans 不显示该条目。
- **展示原则**：App 内只呈现本项目的 MITNC 协议、开源地址与第三方模块名称及许可协议，**不把许可全文或合规条款塞进 APK**。FunASR / CC-BY-4.0 等许可要求的出处、作者与修改署名，随对应 FullPack 的 `LICENSE`/`NOTICE` 与本文件第 2–4 节承载；许可原文保存在工程 `resources/licenses/` 与 `resources/models/parakeet/`，对外分发时按第 4 节随附。

## 2. Runtime libraries / Native libraries

| 组件 | 适用版本 | 来源与版本 | 许可证 | 许可原文 / 说明 |
|---|---|---|---|---|
| Kotlin 标准库 + JetBrains annotations | 两个版本 | Kotlin 2.0.21（`kotlin-stdlib`）、`org.jetbrains:annotations:13.0`，Gradle 运行时依赖自动打包 | Apache License 2.0 | 随 APK 分发；许可原文随上游发行物/发布材料提供 |
| llama.cpp / ggml（llama-server、CPU / Hexagon / RPC 后端、mtmd） | HyTrans；VoxTrans 随 VoxNexus 引擎包 | b13368；llama.cpp 官方 `llama-b13368-bin-android-arm64-snapdragon.tar.gz` 构建（去除调试段与 OpenCL 链接） | MIT License | 保留版权与许可声明 |
| llama.cpp / ggml（CPU 变体 armv8.0/8.2/8.6/9.0/9.2，KleidiAI） | HyTrans | b13368 源码 + Android NDK r29 + ARM KleidiAI v1.32.0 | MIT（llama.cpp/ggml）；Apache-2.0（KleidiAI） | 保留版权与许可声明 |
| OpenSSL (`libssl.so`, `libcrypto.so`) | HyTrans | 3.6.5；Termux `openssl3` aarch64 | Apache License 2.0 | 随发布材料提供许可原文 |
| LLVM libc++ (`libc++_shared.so`) | 两个版本 | Termux `libc++ 30` aarch64（HyTrans）；VoxNexus 引擎包内置（VoxTrans） | Apache License 2.0 with LLVM Exceptions | 随发布材料提供许可原文 |
| sherpa-onnx (`libsherpa-onnx-jni.so` + Kotlin API `com.k2fsa.sherpa.onnx`) | 两个版本 | 2.0.2；HyTrans 使用 npm `@siteed/sherpa-onnx.rn@2.0.2` CPU 构建；VoxTrans 使用官方 sherpa-onnx 2.0.2 QNN 预编译构建（`provider=qnn`） | Apache License 2.0 | 随发布材料提供许可原文 |
| ONNX Runtime (`libonnxruntime.so`) | 两个版本 | bundled by sherpa-onnx 2.0.2（两 flavor 相同） | MIT License | 保留版权与许可声明 |
| transcribe.cpp v0.6.0 + bundled ggml (`libparakeet_jni.so`, `libparakeet_jni_base.so`) | 两个版本 | transcribe.cpp v0.6.0 + bundled ggml；Android NDK r29 + CMake 静态编译（CPU 后端）；本工程 `third_party/parakeet_jni/` JNI 包装 | MIT License | 保留版权与许可声明 |
| RapidOCRLite v5.0.0a18 (`libppocr_jni.so`) | 两个版本 | RapidAI/RapidOCRLite v5.0.0a18（纯 C++20 OCR 引擎，无 ONNX Runtime/OpenCV）+ 本工程 `third_party/ppocr_jni/` JNI 包装；NDK r29 静态链接 | Apache License 2.0 | 原文与 NOTICE 见 `resources/licenses/rapidocrlite/{LICENSE,NOTICE}` |
| Qualcomm QNN 运行库（`libQnnHtp.so`、`libQnnHtpPrepare.so`、`libQnnSystem.so`、`libQnnHtpV75Stub.so`、`libQnnHtpV75Skel.so`） | VoxTrans | Qualcomm AI Runtime / QNN 2.51.0；取自官方 sherpa-onnx 2.0.2 QNN 预编译 APK（来源 `com.qualcomm.qti:qnn-runtime:2.51.0` AAR） | Qualcomm Technologies 专有许可 | NOTICE 与 LICENSE 见 `resources/licenses/qnn/{NOTICE.txt,LICENSE.pdf}`；再分发须遵守 Qualcomm 条款 |
| VoxNexus-MT engine (`libvoxnexus_cli.so`、`libvoxnexus-mt.so`、`libllama.so`、`libggml*.so`、7 个 `libggml-cpu-android_*.so`、`libc++_shared.so`) | VoxTrans | VoxNexus MT v0.1.3 android-arm64-v8a 官方包 | Engine: MIT License | 原文见 `resources/licenses/voxnexus-mt/ENGINE-LICENSE` |

注：v1.6.0 起 `libllama_server.so` 为官方 `bin/llama-server` 改名，OpenCL 后端未参与链接/未随包分发；各 arm64 库的 `.debug*` 调试段已移除。`libssl.so`/`libcrypto.so` 由 Termux `libssl.so.4`/`libcrypto.so.4` 改名并修正依赖字符串。VoxTrans 不包含 OpenSSL 与 KleidiAI 变体。

## 3. Models（v1.9.9 / v1.4.5 起 APK 不内置模型，模型通过 `resources/packs/` 的两个 FullPack 分发并由 App 导入；`resources/models/` 保留原始模型便于打包与手动导入）

| 模型 | 来源 | 许可证 / 署名要求 | 许可原文 / 说明 |
|---|---|---|---|
| Hy-MT3-1.8B-GGUF (`Hy-MT3-1.8B-Q4_K_M.gguf`) | Tencent Hunyuan，https://modelscope.cn/models/Tencent-Hunyuan/Hy-MT3-1.8B-GGUF；**随 HyTrans-FullPack 分发** | Apache License 2.0（官方模型卡标注） | 随发布材料提供 Apache-2.0 原文 |
| SenseVoiceSmall (`model.int8.onnx`, `tokens.txt`) | SenseVoiceSmall by FunAudioLLM / FunASR, Alibaba Group；https://www.modelscope.cn/models/iic/SenseVoiceSmall；本工程使用 ONNX 导出 https://modelscope.cn/models/pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue；**随两个 FullPack 分发，App 也支持在线下载** | **FunASR Model License v1.1（`funasr-model-license-v1.1`）+ SenseVoiceSmall 商用说明**：允许商用与再分发；须注明出处与作者信息并保留 `SenseVoiceSmall` 模型名称 | `resources/licenses/funasr-sensevoice/{MODEL_LICENSE,NOTICE}`；建议署名：`SenseVoiceSmall by FunAudioLLM / FunASR, Alibaba Group` |
| VoxNexus-MT-0.6B-Q4_0 (`VoxNexus-MT-0.6B-Q4_0.gguf`) | VoxNexus MT 0.6B（T5Gemma2，33 语言）；https://huggingface.co/VoxNexus/VoxNexus-MT-0.6B-GGUF；**随 VoxTrans-FullPack 分发** | VoxNexus MT Community License 1.0 + Gemma Terms of Use：非商业及评估免费；商业化需注册且年营收 ≤ 100 万美元并署名 “Powered by VoxNexus”，超过需企业许可；再分发与衍生模型受限 | `resources/licenses/voxnexus-mt/`（含 NOTICE 与 Gemma Terms）；细则见第 5 节 |
| Huihui-HY-MT1.5-1.8B-abliterated (`Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf`) | huihui-ai / mradermacher GGUF；仅作为可选本地模型资源，**不在 FullPack 中**，由用户自行导入 | 以模型上游仓库许可证为准（基于 Hunyuan HY-MT1.5；上游未归档明确许可文本，发布前需核对） | 见 `resources/README.md` |
| Parakeet TDT 0.6B v3 Q4_K_M (`parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf`) | NVIDIA `nvidia/parakeet-tdt-0.6b-v3`（25 种欧洲语言）；GGUF 量化来自 `handy-computer/parakeet-tdt-0.6b-v3-gguf`；**随两个 FullPack 分发，App 也支持在线下载** | **CC-BY-4.0**：署名 NVIDIA；标注量化修改（handy-computer GGUF 转换/量化）；附许可链接与 NOTICE | `resources/models/parakeet/{LICENSE,NOTICE}` |
| Parakeet TDT 0.6B v3 QNN (`parakeet_qnn/libencoder.so`, `libdecoder.so`, `libjoiner.so`, `tokens.txt`) | sherpa-onnx Release `asr-models-qnn-2`：`sherpa-onnx-qnn-parakeet-tdt-0.6b-v3-10s-android-aarch64`（源自 NVIDIA Parakeet TDT 0.6B v3）；仅 VoxTrans 骁龙 HTP v75 可选；**随 VoxTrans-FullPack 分发** | **CC-BY-4.0**：署名 NVIDIA 与来源 | `resources/models/parakeet/{LICENSE,NOTICE}` |
| PP-OCRv6 small 检测/识别/字典 (`PP-OCRv6_det_small.onnx`, `PP-OCRv6_rec_small.onnx`, `ppocrv6_dict.txt`) 与 PP-OCRv4 mobile cls (`ch_ppocr_mobile_v2.0_cls_mobile.onnx`) | RapidAI/RapidOCR ModelScope v3.10.0 / v3.9.2（上游 PaddleOCR）；**随两个 FullPack 分发，App 也支持在线下载** | Apache License 2.0 | `resources/licenses/rapidocrlite/{LICENSE,NOTICE}`（NOTICE 同时覆盖 RapidOCRLite 与上述模型） |

## 4. 许可义务与落地对照

| 许可 | 适用组件 | 主要义务 | 本工程落地 |
|---|---|---|---|
| MIT | llama.cpp/ggml、ONNX Runtime、transcribe.cpp/ggml、VoxNexus MT 引擎 | 分发时保留版权声明与许可声明 | 「开源鸣谢」列出组件与 MIT；VoxNexus 引擎原文在 `resources/licenses/voxnexus-mt/ENGINE-LICENSE`；其余 MIT 组件在发布材料/随附文档中提供上游 LICENSE |
| Apache-2.0 | Hy-MT3-1.8B、KleidiAI、OpenSSL、sherpa-onnx、RapidOCRLite、PP-OCRv6/PP-OCRv4、Kotlin 标准库/annotations | 提供 Apache-2.0 副本；保留上游 NOTICE（如有）；标注修改 | 「开源鸣谢」列出组件与许可；RapidOCRLite 的 LICENSE/NOTICE 已归档于 `resources/licenses/rapidocrlite/`；模型与库分发时随附对应许可原文 |
| Apache-2.0 with LLVM Exceptions | LLVM libc++ | 同 Apache-2.0，另含 LLVM 例外条款 | 「开源鸣谢」列明许可名称；发布时随附上游 LICENSE |
| CC-BY-4.0 | Parakeet TDT 0.6B v3（CPU GGUF 与 QNN） | 署名作者、标注修改、给出许可链接、保留 NOTICE | 「开源鸣谢」列模块名称与 `CC-BY-4.0`；NVIDIA 署名、handy-computer 量化修改、许可链接与 NOTICE 随 `resources/models/parakeet/{LICENSE,NOTICE}` 分发，并在本文件第 3 节记录 |
| FunASR Model License v1.1 | SenseVoiceSmall | 注明出处与作者信息，保留模型名称 | 「开源鸣谢」列模块名称与 `FunASR Model License v1.1`；建议署名 `SenseVoiceSmall by FunAudioLLM / FunASR, Alibaba Group` 与原文保存在 `resources/licenses/funasr-sensevoice/`，随 FullPack 分发 |
| VoxNexus MT Community License 1.0 + Gemma Terms of Use | VoxNexus-MT-0.6B | 署名、注册/营收门槛、随附许可/Gemma Terms、保留 NOTICE、衍生模型限制等 | 见第 5 节（「开源鸣谢」弹窗内 `Powered by VoxNexus` 署名 + 工程许可目录 + 发布随附） |
| Qualcomm Technologies 专有许可 | QNN 运行库（VoxTrans） | 遵守 Qualcomm 条款，随附 NOTICE/LICENSE | 「开源鸣谢」列明 Qualcomm Technologies 专有许可；`resources/licenses/qnn/` 保存 NOTICE 与 LICENSE；再分发前复核条款 |
| MITNC-1.0（项目自有） | HyTrans / VoxTrans 原创代码 | source-available，非 OSI 开源；排除 Anthropic 及其关联方与 Claude 等产品 | 根目录 `LICENSE`；关于卡片展示协议名称与开源地址 |

## 5. VoxNexus 许可合规落地说明（VoxNexus MT Community License 1.0 + Gemma Terms of Use）

| 条款 | 许可要求 | 本工程做法 |
|---|---|---|
| §5.2 署名 | 商业使用须在网站、用户界面、产品文档、“About”页或公开发布材料任一显著位置展示 “Powered by VoxNexus” | 置于设置页「关于」卡片进入的「开源鸣谢」弹窗（`#licenseMask`）VoxNexus-MT-0.6B 条目：模型许可名称 + 主色加粗 `Powered by VoxNexus`；弹窗按版本过滤，仅 VoxTrans 显示该条目；不放入翻译主界面，许可全文不随 APK 打包 |
| §5.1(a) 许可随附 | 分发 Materials（含集成在产品中）须提供本许可与 Gemma Terms 副本；集成产品可在法律/开源声明或随附文档中给出许可或链接（Gemma Terms 仍需副本） | App 内不内置许可全文，只在「开源鸣谢」弹窗展示许可名称；完整原文保留在 `resources/licenses/voxnexus-mt/`。APK 本身不含模型，对外分发 `VoxTrans-FullPack` 或含模型产物时须随附 `VoxNexus-LICENSE` 与 `VoxNexus-GEMMA_TERMS` |
| §5.1(b) NOTICE | 随 Materials 保留 VoxNexus 提供的 NOTICE 原文（除 §5.3 衍生模型补充外不得修改） | `resources/licenses/voxnexus-mt/VoxNexus-NOTICE` 原样保留，随模型包/发布材料分发 |
| §5.1(c) 告知 | 告知商业实体接收方 §3、§4 的营收门槛与注册要求 | 随附的 `VoxNexus-LICENSE`（§3、§4）与 `VoxNexus-NOTICE` 已包含该信息；开发文档同步记录：商业使用前在 `https://voxnexus.ai/community-license/register` 注册；机构（含关联方）年营收 ≤ USD 1,000,000 免费但须注册并署名；超过须取得企业许可（`partner@voxnexus.ai`） |
| §4 注册 / §3 营收门槛 | 商业使用前由商业实体完成注册；超过门槛须企业许可 | 属发布者/商业使用方义务，App 不收集注册信息；由分发者在首次商业使用前完成注册 |
| §6 Gemma Terms | 遵守 Gemma Terms（含禁止用途）并随附副本 | 原文在 `resources/licenses/voxnexus-mt/VoxNexus-GEMMA_TERMS`，与模型一并分发；App 内仅通过许可名称引用 |

## Fonts / UI

- 界面未内置第三方字体或图标库；图标为自制内联 SVG / Android 矢量图。

## Note

本文件为开发工程内的合规提示，不构成法律意见；正式分发前请按上游仓库随附的 LICENSE 文本核对并附上完整许可证。逐项审查过程、已修正问题与发布前待办见 [`docs/OPEN_SOURCE_REVIEW.md`](docs/OPEN_SOURCE_REVIEW.md)。
