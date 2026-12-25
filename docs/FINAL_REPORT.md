# 最终方案与真机验收报告（定版）

> 定版日期：2026-12-25　｜　作者：**略懂的大龙猫**
> 结论：主应用 **HyTrans 1.10.0**、备选 **VoxTrans 1.5.0**；语音识别默认 **SenseVoice-Small**（中/英/日/韩/粤），可选 **Parakeet TDT 0.6B v3 Q4_K_M** 外语引擎（25 种欧洲语言，自动路由）；**离线模型包策略（APK 轻量不含模型，每个 App 导入一个 FullPack 一次安装全部模型；HyTrans-FullPack / VoxTrans-FullPack）**；**VoxTrans 1.4.x 新增可选 Parakeet QNN（骁龙 HTP v75，CPU 自动兜底），HyTrans 保持原方案不启用 QNN**；**OCR 图片翻译模式（PP-OCRv6 small，RapidOCRLite CPU）** 结果可保存 TXT/MD/DOCX；Qwen3-ASR 经实测后放弃；SenseVoice QNN、RapidOCRLite Vulkan 暂不落地。

## 1. 定版产物

| 应用 | 包名 | 版本 | 模型 | APK | SHA-256 |
|---|---|---|---|---|---|
| **HyTrans 离线翻译** | `com.hytrans.app` | 1.10.0 (versionCode 41) | 轻量 APK（无模型）；导入 `HyTrans-FullPack-1.0.0.zip`（Hy-MT3 + SenseVoice + OCR + Parakeet CPU） | `dist/HyTrans-1.10.0-debug.apk`（约 90 MiB） | `167366c8bd46610d2b5c63550eb4a23b1a98acd054c46cc2576afbcc60d8d308` |
| **VoxTrans 离线翻译** | `com.hytrans.vox` | 1.5.0 (versionCode 31) | 轻量 APK（含 QNN 运行库，无模型）；导入 `VoxTrans-FullPack-1.0.0.zip`（VoxNexus + SenseVoice + OCR + Parakeet CPU + Parakeet QNN 条件文件） | `dist/VoxTrans-1.5.0-debug.apk`（约 135 MiB） | `262ccbe28db12b40da92bebee952eae311bc71ba56c69facf063915c62100f84` |

- 两个 APK 均已通过 `zipalign -c -P 16 4` 校验，并使用同一 `keystore/debug.keystore` 调试签名，可同时安装在同一台设备。
- 2026-12-25：局域网翻译服务版本（HyTrans 1.10.0 / VoxTrans 1.5.0）：APK 大小约 90.2 MiB / 134.9 MiB；已在 Lenovo TB710FU（Android 17）真机通过 `hymt/vox server` 冒烟、翻译/UI/runtime 回归与息屏访问验证，详见 `docs/LAN_SERVER_DESIGN.md` 与 `docs/LAN_SERVER_API.md`。
- 真机验收记录基于上一验收版本 1.9.14 / 1.4.10（骁龙验证机已安装：`com.hytrans.app` 1.9.14、`com.hytrans.vox` 1.4.10；两个 App 均已通过「导入模型包」分别导入对应 FullPack（HyTrans 2.11 GB / VoxTrans 1.74 GB）：逐文件 SHA-256 校验通过，导入后模型/ASR/OCR/引擎就绪并完成翻译冒烟（VoxTrans 0.52–0.86s；HyTrans 0.29s / 37.9 tok/s）；完整模型包已放在设备 `/sdcard/Download/HyTrans-Packs/`。`dist/` 上一版本 APK 已推送到 `/sdcard/Download/`。v1.9.15 / v1.4.11 为标签页合并与模型包入口 UI 调整版本；v1.9.16 / v1.4.12 为 MITNC-1.0 许可证与“开源大模型辅助生成”说明更新版本；两者均通过构建、页面级/发布校验，本次未连接真机复测。
- 天玑验证机（REDMI K80 Ultra / MT6991 / Android 17）已同步安装最终版本与两个 FullPack 并完成验收：VoxTrans 导入 VoxTrans-FullPack 成功且 QNN 4 文件按设备约束自动跳过（`skipped=4`，内部 `files/parakeet_qnn/` 为空），`qnnSupported=false`、QNN 行隐藏、推理走 CPU，翻译冒烟通过（0.75s / 46 字）；HyTrans 导入 HyTrans-FullPack 成功，`engineBinary=true`、Hexagon 不可用回退 KleidiAI CPU，翻译冒烟通过（0.53s / 27.4 tok/s）；两版本 `ui|translate` 通过。
- 验证设备：
  - **骁龙**：Lenovo TB710FU（SM8650Q / 骁龙 8 Gen 3 / Adreno 750 / Hexagon v75 / Android 16）
  - **天玑**：REDMI K80 Ultra（MT6991 / 天玑 9400+ / Android 17）

## 2. 最优方案

> 阶段开发逻辑与核心数据总览见 [DEVELOPMENT_LOGIC.md](DEVELOPMENT_LOGIC.md)；各模型/引擎的选型理由、落选对比、硬件分工、验证规范与后续提升路线见 [ENGINE_SELECTION.md](ENGINE_SELECTION.md)。

### 2.1 主应用 HyTrans 1.10.0（功能完整，保持原方案）
- **翻译模型**：Hy-MT3-1.8B Q4_K_M（1286 MB），78 种目标语言、翻译风格、术语表、历史记录、文档翻译、对讲模式。
- **加速策略（默认「最优模式」自动选择，可手动切换，失败自动回退 CPU）**：
  - 骁龙 8 Gen 3：**Hexagon NPU**（llama.cpp 官方 b13368 Snapdragon 构建，`-ngl 99 --device HTP0`）。实测 prefill 1083.6 t/s、decode 36.3 t/s（CPU 为 115.8 / 28.3）；App 内端到端 35.7–36.5 tok/s。
  - 天玑 9400+：**CPU KleidiAI armv9.2 变体**（llama.cpp b13368 + KleidiAI v1.32.0，7 个 CPU 变体运行时自动打分选择）。实测 prefill 78–97 t/s、decode 20–22 t/s；App 内端到端 21.2–22.4 tok/s。
  - 线程固定 4、上下文 2048、生成参数（Temperature 0.7 / Top-p 0.6 / Top-k 20 / 重复惩罚 1.05 / 最大输出 2048）由 `EngineCapabilities.tuned` 自动下发，设置页只读展示。
  - **已移除/否决**：Vulkan（天玑更慢、骁龙驱动失败）、Adreno OpenCL（输出乱码且更慢）、MediaTek NPU（无通用 GGUF 路径）、Legacy GenieX/QAIRT 骨架。
- **语音识别**：默认 SenseVoice-Small int8（228 MB，中/英/日/韩/粤），sherpa-onnx 2.0.2，4 线程；新增可选 Parakeet TDT 0.6B v3 Q4_K_M（463 MB，25 种欧洲语言），按源语言自动路由（中/英/日/韩/粤用 SenseVoice，其他欧洲语言用 Parakeet）；两个引擎按需懒加载并保留已加载实例，避免混合语言对讲反复重载。
- **OCR 图片翻译（v1.9.0 新增）**：PP-OCRv6 small（det 9.9 MB + rec 21.2 MB + dict 75 KB + 可选 cls 0.6 MB，约 31 MB）通过 RapidOCRLite v5.0.0a18（纯 C++20，无 ONNX Runtime/OpenCV，Apache-2.0）运行在 CPU（2–4 线程）；新增「文档/OCR」页内的图片 OCR 分段（v1.9.15 起与文档页合并）与设置页 OCR 模型卡：相册选图或直接拍照识别（v1.9.2，临时照片识别后自动清理）→可编辑原文→自动流式翻译→可保存 TXT / MD / DOCX（有效 OOXML ZIP，含标题/原文/译文），历史记录标记 `OCR`，支持复制/TTS 朗读；修复未选图时预览区破图占位 bug（`.ocr-preview-wrap[hidden]`）并补充空结果提示；进入 OCR 页不自动卸载 SenseVoice/Parakeet（保留已加载 ASR 模型），离开 OCR 页卸载 OCR 引擎，翻译模型保持加载；`releaseAsrEngines` 保留为手动释放接口。
- **可选模型**：`resources/models/Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf` 作为无限制版候选，可按需导入；默认仍推荐 Hy-MT3。
- **模型包**：APK 不内置模型；导入 `HyTrans-FullPack-1.0.0.zip` 一次安装 Hy-MT3+SenseVoice+OCR+Parakeet CPU；单文件导入/下载仍保留作备用。
- **QNN 策略**：HyTrans 不启用 QNN：设置页 QNN 行保持隐藏（`parakeetQnnSupported=false`，原因「仅 VoxTrans 支持 QNN 加速」），Parakeet 继续使用 CPU transcribe.cpp，翻译继续使用 Hexagon NPU / KleidiAI CPU 原方案。

### 2.2 备选应用 VoxTrans 1.5.0（轻量快速 + 模型包 + 可选 QNN ASR）
- **翻译模型**：VoxNexus-MT-0.6B Q4_0（346 MB，T5Gemma2，33 语言）。
- **引擎**：VoxNexus MT v0.1.3 官方 arm64 引擎，CPU 常驻 CLI worker 池（按语言对缓存，最多 4 个）。
- **UI 差异**：品牌/包名/模型目录独立；隐藏术语表、翻译风格、加速后端、生成参数等不支持的 UI；语言限定 33 种（`zh-CN→zh-Hans`、`zh-TW→zh-Hant`、`tl→fil`）。
- **OCR**：与 HyTrans 相同的 PP-OCRv6 small OCR 页（33 种语言、无自动识别源语言、支持相册选图/拍照、TXT/MD/DOCX 导出，OCR 页保留已加载 ASR 模型）。
- **模型包**：APK 不内置模型；导入 `VoxTrans-FullPack-1.0.0.zip` 一次安装 VoxNexus+SenseVoice+OCR+Parakeet CPU+Parakeet QNN（QNN 按设备约束条件安装，不支持设备自动跳过）。
- **Parakeet QNN（v1.4.x 新增，可选）**：在骁龙 SM8650/SM8635/SM7675（HTP v75）上可导入 sherpa-onnx QNN 模型（`libencoder.so`/`libdecoder.so`/`libjoiner.so`/`tokens.txt`，导入到内部 `files/parakeet_qnn/`），通过 sherpa-onnx 2.0.2 `provider="qnn"` + `htpPerfMode=true` 在 Hexagon NPU 上运行 Parakeet；加载/识别失败或非 HTP v75 平台自动使用 CPU GGUF。VoxTrans 翻译固定 CPU，不与 QNN 争用 HTP。QNN 运行库增加约 86 MiB；轻量 APK（不含模型）约 135 MiB。
- **限制**：不支持术语表/翻译风格，仅 33 种语言；许可为 VoxNexus MT Community License 1.0 + Gemma Terms（商业化需注册并署名，年营收 > 100 万美元需企业许可，详见 `resources/licenses/voxnexus-mt/`）；**开源鸣谢弹窗（设置 → 关于 →「开源鸣谢」，仅 VoxTrans 显示该条目）内展示 “Powered by VoxNexus” 署名及许可名称（许可全文不随 APK 打包；合规映射与分发职责见 `THIRD_PARTY_NOTICES.md`）**；QNN 运行库受 Qualcomm 许可约束（见 `resources/licenses/qnn/`），模型 + context 约 1.2 GB 内部存储。
- 与 HyTrans 功能差异：翻译引擎没有 Hexagon NPU 加速，但 0.6B 模型在 CPU 上已经很快；ASR 在骁龙 HTP v75 上可选 QNN 加速（HyTrans 不启用）。

## 3. 翻译速度实测：HyTrans vs VoxTrans

测试口径：同一组文本通过 WebView 内 `translateText` 调用，含引擎请求/进程 IPC/超长句切分；模型已预热，不含首次加载。时间单位为毫秒。

| 设备 / 文本 | HyTrans（Hy-MT3） | VoxTrans（VoxNexus） | VoxTrans 快 |
|---|---:|---:|---:|
| **骁龙 8 Gen 3**（HyTrans 用 Hexagon NPU） | | | |
| 中→英 15 字 | 330 ms | 127 ms | 2.6× |
| 中→英 22 字 | 496 ms | 124 ms | 4.0× |
| 中→英 67 字 | 1057 ms | 316 ms | 3.3× |
| 英→中 55 字符 | 298 ms | 111 ms | 2.7× |
| 英→中 186 字符 | 738 ms | 259 ms | 2.9× |
| **天玑 9400+**（HyTrans 用 KleidiAI CPU） | | | |
| 中→英 15 字 | 529 ms | 126 ms | 4.2× |
| 中→英 22 字 | 801 ms | 169 ms | 4.7× |
| 中→英 67 字 | 2050 ms | 420 ms | 4.9× |
| 英→中 55 字符 | 561 ms | 143 ms | 3.9× |
| 英→中 186 字符 | 1450 ms | 400 ms | 3.6× |

结论：
- VoxTrans 端到端速度约为 HyTrans 的 **3 倍（骁龙）/ 4.3 倍（天玑）**，模型体积约为 HyTrans 的 27%。
- 两者测试句译文语义均正确；HyTrans 语言/风格/术语表覆盖更完整，VoxTrans 适合作为纯翻译轻量备选。
- 内部分码速度：HyTrans 约 36 tok/s（骁龙 NPU）/ 22 tok/s（天玑 CPU）；VoxNexus 约 180–195 tok/s（骁龙）/ 107–111 tok/s（天玑）。

## 4. 语音识别实测与最终取舍

### 4.1 最终结论：保留 SenseVoice-Small，放弃 Qwen3-ASR
- Qwen3-ASR 0.6B 的两个方案均评估过：
  - **llama.cpp**：官方 `ggml-org/Qwen3-ASR-0.6B-GGUF` 仅提供 Q8_0/BF16 主模型 + Q8 mmproj，无官方 Q4；第三方 Q4 使用自定义 `qwen3-asr` 架构，llama.cpp 不兼容；实测 Q4 为 Q8 二次量化（484 MB + 214 MB mmproj = 699 MB）。Q4 并不比 Q8 更快（瓶颈在音频编码器）。
  - **sherpa-onnx**：官方 `sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25` 约 985 MB（`conv_frontend` 42 MB + `encoder.int8` 174 MB + `decoder.int8` 721 MB + tokenizer），体积比 llama.cpp Q4 大、比 Q8 略小；当前 App 的 sherpa JNI/Kotlin API 已含 Qwen3 配置，但真机验证成本与模型体积/内存开销不划算。
- 真机速度对比（同一批 16 kHz 单声道音频，CPU 4 线程，热态）：

| 设备 / 音频 | SenseVoice-Small | Qwen3-ASR Q8_0 | Qwen3-ASR Q4_K_M |
|---|---:|---:|---:|
| 骁龙：4 s 中文 | 0.09–0.10 s | 1.07 s | 0.97 s（冷启首请求 10.27 s） |
| 骁龙：17 s 中文 | 0.35–0.38 s | 3.79 s | 3.59 s |
| 骁龙：22 s 中文 | 0.51–0.69 s | 4.27 s | 4.59 s |
| 天玑：4 s 中文 | 0.119 s | 2.29 s | 2.23 s |
| 天玑：17 s 中文 | 0.42–0.45 s | 6.63 s | 7.34 s |
| 天玑：22 s 中文 | 0.57–0.59 s | 8.26 s | 9.11 s |
| 天玑：10.5 s 英文 | 0.24 s | — | 4.44 s |

- **速度差**：SenseVoice 比 Qwen3-ASR 快约 **10–18 倍**；RTF 上 SenseVoice ≈ 0.02–0.03，Qwen3-ASR ≈ 0.20–0.57。
- **准确度**：干净中英文样本两者均正确；Qwen3-ASR 的优势是 30 语言 + 22 中文方言、歌词/说唱，但需要接受 699–985 MB 模型、1.4–1.8 GB 运行时 RSS 与数秒级等待；对当前翻译 App 的核心场景（语音输入/对讲）收益不足，因此**放弃接入**。

### 4.2 可选外语引擎：Parakeet TDT 0.6B v3 Q4_K_M（v1.7.0 新增）
- 接入方式：transcribe.cpp v0.6.0 + Android NDK r29 静态编译 `libparakeet_jni.so`（约 3.2 MB，CPU 后端，无 Vulkan/CUDA/Metal/OpenMP），通过 JNI 直接接收 16kHz 单声道 float PCM，无临时 WAV/HTTP/子进程开销；模型为 485,425,504 字节 CC-BY-4.0。
- 实测（骁龙 8 Gen 3，CPU 4 线程，JNI；测试音频来自模型仓库 test_wavs）：
  - 模型加载：0.16–0.33 秒。
  - 德语（2.75s 音频）：601ms/460ms（RTF ≈ 0.17–0.22），文本正确；
  - 英语（3.85s）：628ms/612ms（RTF ≈ 0.16），文本正确；
  - 西班牙语（5.33s）：875ms/850ms（RTF ≈ 0.16），出现 1 处多词（“hacer quién por tu país”）；
  - 法语（4.97s）：824ms/816ms（RTF ≈ 0.16），文本正确。
  - 进程 RSS 约 1.13 GB（含 WebView 与翻译引擎）；相比 SenseVoice 仍较慢（RTF 0.16–0.22 vs 0.02–0.03），但显著快于 Qwen3-ASR（RTF 0.20–0.57，且无法覆盖欧洲多语种）。
- 路由与 UI：设置页「外语语音识别」可下载/导入 Parakeet 模型；引擎 chips 为自动 / SenseVoice / Parakeet（欧洲语言）；自动模式下中文/英语/日韩粤走 SenseVoice，其余 Parakeet 支持的欧洲语言走 Parakeet；Parakeet 不支持的语言自动回退 SenseVoice。
- 天玑 9400+ 实测（初版 CPU 4 线程，JNI）：加载 0.26–0.67s；德语 948/639ms、英语 824/807ms、西语 1117/1098ms、法语 1045/1031ms（热态 RTF ≈ 0.21–0.23），输出与骁龙一致（含西语同 1 处多词）；进程 RSS 约 1.15 GB。
- **v1.8.0 优化后实测**：重新用 ARMv8.2 `dotprod+i8mm+fp16` 编译（ARMv8-A 基线库保留兜底），并按平台动态选线程（骁龙 4 / 天玑 6；实测骁龙 6/8 线程更慢，天玑 6 线程比 4 线程快约 20–30%）。
  - 骁龙 4 线程热态：德 448ms、英 476ms、西 754ms、法约 0.62–0.75s（RTF ≈ 0.12–0.17），比初版快约 15–25%。
  - 天玑 6 线程热态：德 430ms、英 513ms、西 769ms、法 645ms（RTF ≈ 0.13–0.16），比初版快约 30–40%。
- **长语音体验（v1.8.0 起，v1.8.1 扩展到双引擎）**：SenseVoice-Small 与 Parakeet 均在录音期间按 5s+0.6s 静音或最长 10s 硬切分段，后台 worker 边录边识别并通过 `asrPartial` 实时在语音浮层/对讲面板显示已转写内容；停止后只补算尾段并合并（按 CJK/拉丁字符智能拼接空格）。RTF 总量不变但显著降低停止后的等待；SenseVoice 短句仍保持单次整句识别。
- 天玑两台 App 均已同步模型并验证 UI 路由：HyTrans 与 VoxTrans 的 SenseVoice/Parakeet 状态均为「已就绪」，自动路由 zh/en/ja → SenseVoice、fr/de → Parakeet。

### 4.3 OCR 图片翻译实测（v1.9.0，骁龙 8 Gen 3）
- 测试图：1000×560 PNG，6 行中英混排（“OCR Translation Test / Hello world… / 离线翻译功能测试 / 人工智能正在改变世界 / Please translate… / 第二行中文识别内容”）。
- 识别：HyTrans 与 VoxTrans 均输出 6 行，平均置信度 100%，OCR 耗时约 0.5s（首次含引擎加载约 1–3s；最长边 1600 自适应，4 线程以内）。
- 自动翻译：HyTrans（Hexagon NPU）1.18s（37.4 tok/s）；VoxTrans（CPU 0.6B）1.0s（按字统计）；源语言 `auto` 正确识别为中文并译为英文，历史写入 `mode:'ocr'`。
- 模式隔离：v1.9.1 调整后进入 OCR 页不再卸载 ASR（已加载的 SenseVoice/Parakeet 保持 `loaded=true`）；离开 OCR 页后 `getOcrStatus().loaded=false`，翻译引擎保持 ready。
- 导出：TXT（原文+译文）、MD（`# OCR 翻译` / `## 原文` / `## 译文`）、DOCX（`unzip -t` 通过，`[Content_Types].xml`、`_rels/.rels`、`word/document.xml` 可解析，原文与译文段落齐全；字数 1,325 字节）。
- 编辑后重新翻译：将原文改为「今天天气很好，我们去公园散步吧。」后点击翻译，HyTrans 0.6s 输出正确英文，历史记录新增 OCR 条目。
- 拍照与初始界面（v1.9.2）：修复前未选图时可见破图占位条，修复后 `#ocrPreviewWrap` 为 `display:none`、页面仅显示语言卡与选图/拍照卡；点击「拍照」成功调起系统相机（ZUI Camera），拍照确认后返回 App 完成 OCR（约 0.3s）并显示预览，临时 MediaStore 照片已删除（`content query` 无 `OCR_%` 记录、`Pictures/HyTrans` 为空）；取消拍照后 `ocrPicking=false`、进度隐藏、按钮恢复可用；空识别结果隐藏原文/译文卡并提示重试。

### 4.4 工程化与维护改进（v1.9.3）
- **版本单源**：新增 `version.properties`，Gradle、`build-and-sign.sh|ps1`、`verify-release.sh` 统一读取；关于页版本改由 `getDeviceInfo().versionName` 注入，移除 HTML/JS 硬编码版本；新增 `scripts/bump-version.sh`。
- **测试与 CI**：新增 JVM 单测 `AsrRoutingTest` / `OcrDocxWriterTest` / `AppLoggerTest`（`./gradlew test` 全部通过，HyTrans/VoxTrans 两个 flavor 均执行）；新增 `scripts/ci.sh`、`docs/github-actions-ci.yml`（GitHub Actions 模板：JS 语法 + test + lint + 双 flavor 构建）；新增 `scripts/smoke/run.js` 自动完成 `adb forward` 与 DevTools URL 解析，真机冒烟 `hymt ui|translate`、`vox ui` 均通过。
- **模块拆分**：Java 新增 `AsrRouting`（纯路由逻辑）、`OcrDocxWriter`（DOCX 生成）、`AppLogger`（轮转/崩溃日志）；前端 OCR 逻辑拆分为 `ocr.js`，`app.js` 行数由约 2908 降至约 2749；一次性 IO/下载/导入/OCR 任务统一到 `hytrans-io` 线程池并在销毁时关闭。
- **配置单一来源**：ASR 语言/路由移至 `assets/asr_routes.txt`，`AsrController` 读取并由 Bridge `getAsrRoutingConfig()` 注入 JS，消除 Java/JS 路由漂移。
- **边界加固**：历史记录新增单条/总量裁剪与 `QuotaExceededError` 降级；OCR/SenseVoice/Parakeet 模型下载与导入增加 SHA-256 校验；拍照临时照片启动时清理 24h 前残留；全局 `[hidden]{display:none!important}` 防止占位元素外露；全局崩溃日志 `files/crash.log` 纳入诊断信息。
- **安全/发布**：Manifest 改用 `network_security_config.xml`（仅 127.0.0.1/localhost 允许明文，移除全局 usesCleartextTraffic）；WebView 关闭 content 访问与 file-from-file；`release` buildType 启用 R8/资源压缩并支持环境变量注入正式签名（`assembleHymtRelease` 已验证可构建）。
- **构建可复现**：`build-ppocr-jni.sh` 固定 RapidOCRLite 提交 `3ee105a`；`build-and-sign.ps1` 补齐 JS 语法检查、SHA-256 输出与 `VERIFY_DOCS=1` 校验，与 bash 脚本行为对齐。
- **真机回归（骁龙 8 Gen 3）**：HyTrans 1.9.3 / VoxTrans 1.3.3 安装后页面加载正常（`ocr.js` 拆分、`asr_routes.txt` 动态配置生效，zh/en→SenseVoice、fr→Parakeet）；收紧网络配置后 HyTrans 翻译正常（0.4s / 34.4 tok/s），说明本机 127.0.0.1 回环未被拦截。

### 4.5 VoxTrans Parakeet QNN 落地与真机验证（v1.4.0，骁龙 8 Gen 3）
- **实现**：新增 `ParakeetQnnEngine.kt`（sherpa-onnx 2.0.2 QNN 预编译 JNI + `OfflineTransducerModelConfig`/`QnnConfig`，`provider=qnn`、`model_type=nemo_transducer`、`htpPerfMode=true`，>10s 音频按 10s 分块）；`ModelStore` 增加内部目录 `files/parakeet_qnn/`、ELF/大小校验、context 检测与支持判断（仅 voxnexus + Qualcomm SM8650/SM8635/SM7675 + 5 个 QNN 库存在）；`AsrController` 增加 QNN 优先加载、失败一次性回退 CPU、`onNotice` 提示与 `backend` 状态；`MainActivity` 新增 `importParakeetQnnModel()/deleteParakeetQnnModel()` 与 `getParakeetStatus()` QNN 字段，`asrResult` 携带 `backend`；前端设置页新增 QNN 行（导入/二次确认删除/状态/首次加载提示）并联动路由徽章、性能行与对讲标签。
- **性能（独占 HTP）**：热态 QNN 约 250 ms/10s 音频（RTF ≈ 0.025–0.039），CPU 约 0.13–0.15，提升约 3.5–4.3×；`0.wav`/`2.wav` 转写与 CPU 逐字一致；首次 context 生成约 12–28 秒，缓存后加载 1.7–2.4 秒。详见 `docs/experiments/PARAKET_QNN_BENCH.md`。
- **真机验收（骁龙 8 Gen 3）**：
  - 模型导入：通过 VoxTrans 页面按钮触发系统文档选择器，实际选择 `/sdcard/Download/` 的 `libdecoder.so`、`libencoder.so`、`libjoiner.so`、`tokens.txt` 并导入成功，内部 4 文件 SHA-256 与 `resources/models/parakeet_qnn/` 完全一致；状态 `qnnReady=true`、`qnnSize=624,308,803`、`qnnContextReady=false`，UI 显示「已就绪」与「首次加载约 30 秒」。
  - 引擎验证（移除测试桥前）：QNN 加载后识别 `0.wav` 输出与 CPU 一致，`backend:"qnn"`；生成的缓存约 588 MB encoder + 23 MB decoder + 6.2 MB joiner（约 617 MB）；`SenseVoice` 在替换 QNN 版 JNI 后仍正常（CPU）；删除 QNN 模型后 `qnnReady=false`、CPU `parakeetReady=true`，加载回退 `backend:"cpu"` 并输出正确文本。
  - 隔离与 UI：HyTrans 1.9.4 QNN 行 `hidden=true`、`qnnSupported=false`、`qnnReason="仅 VoxTrans 支持 QNN 加速"`，CPU Parakeet 与 Hexagon 翻译正常（0.44s / 35.3 tok/s）；VoxTrans 翻译正常（0.65s）。
  - 构建/发布：`scripts/build-and-sign.sh` 成功；两个 APK 通过 `zipalign -c -P 16 4`；`scripts/smoke/run.js hymt ui|translate`、`vox ui|translate` 全部通过；最终 APK 中无临时测试桥代码。
- **未落地项**：SenseVoice QNN 与 RapidOCRLite Vulkan 按确认暂不实现；HyTrans 保持原方案。

### 4.6 运行实测矩阵与防误设置（v1.9.5 / v1.4.1）
- 新增 [RUNTIME_TEST_MATRIX.md](RUNTIME_TEST_MATRIX.md)：统一记录正常路径、降级、故障与冲突场景的预期/实测/规避措施，以及采集缺口与后续计划。
- 本次补充实测发现：HyTrans Hexagon 引擎切到后台后 `libllama_server.so` 仍存活并占用 HTP（系统可用内存约 1.9 GB），此时在 VoxTrans 使用 QNN Parakeet 存在跨 App HTP 冲突风险；VoxTrans QNN 已就绪但未装 CPU GGUF 时旧 UI 仍显示「CPU 兜底」；QNN 缺少单个文件（如 tokens.txt）会正确判定未就绪并回退 CPU；取消 QNN 导入会发出「已取消选择」且状态不变。
- 防误设置/防冲突加固：QNN 详情固定提示「勿与 HyTrans Hexagon 同用」；无 CPU 兜底时徽章显示「已就绪·无兜底」并在详情/引擎说明中警告；首次 QNN 加载提示停止 HyTrans Hexagon；QNN 导入前预检内部存储空间（模型体积 + 650 MB 首次缓存余量，已有 context 时 16 MB 余量）；`getDiagnostics()` 补充 QNN/OCR 状态字段。
- 真机回归（骁龙 8 Gen 3，1.9.5/1.4.1）：HyTrans QNN 行保持隐藏、Hexagon 翻译 0.34s / 34.4 tok/s；VoxTrans 翻译 0.82s、QNN 就绪状态与提示正确、无 CPU 兜底警告验证通过（测试后已恢复模型文件）；`hymt/vox ui` 与 `translate` 冒烟通过；`ci.sh`、`verify-release.sh` 通过。

### 4.7 基础模型内置与跨 App HTP 互斥（v1.9.6 / v1.4.2，历史方案；v1.9.9 起改为模型包）
- **内置范围**：Gradle `syncBundledModels` 在构建时从 `resources/models/` 生成 APK assets：两版本共享 `assets/bundled/sensevoice/{model.int8.onnx,tokens.txt}` 与 `assets/bundled/ocr/{det,rec,dict,cls}`；仅 voxnexus flavor 追加 `assets/bundled/voxnexus/VoxNexus-MT-0.6B-Q4_0.gguf`。构建 APK：HyTrans 365,576,777 B（约 349 MiB）、VoxTrans 775,319,706 B（约 740 MiB），模型以不压缩方式打包。
- **首次启动释放**：`BundledModels.syncAll()` 在后台复制缺失或无效文件（临时 `.part` 原子改名），已有有效文件不覆盖，避免覆盖用户手动导入的模型；复制完成后通过 `bundledModelsReady` 事件刷新模型列表并自动选中/启动内置 VoxNexus；`getDeviceInfo().models[*].bundled=true` 标记内置模型，UI 隐藏删除按钮，`deleteModel()` 拒绝删除内置模型。
- **实测验证（骁龙 8 Gen 3）**：
  - 模拟首次启动（移走 VoxTrans 的 VoxNexus、SenseVoice、OCR det 文件后启动）：App 自动重新释放 3 个文件，SHA-256 与 `resources/models/` 完全一致；模型列表 `bundled=true`、引擎 `ready`、ASR/OCR 就绪，翻译正常（0.71s）。
  - HyTrans 移走 SenseVoice 模型与 OCR det 后启动：自动释放且 SHA-256 一致，ASR/OCR 就绪；HY-MT3 继续从手动导入的模型列表加载，Hexagon 翻译正常（0.40s / 35.9 tok/s）。
  - `deleteModel()` 对内置 VoxNexus 无效（文件保留）；VoxTrans 翻译 0.13–0.71s；`hymt/vox ui|translate` 冒烟通过。
- **跨 App HTP 互斥修复**：新增广播协议——VoxTrans 加载 QNN 前发送 `com.hytrans.app.action.STOP_ENGINE`（请求停止 HyTrans Hexagon 引擎，等待约 350 ms）；HyTrans 启动 Hexagon 前发送 `com.hytrans.vox.action.RELEASE_QNN`（请求释放 VoxTrans QNN 实例）。实测广播停止 HyTrans Hexagon 后 server 立即变为 `stopped`、系统可用内存回到约 3.57 GB；VoxTrans 收到释放广播无异常。QNN 详情/首次加载仍保留冲突提示作为兜底说明。

### 4.8 最终代码审计与打包（v1.9.7 / v1.4.3）
- **修复 1：跨 App 停止广播的 loading 竞态**：`STOP_ENGINE` 到达时若 HyTrans 正处于 `loading`（例如 Hexagon 启动线程等待 350 ms），旧实现未递增 `serverGen` 直接 `stopServerInternal()`，启动线程可能继续拉起 `libllama_server.so`。现广播处理先 `serverGen.incrementAndGet()` 再停止并 `emitStatus()`，启动线程在启动进程前检查 `gen != serverGen.get()` 直接退出；实测 loading 阶段广播后 server 保持 `stopped`、无 `libllama_server.so` 进程、可用内存约 3.7 GB。
- **修复 2：Gradle 内置模型同步任务误判 UP-TO-DATE**：`syncBundledModels` 增加 `outputs.upToDateWhen { false }`，避免无 `resources/models/` 的 CI 构建后补模型时被跳过；每次构建检查并增量复制（本次日志 `bundled models staged (0 copied)`）。
- **审计结论**：模型释放、QNN 导入/删除/回退、广播互斥、内置模型保护、前端状态刷新路径复核无新增阻塞问题；`ci.sh`、`verify-release.sh`、`hymt/vox ui|translate` 冒烟全部通过。
- 最终产物：`dist/HyTrans-1.9.7-debug.apk`（`8a47025524a4a7782e0718db21b5dddddadc1235a3f6b809e6a8e1d9798e1015`，365,576,777 B）、`dist/VoxTrans-1.4.3-debug.apk`（`da5c5a38b0ed37be374a567a0d5831769c15409bd100cce3a545d02525e5c144`，775,319,706 B），均通过 16 KB 对齐与内置 assets 校验并安装到骁龙验证机。

### 4.9 单 App 稳定性收敛（v1.9.8 / v1.4.4）
- **主场景定位**：用户通常只安装/使用其中一个 App，因此把“单 App 独立稳定运行”作为第一优先级；跨 App HTP 互斥降级为两个 App 同时安装时的附加保护。
- **消除单 App 额外开销**：`ModelStore.requestStopHyTransEngine()/requestReleaseVoxQnn()` 先检查对端包是否已安装，未安装时不发广播、不等待 350 ms；仅安装单个 App 时启动/识别不引入跨 App 延迟。
- **内置模型释放存储预检**：`BundledModels.syncAll()` 释放前按缺失内置资产总大小检查内部可用空间（预留 32 MB 余量）；不足时跳过复制并返回明确错误，`bundledModelsReady.error` 驱动模型空列表显示「内置模型释放失败：…（可清理存储后重试或手动导入）」，避免写满存储或留下半成品；`getDiagnostics()` 增加 `bundledSynced/bundledError`。
- **回归（骁龙 8 Gen 3）**：`hymt/vox ui|translate` 冒烟通过（HyTrans 0.45s / 34.2 tok/s，VoxTrans 1.05s）；内置模型/SenseVoice/OCR 状态正常；`ci.sh`、`verify-release.sh` 通过。

### 4.10 离线完整模型包方案最终落地（v1.9.9 / v1.4.5）
- **交付形态**：APK 不再内置模型（HyTrans 94,416,954 B ≈ 90 MiB；VoxTrans 141,307,435 B ≈ 135 MiB）；离线模型包仅保留两个 App 各自一个完整包：
  - `resources/packs/HyTrans-FullPack-1.0.0.zip`（2,105,234,151 B）：Hy-MT3 + SenseVoice + PP-OCRv6 small + Parakeet CPU。
  - `resources/packs/VoxTrans-FullPack-1.0.0.zip`（1,743,962,645 B）：VoxNexus + SenseVoice + PP-OCRv6 small + Parakeet CPU + Parakeet QNN 4 文件（QNN 文件在 manifest 带 `deviceConstraints`：Qualcomm + SM8650/SM8635/SM7675 + HTP v75；不匹配设备跳过且不占内部存储）。
- **App 导入实现**：设置 → 模型 →「导入模型包」(`Android.importModelPack()`) → SAF 选择 zip；流式读取 `manifest.json`（首条目），校验 schema/App 变体/设备约束/路径安全（防 Zip Slip）/可用空间（安装体积 + QNN context 余量 + 32 MB），逐个条目边解压边计算 size/SHA-256，写入目标目录 `.packpart`；全部通过后原子替换，清理旧 QNN context，重置 ASR/OCR 引擎并刷新模型/ASR/OCR/引擎状态；失败清理临时文件且不覆盖旧模型。支持取消/错误提示与进度显示（复用 `modelImportProgress`）。
- **真机验收（骁龙 8 Gen 3，Android 16）**：
  - VoxTrans 通过系统文档选择器选择 `/sdcard/Download/HyTrans-Packs/VoxTrans-FullPack-1.0.0.zip` 导入成功：`modelPackImported`，`skipped=0`（QNN 4 文件装入内部 `files/parakeet_qnn/`），模型/ASR/OCR 就绪；VoxNexus/Parakeet CPU 文件 SHA-256 与 `resources/packs` 一致；翻译冒烟通过（0.52–0.86s）。
  - HyTrans 同法导入 `HyTrans-FullPack-1.0.0.zip` 成功：Hy-MT3/Parakeet CPU SHA-256 一致，模型列表/ASR/OCR 就绪；Hexagon 翻译冒烟通过（0.29s / 37.9 tok/s）。
  - `hymt/vox ui|translate` 冒烟通过；`ci.sh`、`verify-release.sh`（检查 APK 不含 `assets/bundled/`、index 仅两个 FullPack）通过；天玑真机已复测：VoxTrans-FullPack 导入 `skipped=4`（QNN 文件全部跳过）、QNN 行隐藏、CPU 翻译 0.75s；HyTrans-FullPack 导入成功、CPU 翻译 0.53s / 27.4 tok/s，两版本 `ui|translate` 通过。
- 模型包与构建：`scripts/build-model-packs.py` 可重复生成两个 FullPack、`index.json`、`manifests/*.json`、`SHA256SUMS`；`resources/packs/README.md` 记录格式、目录映射与后续在线下载复用方式。

### 4.11 对讲翻译回归复盘与最终修复（v1.9.10/v1.4.6 → v1.9.11/v1.4.7）
- **现象**：对讲模式中对方（B 侧，英语）说话后，HyTrans 侧的 A 侧没有翻译成中文。
- **根因**：对讲调用 `translateIntercomTurn()` 只向 `translateText()` 传了 `srcCode/tgtCode`；HyTrans 分支的 `translateText()` 实际执行 `streamChat(opts.prompt || buildPrompt(text), opts)`，`buildPrompt()` 只读取主界面全局 `settings.target`，完全忽略 `tgtCode`；对讲专用 `buildIntercomPrompt()` 在代码中定义但从未被调用。VoxTrans 分支 `voxTranslateText()` 使用了 `srcCode/tgtCode`，因此一直正常。
- **为什么“之前正常、后来出问题”**：在现有 Git 历史中该缺陷从基线快照 就已存在（`buildIntercomPrompt` 未被调用）。它是否显现取决于主界面全局目标语言：当主界面目标恰好是中文时，`buildPrompt` 也会把英语翻成中文，看起来正常；主界面默认目标为英文时就会把“英语→中文”按“翻译成英文”处理，表现为不翻译。也就是说这是历史潜伏缺陷在默认设置/实际使用路径下暴露，并非模型包/QNN 迭代改坏；但它确实说明此前缺少对讲“非默认目标语言”的自动化回归。
- **彻底修复**：
  1. 对讲 `translateIntercomTurn()` 显式传入 `prompt: buildIntercomPrompt(text, srcCode, dstCode)`（保留口语化提示词与术语表风格）。
  2. 统一入口层面修复根因：`buildPrompt(text, targetCode)` 支持目标语言覆盖，`translateText()` 的 HyTrans 分支改为 `buildPrompt(text, opts.tgtCode)`，以后任何带 `tgtCode` 的调用方都不会再被全局目标带偏；VoxTrans 分支原本即遵守 `srcCode/tgtCode`。
  3. 排查全部调用点：文本翻译（全局 target）、文档翻译（全局 target）、OCR（src/tgt 与全局同步且透传 `tgtCode`）、对讲（专用 prompt + `tgtCode`）、VoxTrans（`voxTranslateText` 使用 `src/tgt`）均确认一致。
  4. 体验顺带修复：对讲 ASR 性能记录补充 `backend`（QNN/CPU 显示）；模型包取消导入提示改为「已取消导入模型包」而非失败。
- **自动化回归**：新增 `scripts/smoke/check_intercom.js` 与 `run.js <hymt|vox> intercom`，故意把主界面 `settings.target` 设为英文，模拟 B 侧英语 ASR 结果，验证 A 侧输出包含中文且不等于原文、状态为「已翻译 → 简体中文」。
- **真机结果（骁龙 8 Gen 3）**：HyTrans：`Hello, how are you today?` → `嗨，你今天怎么样？`（sidebar 已翻译 → 简体中文）；VoxTrans：`Hello, how are you today?` → `你好,你今天过得怎么样?`；两个 `intercom` 冒烟通过；此前也已在 1.9.10 上验证过该路径。APK/模型包功能与 Dimensity 验收保持通过。

### 4.12 天玑 TTS 朗读误报修复（v1.9.12 / v1.4.8）
- **现象**：天玑（REDMI K80 Ultra / MT6991 / Android 17，小米语音引擎 `com.xiaomi.mibrain.speech` 1.6.5）朗读时出现「系统语音不支持该语言」提示。
- **代码追溯**：TTS 相关代码在 Git 基线 与本版本之间的各次提交中没有被修改；问题来自语言判定过于脆弱：`speakNow()` 直接把 `Locale.forLanguageTag(tts)` 交给 `setLanguage()`，当请求 `zh-TW`（LANGUAGES 的繁体中文）或 `yue`（映射 `zh-HK`）时引擎返回 `LANG_NOT_SUPPORTED(-2)`，旧逻辑随即提示不支持；同时把 `LANG_MISSING_DATA(-1)` 与 `LANG_NOT_SUPPORTED(-2)` 合并处理，容易在引擎实际能读中文/英语时显示“不支持”。并非近期模型包/QNN 改动修改了 TTS 代码，但旧实现确实存在地区变体与提示不准确的问题。
- **真机定位（天玑）**：`zh-CN`、`en-US`、`en-GB` 返回 `setLanguage=0` 可正常 onStart/onDone；`zh-TW`、`zh-HK` 返回 `-2`；`fr-FR`、`de-DE`、`es-ES`、`ja-JP`、`ko-KR` 返回 `-2`（小米默认语音引擎不支持这些语音包）。
- **修复**：
  - `ttsLocaleCandidates()` 增加同语系回退：`zh-TW/zh-HK/yue → zh-CN/zh`，`en-GB → en-US/en`，其他语言尝试 `Locale(language)`；最后才回退系统默认 locale。
  - 区分 `LANG_MISSING_DATA`（提示缺少语音数据）与 `LANG_NOT_SUPPORTED`（提示未安装该语言语音包，已用默认语音）；同语系回退静默处理（如繁中/粤语用普通话语音），不再误报“不支持”。
  - 日志输出 requested/chosen/engine；`getDiagnostics()` 追加 `ttsReady/ttsInitFailed/ttsEngine/ttsLocale`，便于现场定位。
- **真机回归（天玑）**：HyTrans 1.9.12 与 VoxTrans 1.4.8 均验证：`zh-CN`/`en-US`/`en-GB` 直接成功；`zh-TW`/`zh-HK`/`yue` 静默回退 `zh-CN` 并正常朗读；`fr/de` 回退默认中文并提示「系统未安装该语言语音包，已用默认语音朗读」；`getDiagnostics()` 显示 `ttsReady=true ttsInitFailed=false ttsEngine=com.xiaomi.mibrain.speech ttsLocale=zh-CN`。

### 4.13 骁龙联想 TTS 云端依赖与引擎自动回退（v1.9.13 / v1.4.9）
- **定位**：骁龙验证机（Lenovo TB710FU）系统默认 TTS 为 `com.lenovo.menu_assistant.hd`（LenovoTTS）。其日志在离线时出现 `LenovoTTS: onSynthesizeText` → `LenovoTTS: network is not available` → 立即 `onDone`（无音频），且离线时 `setLanguage` 全部返回不可用；联网后可走云端合成并正常播放（日志显示 `TextToSpeechImpl: responseCode: 200`）。即骁龙默认联想 TTS 是**联网云端语音**，不是 App 自身 TTS 代码回归。
- **处理**：
  - 保留 TTS 语言同语系回退（zh-TW/zh-HK/yue → zh-CN、en-GB → en-US），且语言回退静默执行，不再弹“缺少数据/未安装语音包”等提示（按反馈移除离线/回退提醒）。
  - 当当前 TTS 引擎无法设置目标语言时，自动枚举 `TextToSpeech.getEngines()` 并尝试设备上其他已安装引擎（如 `dev.davidv.translator`，受系统后台策略限制可能不可绑定时自动跳过），成功则切换到可用引擎并朗读；所有引擎均不可用时才提示「无法朗读：当前没有可用的系统语音引擎」。
  - 保留 `getDiagnostics()` 的 `ttsReady/ttsInitFailed/ttsEngine/ttsLocale` 便于现场确认默认引擎。
- **验证（骁龙/天玑）**：骁龙联网状态 1.9.13 `zh-CN` 正常 onStart/onDone（`com.lenovo.menu_assistant.hd`）；离线状态自动尝试其他引擎后回退提示；天玑 1.9.13/1.4.9 小米离线引擎 `zh-CN/en-US/en-GB` 直接成功、`zh-TW/zh-HK/yue` 静默回退 `zh-CN`；两设备 APK 均已安装。

### 4.14 标签页合并与模型包入口优化（v1.9.15 / v1.4.11）
- **底部导航合并**：移除独立「OCR」底部入口，将「文档」与「OCR」合并为「文档/OCR」（底部导航 7→6 项）；页内新增「文档翻译 / 图片 OCR」分段切换（`#docSubTabs` / `#docPane` / `#ocrPane`）。保留 `switchTab('ocr')` 兼容映射；切换离开 OCR 分段或退出页面时释放 OCR 引擎，仍保留已加载 ASR 模型；文档选择完成后自动切回「文档翻译」。
- **模型包入口独立**：设置页顶部新增独立「离线模型包」卡片与全宽主按钮「导入离线模型包」（`#btnImportModelPack`），明确 FullPack 一次安装翻译/语音/OCR 模型；「模型」卡只保留次要按钮「导入 GGUF（备用）」（`#btnImportModel`），空模型列表文案同步指向顶部入口。
- **验证**：`node --check` 通过；Headless Chrome 390×844 页面级测试通过（底部 6 项、`文档/OCR` 入口、两个子页切换、`isOcrViewActive()`、独立模型包卡片与 GGUF 备份按钮）；`./gradlew test`、双 flavor debug 构建与签名、`zipalign -c -P 16 4`、`scripts/verify-release.sh` 通过。真机本次未连接。
- 产物：`dist/HyTrans-1.9.15-debug.apk`（SHA-256 `27159a77b15d764b766cd31af3d39706b4e819b6d96eb67eebd4674a01ea9062`，94,416,954 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.11-debug.apk`（SHA-256 `9582d17c35fc2db5a29230da6c09e1fb78c1c59cb2df730180d48bd6156405e1`，141,307,435 字节 ≈ 135 MiB）。

### 4.15 MITNC-1.0 许可证与开源大模型生成说明（v1.9.16 / v1.4.12）
- **许可证更新**：根目录 `LICENSE` 从 MIT License 替换为官方 **MITNC-1.0（MIT + NO CLAUDE License，SPDX：`LicenseRef-MITNC-1.0`）** 文本并保留版权人“略懂的大龙猫”；在除 Anthropic 及其关联方、员工/代理、爬虫/训练/评测管线与 Claude 等产品外的范围内保持 MIT 式授权。README 第 9 节与 `THIRD_PARTY_NOTICES.md` 同步说明其为 source-available 许可、非 OSI 开源许可；第三方组件仍按各自上游许可执行。
- **生成说明与 App 内展示**：README 底部新增强调说明“本项目代码与说明文档使用开源大模型辅助生成”；App 内许可弹窗标题改为“许可与开源说明”，新增原创代码 MITNC-1.0 声明与开源大模型辅助生成说明。
- **验证**：`node --check`、`./gradlew test`、双 flavor debug 构建与签名、`zipalign -c -P 16 4`、`scripts/verify-release.sh` 通过；真机本次未连接。
- 产物：`dist/HyTrans-1.9.16-debug.apk`（SHA-256 `c18badbfc84c805b67185cd3eb854008fcf3a77171df4c002a21136d380583ff`，94,416,954 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.12-debug.apk`（SHA-256 `21e183fd8b21856e59af4e09ee811ab830ed488b9b68b36a1f709493d1c063f6`，141,307,435 字节 ≈ 135 MiB）。

### 4.16 质量加固与局域网翻译服务（v1.9.19 / v1.4.15 → v1.10.0 / v1.5.0）
- 修复 `MainActivity` 注解误置导致的 lint error；`scripts/ci.sh` 纳入 lint 与双 flavor release 构建，CI 模板同步。
- 对讲取消后通过 `voiceEpoch` + JS phase 双重守卫丢弃迟到 ASR 结果，避免误翻译/自动朗读。
- `OcrDocxWriter` 按 OOXML `CT_RPr` 顺序输出 `rFonts → b → sz`，避免 Word 打开异常。
- WebView 仅允许 `file:///android_asset/www/` 页面导航，http/https 交外部浏览器，其余 scheme 拦截；关闭混合内容放宽与文件访问。
- 抽取 `TransferIO/HttpDownloader/DocxReader/ModelPackPlan/ModelPackCommitter`，统一下载/复制/文档解析/manifest 校验；模型包落盘改为备份+失败回滚。
- `verify-release.sh` 增加 apksigner 签名校验、模型包 SHA256SUMS 校验与文档版本头校验（`scripts/check-doc-versions.sh`）。
- 局域网翻译服务：设置页单开关同时开启 WebUI 与 API，前台服务常驻；新增 `EngineHost`/`LanServerService`/`LanGateway`/`GatewayCore`/`MiniHttpServer` 等，详见 `docs/LAN_SERVER_DESIGN.md`、`docs/LAN_SERVER_API.md`。
- 产物：`dist/HyTrans-1.10.0-debug.apk`（SHA-256 `167366c8bd46610d2b5c63550eb4a23b1a98acd054c46cc2576afbcc60d8d308`，94,548,240 字节 ≈ 90 MiB）、`dist/VoxTrans-1.5.0-debug.apk`（SHA-256 `262ccbe28db12b40da92bebee952eae311bc71ba56c69facf063915c62100f84`，141,438,721 字节 ≈ 135 MiB）。

### 4.19 局域网翻译服务改为免鉴权直连（v1.10.0 / v1.5.0 重建）
- **背景**：局域网服务仅偶尔开启，原 Token/配对码会让 WebUI 输入与 API 调用变得繁琐，改为**免鉴权直连**：开关打开后同一 Wi-Fi/热点内可直接访问 WebUI 与 API。
- **服务端**：`LanGateway` 移除 `authorized()` 校验与 401；`LanConfig` 移除配对码/Token 逻辑并清理旧键；`LanServerService` 状态 JSON 去掉 `token`/`pairCode`；`MainActivity` 移除 `regenerateLanToken`/`setLanPairCode`；`Authorization`/`X-API-Key` 头被忽略以兼容 OpenAI SDK。
- **界面**：设置页卡片移除 Token/配对码行，保留 WebUI/API 地址、示例 curl（无 Authorization）、端口与空闲自动停止；WebUI 移除登录卡与 401 流程，直接加载 `/v1/models`，失败时提示确认服务已开启。风险提示与首次开启确认保留（HTTP 明文、仅可信局域网、公共 Wi-Fi 勿开启）。
- **验证**：`ci.sh`、`build-and-sign.sh`、`verify-release.sh` 通过；骁龙 TB710FU 与天玑 25060RK16C 均完成安装与 APK 文件推送，真机 `hymt/vox server` 冒烟 4 组全部通过（`hymt server` 23/23、`vox server` 24/24：免鉴权 200、WebUI 无登录页、流式/chat/后台保持/停止拒连）。
- 产物：`dist/HyTrans-1.10.0-debug.apk`（SHA-256 `167366c8bd46610d2b5c63550eb4a23b1a98acd054c46cc2576afbcc60d8d308`，94,548,240 字节 ≈ 90 MiB）、`dist/VoxTrans-1.5.0-debug.apk`（SHA-256 `262ccbe28db12b40da92bebee952eae311bc71ba56c69facf063915c62100f84`，141,438,721 字节 ≈ 135 MiB）。双版本 `server/translate/ui/runtime` 冒烟与设置页开关交互已在 Lenovo TB710FU（Android 17）真机通过。

### 4.17 文档、代码注释与界面文案优化（v1.10.0 / v1.5.0 重建）
- **文档**：重写 `README.md`（两版本对照、功能、构建与安装、离线模型包、工程结构、开发规范、能力对比、文档地图、合规）与 `docs/ARCHITECTURE.md`（总体结构与文件职责、翻译/ASR/OCR/TTS 链路、Bridge 与原生事件表、模型包安装、局域网服务、权限、自测清单）；`THIRD_PARTY_NOTICES.md`、`docs/OPEN_SOURCE_REVIEW.md` 同步弹窗结构与署名位置。
- **代码注释**：`MainActivity.java` 补类级职责说明、分区标题及生命周期/ASR/OCR/Bridge/模型包/LAN 方法注释；`app.js` 补各功能函数、对讲状态机、`onNativeEvent` 字段、ASR 路由与启动顺序说明；`serverweb/app.js` 补 Token/SSE 协议说明并简化请求体构造。
- **界面**：关于卡片只保留标题、版本、作者、内存与「开源鸣谢 / 复制诊断信息」；开源鸣谢弹窗左对齐、固定标题栏 + 独立滚动区、组件三组卡片化、版本专属条目带 `HyTrans` / `VoxTrans` 标签，VoxNexus 署名与许可名称在 VoxNexus-MT-0.6B 条目内；OCR 保存按钮文案改为「保存 TXT / 保存 MD / 保存 DOCX」。
- **验证**：`node --check`、`scripts/ci.sh`、`scripts/build-and-sign.sh`、`scripts/verify-release.sh` 通过；随后真机 TB710FU 完成 `hymt/vox` × `ui|translate` 冒烟与关于页/鸣谢弹窗截图核对。

### 4.18 关于卡片与开源鸣谢职责重划（v1.10.0 / v1.5.0 重建）
- **关于卡片**：展示软件名称（关于 HyTrans / 关于 VoxTrans）、版本号、作者「略懂的大龙猫」、开源地址 `https://github.com/94486/HyTrans`（可点击打开）、开源协议 `MITNC-1.0（MIT + NO CLAUDE License）`、内存与「开源鸣谢 / 复制诊断信息」入口；不再承载任何第三方许可内容。
- **开源鸣谢弹窗**：标题改为「开源鸣谢」，去掉顶部 MITNC 卡片与来源/义务说明，按「翻译模型 / 语音与 OCR 模型 / 推理引擎与原生库」三组、每条只列**模块名称与许可协议**；通过 `[data-only="hymt|voxnexus"]` 按当前版本过滤，只显示该版本实际引入的模块（HyTrans 不显示 VoxNexus/QNN，VoxTrans 不显示 Hy-MT3/KleidiAI/OpenSSL）。VoxNexus-MT-0.6B 条目保留 `Powered by VoxNexus` 署名（许可 §5.2），FunASR/CC-BY-4.0 等署名由随 FullPack 的 `LICENSE`/`NOTICE` 与 `THIRD_PARTY_NOTICES.md` 承载。
- **文档同步**：`THIRD_PARTY_NOTICES.md`、`docs/OPEN_SOURCE_REVIEW.md`、`docs/ARCHITECTURE.md`、`README.md`、`docs/CHANGELOG.md` 同步展示职责与合规落地方式。
- 产物：`dist/HyTrans-1.10.0-debug.apk`（SHA-256 `167366c8bd46610d2b5c63550eb4a23b1a98acd054c46cc2576afbcc60d8d308`，94,548,240 字节 ≈ 90 MiB）、`dist/VoxTrans-1.5.0-debug.apk`（SHA-256 `262ccbe28db12b40da92bebee952eae311bc71ba56c69facf063915c62100f84`，141,438,721 字节 ≈ 135 MiB）。

## 5. 部署与模型目录注意事项

- **模型不随 APK 打包**，推荐通过 App 设置页顶部「导入离线模型包」一次安装；也可放在 App 外部私有目录 `Android/data/<包名>/files/models/` 或通过「导入 GGUF（备用）」单个导入。
  - HyTrans：`/sdcard/Android/data/com.hytrans.app/files/models/`
  - VoxTrans：`/sdcard/Android/data/com.hytrans.vox/files/models/`
- **Android 15/16 FUSE 注意**：首次安装 App 后应先启动一次，让 App 自己创建 `files/models` 目录；若先用 adb shell 手动 `mkdir` 创建同名目录，部分设备上 App 可能列举不到其中文件（重启/重建目录后恢复）。推荐直接通过 App 导入，或先启动 App 再用 `adb push` 推入 App 创建的目录。
- SenseVoice 模型路径：`/sdcard/Android/data/<包名>/files/asr/{model.int8.onnx,tokens.txt}`；HyTrans 与 VoxTrans 各自独立目录，需分别导入。
- Parakeet 模型路径：`/sdcard/Android/data/<包名>/files/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf`；也可在设置页点击「下载外语模型」（hf-mirror）或「导入 GGUF」。
- Parakeet QNN 模型（仅 VoxTrans，骁龙 HTP v75）：`resources/models/parakeet_qnn/`（可由 `scripts/fetch-parakeet-qnn-model.sh` 获取）；将 4 个文件推到 `/sdcard/Download/` 后在 VoxTrans 设置页「Parakeet QNN → 导入 QNN」多选导入，文件会复制到内部 `files/parakeet_qnn/`；首次加载生成约 617 MB context 缓存，总计约 1.2 GB 内部存储。
- OCR 模型路径：`/sdcard/Android/data/<包名>/files/ocr/`，需要 `PP-OCRv6_det_small.onnx`、`PP-OCRv6_rec_small.onnx`、`ppocrv6_dict.txt`（可选 `ch_ppocr_mobile_v2.0_cls_mobile.onnx`）；也可在设置页「OCR 模型」点击下载（ModelScope，约 30 MB）或多选导入。
- 当前 APK 使用 debug 签名，仅用于内部安装测试；对外发布需另建 release keystore。

## 6. 已知限制
- VoxTrans：33 种语言、无术语表/风格、VoxNexus 许可有商业使用与再分发限制；不含 Hexagon NPU 后端。
- HyTrans：天玑平台无可用开放 NPU/GPU 加速路径，使用 KleidiAI CPU；骁龙 8 Elite/8 Elite Gen 5 的 HTP v79/v81 库已打包但未在对应真机验收。
- 系统 TTS 依赖设备自带引擎，当前测试机以中/英为主，其他语种可能回退默认语音。
- 文档翻译与长文本在低内存设备上并发加载大模型时可能触发系统回收（建议一次只加载一个翻译引擎）。
- OCR 为 CPU 推理且按检测框顺序拼接文本，不提供版面分析/表格还原；超长或低清图片先缩放到最长边 ≤1600 再识别，必要时可识别后手动编辑原文再翻译。
- VoxTrans Parakeet QNN：仅骁龙 SM8650/SM8635/SM7675（HTP v75）+ 已打包 QNN v75 运行库，其他平台（含天玑及 HTP v79/v81 等）继续 CPU 兜底；首次加载需约 12–28 秒生成 NPU 缓存且占用约 1.2 GB 内部存储；QNN 固定 10 秒输入窗口，长语音依赖现有 10 秒分块流式；QNN 库再分发需遵守 Qualcomm 许可；SenseVoice QNN、RapidOCRLite Vulkan 暂未实现，HyTrans 不启用 QNN。
- 模型包：APK 不再内置模型（约 90/135 MiB），首次使用需导入对应 FullPack（约 2.11 GB / 1.74 GB）；QNN 首次加载仍需 12–28 秒生成约 617 MB 缓存（仅首次）；模型包后续可扩展在线下载复用同一安装器。
