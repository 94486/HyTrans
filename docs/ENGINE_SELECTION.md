# 模型与引擎选型依据（供对比、验证与迭代）

> 对应版本：HyTrans **1.9.8**（versionCode 29） / VoxTrans **1.4.4**（versionCode 19）
> 更新日期：2026-12-17
> 相关文档：[DEVELOPMENT_LOGIC.md](DEVELOPMENT_LOGIC.md)、[FINAL_REPORT.md](FINAL_REPORT.md)、[ARCHITECTURE.md](ARCHITECTURE.md)、[RUNTIME_TEST_MATRIX.md](RUNTIME_TEST_MATRIX.md)、[NATIVE_LIBS.md](NATIVE_LIBS.md)、[NPU_QNN.md](NPU_QNN.md)、[experiments/PARAKET_QNN_BENCH.md](experiments/PARAKET_QNN_BENCH.md)

本文记录“为什么选这个模型 / 引擎 / 硬件后端”，以及当时的实测数据、否决方案和重新评估条件。后续替换模型、升级推理引擎或新增硬件加速路径前，先读本文并更新第 6 节的验证记录与第 5 节的结论。

---

## 1. 选型原则与约束

### 1.1 产品约束
- **完全离线**：所有推理在本机完成，不依赖云端；唯一联网是用户主动点击的模型下载。
- **双应用定位**：
  - **HyTrans（`com.hytrans.app`）**：质量优先，Hy-MT3-1.8B，完整功能（78 语种、术语表、翻译风格、文档、对讲）。
  - **VoxTrans（`com.hytrans.vox`）**：轻量快速备选，VoxNexus-MT-0.6B，33 语种，可与 HyTrans 并存安装。
- **可维护**：一套 Kotlin/Java + WebView 代码，通过 flavor 与运行时能力探测区分版本；新能力必须有自动回退和清晰状态提示。
- **硬件现实**：主要验证设备为骁龙 8 Gen 3（SM8650Q / Hexagon HTP v75 / 7.6 GB RAM，Android 16）与天玑 9400+（MT6991，Android 17）；不能假设所有 Android 设备都有 NPU。

### 1.2 决策顺序
1. **能力与质量**：语言覆盖、转写/翻译准确度是否满足场景；
2. **可落地性**：Android 上是否有稳定的预编译运行时/JNI/CLI，是否支持离线打包与 16 KB 对齐；
3. **实测性能**：同设备同输入对比 RTF / tok/s / 端到端延迟；
4. **资源成本**：模型体积、APK 体积增量、运行时内存、首次加载/缓存编译时间、耗电发热；
5. **许可证与分发**：是否允许随 App/资源包分发，是否有署名或商业限制；
6. **失败兜底与维护成本**：是否有成熟回退路径，升级/排障是否可控。

### 1.3 量化门槛（经验值）
- 语音识别当前 **RTF > 0.12** 时，硬件加速价值显著（例如 Parakeet CPU RTF 0.13–0.15 → QNN 0.025–0.039）。
- 语音识别 **RTF ≤ 0.03** 时，继续换硬件收益有限，优先看功耗/线程占用（例如 SenseVoice CPU RTF 0.02–0.03，因此 SenseVoice QNN 暂缓）。
- 加速后**识别文本必须与 CPU 基线一致**（抽查样本逐字对比），否则不算有效提升。
- 新增后端必须保留 **CPU 自动兜底**，且首次加载/内存/存储成本在 UI 中可见。

---

## 2. 模型选型矩阵

### 2.1 翻译模型

| 模型 | 体积 | 使用方 | 语言/特性 | 选型理由 | 对比与落选 |
|---|---:|---|---|---|---|
| **Hy-MT3-1.8B Q4_K_M** | 1286 MB | HyTrans 默认 | 78 语种，术语表/风格，Apache-2.0（据官方仓库） | 质量与语种覆盖最好；Q4_K_M 在骁龙 Hexagon 上达 36.3 tok/s，天玑 KleidiAI CPU 20–22 tok/s，速度可接受 | 可选 Huihui 1.8B abliterated 仅作无限制版候选，体积 1081 MB，不默认替换 |
| **VoxNexus-MT-0.6B Q4_0** | 346 MB | VoxTrans | 33 语种（T5Gemma2） | 0.6B 体量小、CPU 内部分码 180–195 tok/s（骁龙）/107–111 tok/s（天玑），端到端比 HyTrans 快约 2.6–4.9×；无需 NPU | 许可为 VoxNexus MT Community License 1.0 + Gemma Terms（非商业/评估免费，商业需满足条件）；语言与风格功能少于 HyTrans |
| Huihui-HY-MT1.5-1.8B-abliterated Q4_K_M | 1081 MB | 可选资源 | 基于 HY-MT1.5 | 仅作为可选本地候选，不改变默认模型 | 以模型上游许可为准，未做系统性质量对比 |

**翻译模型结论**：不追求“单一大模型通吃”。HyTrans 用 1.8B 保质量，VoxTrans 用 0.6B 保速度与低内存；两者并存安装，按需求选择。

### 2.2 语音识别模型

| 模型 | 体积 | 语种 | 当前引擎 | 选型理由 | 对比与落选 |
|---|---:|---|---|---|---|
| **SenseVoice-Small int8** | 228 MB | 中/英/日/韩/粤 | sherpa-onnx 2.0.2 CPU 4 线程 | RTF 0.02–0.03，加载快（约 1.4s），中英日韩粤稳定，作为默认 ASR | 相比 Qwen3-ASR 0.6B 快约 10–18×，因此 Qwen3-ASR 放弃 |
| **Parakeet TDT 0.6B v3 Q4_K_M（CPU）** | 485,425,504 B（约 463 MiB） | 25 种欧洲语言 | transcribe.cpp v0.6.0 JNI，ARMv8.2 优化 + ARMv8-A 基线兜底 | 覆盖法/德/西/意/葡/俄等欧洲语种；JNI 直连无临时 WAV/子进程；动态线程（骁龙 4 / 天玑 6）优化后 CPU RTF 约 0.12–0.17 | 相比 SenseVoice 慢约 5–7×，故仅作外语补充与 QNN 兜底；不支持中/日/韩 |
| **Parakeet TDT 0.6B v3 QNN** | 596 MiB（4 文件）+ 约 617 MB context | 25 种欧洲语言 | sherpa-onnx 2.0.2 QNN JNI（仅 VoxTrans，骁龙 HTP v75） | 热态 RTF 0.025–0.039，约 250 ms/10s，比 CPU 快 3.5–4.3×，文本一致；VoxTrans 翻译走 CPU，不与 QNN 争 HTP | 仅 HTP v75（SM8650/SM8635/SM7675）；首次生成 context 12–28s、总存储约 1.2 GB；HyTrans 因 8 GB 设备上 Hexagon 翻译与 QNN 共用 HTP 会崩溃，不启用 |
| Qwen3-ASR 0.6B | 699–985 MB | 30+ 语言 | 曾评估 llama.cpp / sherpa-onnx | 准确度有优势但 RTF 0.20–0.57，比 SenseVoice 慢 10–18×，内存 1.4–1.8 GB | **放弃接入**；数据见 FINAL_REPORT 第 4 节 |
| 天玑 Qwen3-ASR / NeuroPilot | — | — | MediaTek APU | 未找到可验证的官方 Qwen3-ASR-0.6B 优化或 NeuroPilot 模型；MediaTek Qwen3-0.6B 资料指 LLM，不是 ASR | **不采用**；天玑继续 CPU KleidiAI + SenseVoice/Parakeet |

### 2.3 OCR 模型

| 模型 | 体积 | 引擎 | 选型理由 | 对比与落选 |
|---|---:|---|---|---|
| **PP-OCRv6 small**（det 9.9 MB + rec 21.2 MB + dict 75 KB + 可选 cls 0.6 MB） | 约 31.8 MB | RapidOCRLite v5.0.0a18 静态链接（纯 C++20，无 ONNX Runtime/OpenCV），CPU 2–4 线程 | 体积小、Apache-2.0、6 行中英混排测试置信度 100%、识别约 0.5s；输入自动 EXIF 校正 + 最长边 ≤1600 | RapidOCRLite Vulkan 暂不落地：CPU 已约 0.5s，GPU 优化收益需另做大图实验；OCR 结果按检测框顺序，不提供版面/表格还原 |

---

## 3. 推理引擎与后端选型

### 3.1 翻译引擎

| 方案 | 使用范围 | 选择理由 | 落选/替代方案与原因 |
|---|---|---|---|
| **llama.cpp b13368 `llama-server`**（HTTP 127.0.0.1 + SSE） | HyTrans 翻译 | 官方 Snapdragon 包原生支持 Hexagon HTP0（Q4_K_M 可运行，无需转模型）；SSE 流式输出成熟；CPU 用自编 KleidiAI 7 变体按 CPU 特性自动选择（armv9.2 天玑 prefill 78–97 t/s） | Vulkan 天玑实测更慢（约十几到二十 t/s，低于 CPU 86–89/20–22 t/s）；Adreno OpenCL Q4 输出乱码且更慢，已移除 `libggml-opencl.so`；MediaTek NPU 无通用 GGUF 路径；GenieX/QAIRT 仅覆盖其他骁龙型号且无必要 |
| **VoxNexus MT v0.1.3 CLI 常驻 worker 池** | VoxTrans 翻译 | 0.6B 在 CPU 已足够快；按 `源→目标` 最多缓存 4 个 worker，stdin/stdout 逐行协议简单；无需额外 NPU/Vulkan 适配；许可与引擎解耦 | 不把 VoxTrans 翻译改到 NPU/QNN：无官方 NPU 模型/后端，CPU 速度已是优势 |
| Hexagon NPU（HTP0） | HyTrans 骁龙默认 | 实测 prefill 1083.6 / decode 36.3 t/s，明显高于 CPU 115.8/28.3；失败/进程退出自动回退 CPU | 仅骁龙；`libggml-htp-v*.so` 已打包 v73/v75/v79/v81/v85，目前真机验证 v75 |
| CPU KleidiAI 多变量 | HyTrans 天玑/非骁龙 & 回退 | ARM CPU 量化矩阵优化显著（天玑 prefill 52→97 t/s）；按 `/proc/cpuinfo` 自动选 armv8.0/8.2/8.6/9.0/9.2 变体，无匹配回退通用库 | 不手选固定变体，避免 SIGILL；线程默认 4，避免超卖 |

### 3.2 语音识别引擎

| 方案 | 使用范围 | 选择理由 | 关键实现/限制 |
|---|---|---|---|
| **sherpa-onnx 2.0.2 CPU**（SenseVoice） | 两版本 | 官方 Kotlin/JNI API 成熟，RTF 0.02–0.03；懒加载并保留已加载实例，避免中欧混合对讲反复重载 | 非 QNN 版；两个 flavor 共用 Kotlin API 封装 |
| **transcribe.cpp v0.6.0 JNI**（Parakeet CPU） | 两版本（兜底/非 QNN 平台） | 直接接收 16 kHz float PCM，无临时 WAV/HTTP/子进程开销；静态链接 ggml CPU，无 Vulkan/OpenCL 依赖；ARMv8.2 优化 + 基线兜底 | 模型 485,425,504 B；同一 session 加锁串行；长语音交给 `AsrController` 5s+静音/10s 分块流式 |
| **sherpa-onnx 2.0.2 QNN JNI**（Parakeet QNN） | 仅 VoxTrans + 骁龙 SM8650/SM8635/SM7675（HTP v75） | RTF 0.025–0.039，约 3.5–4.3× 提升；VoxTrans 翻译在 CPU，HTP 空闲，无冲突；失败自动回退 CPU GGUF | 必须 `htpPerfMode=true`；context 缓存 12–28s 首次编译，之后 1.7–2.4s；模型内部 `files/parakeet_qnn/`，10s 固定窗口按 10s 分块；QNN 运行库约 86 MiB，仅打包 voxnexus |
| SenseVoice QNN | 未落地 | 理论可降低 CPU 占用/功耗，但当前 SenseVoice CPU RTF 已 0.02–0.03，且 HTP 与翻译存在资源竞争；优先级低于 Parakeet QNN | 留待“功耗优先/连续听写”场景再评估；见第 5 节触发条件 |

### 3.3 OCR 引擎

| 方案 | 选择理由 | 限制 |
|---|---|---|
| **RapidOCRLite v5.0.0a18 静态 CPU 库**（`libppocr_jni.so`） | 纯 C++20、无 ONNX Runtime/OpenCV 依赖，APK 增量小；固定提交 `3ee105a` 可复现；CPU 2–4 线程即可 0.5s 内完成 1000×560 图片 | 仅 CPU；RapidOCRLite Vulkan 暂不落地；结果按行拼接无版面分析 |

### 3.4 运行时形态选择：HTTP / CLI / JNI
- **HyTrans 翻译用本地 HTTP + SSE**：官方 `llama-server` 直接提供 OpenAI 兼容流式接口和 Hexagon 后端，复用上游维护成本最低；只绑定 `127.0.0.1`，`network_security_config.xml` 仅放行本机回环。
- **VoxTrans 翻译用常驻 CLI worker 池**：官方只提供 `voxnexus-mt-cli`；按语言对缓存子进程，stdin/stdout 行协议比每次起进程快，最多 4 个并淘汰最旧。
- **Parakeet/SenseVoice/OCR 用 JNI 对象直调**：延迟敏感、输入是 PCM/像素；避免 WAV 落盘、HTTP 回环和额外进程开销；Kotlin/Java 单例按需懒加载。
- **QNN 模型放内部 `files/parakeet_qnn/`**：Android linker namespace 禁止从外部存储 `dlopen` 模型 `.so`；导入时做 ELF/大小校验并原子替换，升级/重新导入清除旧 context 缓存。

---

### 3.5 模型交付方式选型：小模型内置 + 大模型手动（v1.9.6 / v1.4.2）
- **单 App 独立运行优先**：用户通常二选一，两个 App 都可单独安装使用；对端未安装时跨 App 广播与等待直接跳过（不增加启动/识别延迟）。
- **内置**：SenseVoice-Small（约 228 MiB）与 PP-OCRv6 small（约 32 MiB）两版本共用；VoxNexus-MT-0.6B Q4_0（约 346 MiB）仅 VoxTrans。首次启动自动释放到应用目录（`BundledModels`），已有有效文件不覆盖；VoxNexus 标记内置且不可删除。目的：安装后零配置可用翻译/语音/OCR，降低普通用户因目录/Android 15/16 FUSE/多文件导入出错的门槛。
- **手动**：HY-MT3-1.8B Q4_K_M（1286 MB）体积最大且 HyTrans 可按质量/可选 Huihui 模型替换，保留手动导入/加载；Parakeet CPU（463 MB）与 Parakeet QNN（596 MB + context）属于按设备能力/语种选择的变体模型，也不内置（VoxTrans 仅骁龙 HTP v75 可选 QNN，天玑/其他设备用 CPU）。
- **取舍**：APK 体积增大（HyTrans 约 349 MiB、VoxTrans 约 740 MiB），首次启动额外解压约 270/634 MB；换取开箱即用与低安装错误率。CI 无 `resources/models/` 时跳过打包，但 release 校验强制要求内置 assets。

## 4. 硬件分工与多模型协同

### 4.1 平台分工矩阵

| 任务 | 骁龙 8 Gen 3（HTP v75） | 天玑 9400+ | 说明 |
|---|---|---|---|
| HyTrans 翻译 | **NPU Hexagon HTP0**（失败回退 CPU） | **CPU KleidiAI armv9.2** | GPU/Vulkan 已实测无收益 |
| VoxTrans 翻译 | **CPU** | **CPU** | 0.6B 足够快；不需要占 NPU |
| SenseVoice ASR | **CPU**（4 线程） | **CPU**（4 线程） | RTF 0.02–0.03 |
| Parakeet ASR | **NPU QNN（仅 VoxTrans）**；HyTrans/无 QNN 模型用 CPU | **CPU**（4/6 线程按平台） | QNN 失败/非 HTP v75 自动回退 CPU |
| OCR | **CPU**（2–4 线程） | **CPU**（2–4 线程） | 约 0.5s；Vulkan 仅列实验项 |
| GPU | 不参与核心推理 | 不参与核心推理 | Adreno OpenCL Q4 异常/更慢；Mali Vulkan 慢于 KleidiAI CPU |

### 4.2 骁龙为什么仅 VoxTrans 启用 QNN
- **HyTrans 默认 Hexagon 翻译与 QNN 都要占 HTP**：在 8 GB 的 SM8650 设备上，llama-server 以 `-ngl 99 --device HTP0` 运行时启动 QNN Parakeet 会导致应用/系统异常（首次生成 context 与已缓存 context 均复现）；2026-12-17 复测确认 HyTrans Hexagon 引擎切到后台后 `libllama_server.so` 仍存活并占用 HTP（系统可用内存约 1.9 GB），而切到 VoxTrans 前台不会自动停止它。因此 HyTrans 保持“NPU 翻译 + CPU Parakeet”；VoxTrans 在 QNN 详情保留「勿与 HyTrans Hexagon 同用」提示，并在加载 QNN 前通过广播 `com.hytrans.app.action.STOP_ENGINE` 自动请求停止 HyTrans Hexagon 引擎；HyTrans 启动 Hexagon 前也通过 `com.hytrans.vox.action.RELEASE_QNN` 请求释放 VoxTrans QNN，形成双向互斥（已实测广播可停止 HyTrans server）。
- **VoxTrans 翻译固定 CPU**：HTP 空闲，QNN Parakeet 与翻译天然异构分工；已实测 QNN 识别、SenseVoice CPU、Vox 翻译共存正常。
- 12/16 GB 骁龙设备是否可共存属于后续实验项（见第 5 节触发条件），未经实测前不开启。

### 4.3 CPU + NPU 分工的综合收益（VoxTrans，骁龙）
实测基线：Parakeet CPU 约 1.4s/10s → QNN 约 0.25s/10s；VoxNexus 翻译短句 0.11–0.32s。

| 场景 | 纯 CPU（Parakeet CPU + Vox CPU） | 分工（Parakeet QNN + Vox CPU） | 估算提升 |
|---|---:|---:|---:|
| 6.6s 外语句子 | 0.90s + 0.12–0.30s ≈ 1.0–1.2s | 0.25s + 0.12–0.30s ≈ 0.37–0.55s | 约 2.2–3.2× |
| 10s 语音段 | 1.40s + 0.25s ≈ 1.65s | 0.25s + 0.25s ≈ 0.50s | 约 3.3× |
| 60s 连续语音（6 段） | 7.2s + 1–2s ≈ 8–9s | 1.8s + 1–2s ≈ 3–4s | 约 2.5–3× |
| 纯文本/文档翻译 | 翻译主导 | 翻译仍为 CPU | 基本无变化 |

- **首次成本与回本**：首次生成 context 12–28s，约等于 11–25 个 10s 音频段（累计 2–4 分钟语音）；缓存持久化后每次冷启动加载 1.7–2.4s（CPU 约 0.4s），每次会话约 2–3 个 10s 语音段即可回本。偶发单句用户体感提升有限，长语音/连续使用收益明显。
- **并发现状**：当前流程仍为“录音结束→识别→翻译”串行；分工收益已体现为识别阶段耗时下降。后续“分段识别与翻译流水线重叠”尚未实现，需要单独压测，不在现版本承诺内。

### 4.4 天玑与多模型并发结论
- 天玑缺乏可用的通用 LLM/ASR NPU 路径；Vulkan 对 Hy-MT3 实测明显弱于 KleidiAI CPU，因此**天玑核心推理继续 CPU**。
- 天玑上多模型同时跑都在争同一组 CPU 核心/内存带宽，不会凭空扩容算力；收益主要来自：
  1. 选更小更快的 VoxTrans 0.6B + SenseVoice + PP-OCRv6 small；
  2. 分块流水线（ASR→翻译、OCR→翻译提前开始）隐藏等待；
  3. 限制并发线程数（翻译 4 + OCR/ASR 2–4），避免超卖；
  4. 必要时把翻译放“大核优先”线程策略，轻量任务让小核或降低线程。
- GPU/Vulkan 在天玑仅适合作为非关键路径补充实验（例如大图 OCR 预处理、图像缩放/二值化）；把 Hy-MT3 搬到 Vulkan 腾出 CPU 给 ASR/OCR 通常得不偿失。

---

## 5. 已否决/暂缓方案与重新评估触发条件

| 方案 | 当前结论 | 原因/证据 | 重新评估触发条件 |
|---|---|---|---|
| Qwen3-ASR 0.6B | 放弃 | RTF 0.20–0.57，比 SenseVoice 慢 10–18×；模型 699–985 MB，运行时内存 1.4–1.8 GB | 出现官方且体积/延迟可接受的量化与预编译移动端运行时，或需要其 30+ 语言/方言能力为核心需求 |
| MediaTek NPU / NeuroPilot 跑 Qwen3-ASR | 不采用 | 无可验证的官方 Qwen3-ASR-0.6B 优化材料或模型；第三方 NPU 方案需专用转换 | MediaTek 官方发布可离线获取的 ASR 模型与 Android SDK 且许可证允许分发 |
| Hy-MT3 Vulkan（天玑） | 已否决 | 天玑 Vulkan 约十几到二十 t/s，低于 KleidiAI CPU 86–89/20–22 t/s；分块/驱动开销 | 出现支持 INT4 且针对 Mali 深度优化的推理后端，重新做同输入 A/B |
| Adreno OpenCL 跑翻译 | 已否决并移除库 | Q4_K_M 输出乱码且 decode 低于 CPU；APK 已移除 `libggml-opencl.so` | 驱动/后端修复乱码并显著超越 CPU，且不破坏 16 KB 对齐 |
| HyTrans 启用 Parakeet QNN | 暂缓 | 8 GB SM8650 上 Hexagon 翻译与 QNN 共用 HTP 崩溃/系统异常 | 12/16 GB 骁龙设备完成共存压测且总延迟下降；或可自动串行卸载/重载且代价可接受（连续听写独占 HTP） |
| SenseVoice QNN | 暂缓 | CPU RTF 已 0.02–0.03，继续加速收益小；HTP 需让位翻译；QNN 包体/存储成本高 | 以功耗/发热/CPU 占用为主要瓶颈的场景，且有独立 HTP 余量；需先做功耗与准确度对比 |
| RapidOCRLite Vulkan | 暂缓 | CPU 约 0.5s 已满足 1600px 输入；Vulkan 需要独立编译产物与驱动兼容验证 | 大图/多图批量 OCR 成为瓶颈，实测 Vulkan 明显缩短识别且不增崩溃率 |
| Parakeet transcribe.cpp Vulkan | 不采用（未测/优先级低） | CPU ARMv8.2/动态线程已可用；Vulkan 对其他模型表现不佳，质量/兼容风险高 | 骁龙 QNN 不可用且 CPU 持续满载的天玑/旧骁龙场景，做单独质量与性能 A/B |
| VoxTrans 翻译上 NPU | 不采用 | 无官方 NPU 后端/模型；CPU 0.6B 已比 HyTrans 快数倍 | VoxNexus 发布 NPU 版本且不破坏速度/许可/内存 |
| QNN 仅保留 context 删除模型 `.so` | 待验证 | 可能把 QNN 存储从约 1.2 GB 降到约 617 MB | 单独验证缓存 context 脱离 `.so` 可加载且结果一致；通过后再改存储策略 |

---

## 6. 验证方法、指标与记录

### 6.1 基准测试规范
- **设备与环境**：记录型号/SoC/HTP 版本/Android 版本/可用内存；测试前关闭其他占用 NPU/GPU 的 App；骁龙 HTP 测试必须独占（不同时运行 llama-server Hexagon）。
- **输入固定**：使用模型发布包自带 `test_wavs` 或项目固定测试句；记录采样率/位深/时长。
- **计时口径**：
  - ASR：加载时间（冷/热）、单次识别耗时、RTF = 识别时间 / 音频时长；>10s 音频按分块累计时间与总音频时长计算。
  - 翻译：首 token 延迟（TTFT）、decode tok/s、端到端耗时（含回环/进程 IPC/提示词模板）。
  - OCR：识别耗时、总耗时（含解码/缩放/预览）、平均置信度与文本准确率。
- **重复次数**：预热 1 次后至少重复 3–5 次，报告最小/均值；区分冷态与热态。
- **正确性**：对比加速版与 CPU 基线文本（逐字或 WER/编辑距离）；OCR 保留样图与期望文本。
- **资源**：记录模型加载耗时、进程 PSS、系统可用内存、模型/缓存占用、APK 增量、发热/耗电（如可测）。

### 6.2 验收门槛
- 加速方案必须：**文本与 CPU 基线一致** + **实测延迟/RTF 明显改善** + **有自动回退** + **内存/存储可接受**；
- QNN 类方案必须验证：冷启动 context 生成时间、热加载时间、导入/删除后状态复位、CPU 兜底路径；
- UI/冒烟：`scripts/ci.sh`、`scripts/verify-release.sh`、`node scripts/smoke/run.js hymt ui|translate`、`vox ui|translate` 通过；改动 APK 需 `zipalign -c -P 16 4` 与 16 KB 对齐。

### 6.3 已有记录入口
- 运行场景/故障/冲突矩阵：`docs/RUNTIME_TEST_MATRIX.md`
- 内置模型交付与首次启动测试：`docs/RUNTIME_TEST_MATRIX.md`、`docs/FINAL_REPORT.md` 4.7
- Parakeet QNN vs CPU 完整数据：`docs/experiments/PARAKET_QNN_BENCH.md`
- 版本验收与端到端速度：`docs/FINAL_REPORT.md`
- 原生库来源/体积/对齐：`docs/NATIVE_LIBS.md`
- 代码级接入位置：`docs/ARCHITECTURE.md`
- 版本变更：`docs/CHANGELOG.md`
- 强制模型校验值：`resources/SHA256SUMS`（运行时下载/导入的 SHA-256 常量与之保持一致）

> 新增结论时，请在本节或上述实验报告补充：日期、设备、版本、输入、原始数据、结论与是否落地。

---

## 7. 后续提升路线（按优先级）

1. **VoxTrans 分段识别→翻译流水线并发实测（P0）**：Parakeet QNN 在 NPU 识别第 N 段时，VoxNexus CPU 翻译第 N-1 段，测端到端尾延迟与吞吐；与当前串行流程对比。
2. **HyTrans CPU 分段 ASR + NPU 翻译提前启动（P1）**：SenseVoice/Parakeet CPU 分段与 Hexagon 翻译重叠；需处理重复翻译与提示词稳定性。
3. **12/16 GB 骁龙上 Hexagon + QNN 共存验证（P1）**：仅当不崩溃且总延迟下降才考虑 HyTrans QNN。
4. **QNN 缓存/体积优化（P1）**：验证仅保留 context 是否可加载；评估是否必须随包 `libQnnHtpPrepare.so`；探索多代 HTP 库按需分发（会增大 APK，默认不做）。
5. **天玑调度与线程策略调优（P2）**：测量翻译 4 线程 + OCR/ASR 并发时的核间迁移与降速，评估线程上限/优先级/大小核亲和策略。
6. **OCR Vulkan 大图实验（P2）**：只针对大图/批量 OCR，保持 CPU 路径为默认与兜底。
7. **SenseVoice QNN 功耗评估（P2）**：若目标是降低持续听写功耗，再测 QNN vs CPU 的功耗、RTF、占用与准确度。

---

## 8. 维护约定
- 新增/替换模型、切换 JNI/CLI/HTTP 引擎、新增硬件后端（NPU/GPU/Vulkan）、改变默认线程/路由：必须同步更新本文第 2/3/4/5 节与 `docs/ARCHITECTURE.md`。
- 改动模型校验值：同步 `resources/SHA256SUMS`、`resources/README.md` 与代码内 SHA-256 常量。
- 性能结论必须来自实测并附测试条件；不要把“理论峰值”当作落地收益。本文中的估算表（4.3 节）与实测表（6.3 节来源）需区分标注。
