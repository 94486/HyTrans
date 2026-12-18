# 模型与内存占用清单（Model Inventory）

> 适用版本：HyTrans **1.9.14**（versionCode 35） / VoxTrans **1.4.10**（versionCode 25）
> 更新日期：2026-12-17
> 数据来源：`resources/models/` 实际文件大小、`resources/packs/manifests/*.json`、`docs/RUNTIME_TEST_MATRIX.md`、`docs/FINAL_REPORT.md`
> 说明：**文件大小/磁盘占用为精确值；运行时内存为“估算/实测锚点”混合，已在列中标注**（mmap 共享、NPU/ION 内存不一定计入 App PSS，故不能简单相加）。

---

## 1. 模型总表

| 模型 / 文件 | 用途 / App | 格式与量化 | 精确大小（MiB / MB） | 磁盘交付 | 运行时内存增量（估算/实测） | 来源 / 许可 |
|---|---|---|---|---:|---:|---|
| **Hy-MT3-1.8B** `Hy-MT3-1.8B-Q4_K_M.gguf` | HyTrans 主翻译（78 语种） | **GGUF Q4_K_M** | 1,348,432,160 B = **1285.97 MiB** / 1348.43 MB | HyTrans-FullPack | **1.6–2.0 GiB**（估算/实测锚点：Hexagon 就绪时系统可用内存下降约 1.5–2.0 GiB；`libllama_server.so` 进程 RSS 约 425 MB 不含 HTP/ION 共享内存） | Tencent Hunyuan / Apache-2.0 |
| **Huihui-HY-MT1.5-1.8B-abliterated** | HyTrans 可选翻译替代 | **GGUF Q4_K_M** | 1,133,081,760 B = **1080.59 MiB** / 1133.08 MB | 手动导入（不在 FullPack 内） | **1.4–1.8 GiB**（估算，与 Hy-MT3 同架构） | huihui-ai / mradermacher；以模型上游许可为准 |
| **VoxNexus-MT-0.6B** `VoxNexus-MT-0.6B-Q4_0.gguf` | VoxTrans 翻译（33 语种） | **GGUF Q4_0** | 362,850,848 B = **346.04 MiB** / 362.85 MB | VoxTrans-FullPack | **0.5–0.8 GiB**（估算：权重 346 MiB + KV/运行时缓冲；最多 4 个 worker 共享权重 mmap，不应按 4× 计算） | VoxNexus MT Community License + Gemma Terms |
| **SenseVoice-Small int8** `model.int8.onnx` + `tokens.txt` | 两 App 默认语音识别（中/英/日/韩/粤） | **ONNX INT8** + 词表 | 239,233,841 + 315,894 = **239,549,735 B = 228.45 MiB** / 239.55 MB | 两个 FullPack 均包含 | **0.3–0.5 GiB**（估算：模型 228 MiB + ONNX Runtime 工作区/线程） | FunAudioLLM / SenseVoice；以原仓库许可为准 |
| **Parakeet TDT 0.6B v3 Q4_K_M**（CPU） | 两 App 可选欧洲语种 ASR（25 语种） | **GGUF Q4_K_M** | 485,425,504 B = **462.94 MiB** / 485.43 MB | 两个 FullPack 均包含 | **0.7–1.0 GiB**（估算；实测含 WebView + 翻译引擎的进程 RSS 约 1.13–1.15 GB） | NVIDIA Parakeet / **CC-BY-4.0** |
| **Parakeet TDT QNN（v75）**：`libencoder.so`、`libdecoder.so`、`libjoiner.so`、`tokens.txt` | 仅 VoxTrans + 骁龙 SM8650/SM8635/SM7675（HTP v75）可选 NPU ASR | **QNN 预编译 .so**（非 GGUF，量化由官方 QNN 包定义） | encoder 593,423,888 + decoder 24,063,784 + joiner 6,727,192 + tokens 93,939 = **624,308,803 B = 595.39 MiB** / 624.31 MB | VoxTrans-FullPack（按 `deviceConstraints` 条件安装；不匹配设备跳过） | **0.7–1.2 GiB**（**估算，RSS 峰值待实测**）；另外首次运行生成约 **617 MB** context 文件（磁盘缓存，之后复用） | NVIDIA Parakeet / CC-BY-4.0；QNN 运行库另受 Qualcomm 许可约束 |
| **PP-OCRv6 small + PP-OCRv4 cls**：det / rec / dict / cls | 两 App OCR 图片识别 | **ONNX small**（官方发布，未做本地额外量化）+ 字典 | det 9,929,594 + rec 21,234,383 + dict 74,947 + cls 585,532 = **31,824,456 B = 30.35 MiB** / 31.82 MB | 两个 FullPack 均包含 | **0.1–0.2 GiB**（估算：模型 + 特征/解码缓冲；实测 1000×560 图约 0.5s） | RapidAI / PaddleOCR；Apache-2.0 |

### 1.1 文件拆分明细（便于核对）

| 模型 | 文件 | 大小 |
|---|---|---:|
| SenseVoice | `model.int8.onnx` / `tokens.txt` | 239,233,841 B / 315,894 B |
| Parakeet QNN | `libencoder.so` / `libdecoder.so` / `libjoiner.so` / `tokens.txt` | 593,423,888 / 24,063,784 / 6,727,192 / 93,939 B |
| Parakeet QNN context（首次加载生成） | `encoder.bin` / `decoder.bin` / `joiner.bin` | 约 588 MB / 23 MB / 6.2 MB（合计约 617 MB） |
| OCR | `PP-OCRv6_det_small.onnx` / `PP-OCRv6_rec_small.onnx` / `ppocrv6_dict.txt` / `ch_ppocr_mobile_v2.0_cls_mobile.onnx` | 9,929,594 / 21,234,383 / 74,947 / 585,532 B |

> 模型权重文件不随 Git/APK 分发，统一在 `resources/models/` 与 `resources/packs/` 中按需获取。

---

## 2. 每个 App 的模型包与占用总览

| App（当前版本） | 轻量 APK | 对应离线完整包（zip） | 导入后落盘模型 | 典型运行时内存预估 |
|---|---:|---|---|---:|
| **HyTrans 1.9.14** | 94,416,954 B ≈ **90.0 MiB** | `HyTrans-FullPack-1.0.0.zip`：2,105,234,151 B ≈ **2007.7 MiB** / 2.11 GB | Hy-MT3 + SenseVoice + OCR + Parakeet CPU = 2,105,231,855 B ≈ **2007.7 MiB** | 翻译 + 全部 ASR/OCR 同时加载：约 **2.7–3.5 GiB + WebView/系统约 0.3–0.5 GiB**；建议设备可用内存 ≥3 GiB（8 GB 设备可运行，但避免同时开多个重模型/后台任务） |
| **VoxTrans 1.4.10** | 141,307,435 B ≈ **134.8 MiB**（含 QNN v75 运行库约 85.6 MiB，不含模型） | `VoxTrans-FullPack-1.0.0.zip`：1,743,962,645 B ≈ **1663.2 MiB** / 1.74 GB | 支持 HTP v75：VoxNexus + SenseVoice + OCR + Parakeet CPU + QNN = 1,743,959,346 B ≈ **1663.2 MiB**，首次 QNN 加载另加 context 约 617 MB → 约 **2.2 GiB**；非支持设备跳过 QNN 后 = 1,119,650,543 B ≈ **1067.8 MiB** | 翻译 + 全部 ASR/OCR 同时加载：约 **1.8–2.9 GiB + WebView/系统约 0.3–0.5 GiB**；建议可用内存 ≥2.5 GiB；天玑跳过 QNN 后更低 |

> 提示：
> - **FullPack zip 导入成功后可以删除**（节省 1.74–2.11 GB）；App 实际使用已释放到应用目录的模型文件。
> - 模型按需懒加载并保留已加载实例；只使用中文时通常只加载 SenseVoice，实际内存会明显低于“全部同时加载”上限。
> - `VoxTrans-FullPack` 在天玑等非骁龙 HTP v75 设备导入时会自动跳过 QNN 4 文件（`skipped=4`），不占内部存储，也不生成 QNN context。

---

## 3. 现有真机内存实测锚点（供校准预估）

| 场景 | 实测数据 | 说明 |
|---|---|---|
| VoxTrans 空闲/翻译后（骁龙） | App PSS **252–271 MB**（空闲） / **188–309 MB**（翻译后）；系统可用内存 3.2–4.6 GB | 不含 worker 子进程的完整 RSS；翻译模型 346 MiB |
| HyTrans Hexagon 就绪（骁龙） | App PSS **247–282 MB**；`libllama_server.so` 子进程 RSS 约 **425 MB**；系统可用内存降到约 **1.4–2.0 GB**（停止后回升到约 3.2–3.7 GB） | HTP/ION 等共享/NPU 内存不全部体现在进程 RSS |
| Parakeet CPU + WebView + 翻译引擎（骁龙/天玑历史） | 进程 RSS 约 **1.13–1.15 GB** | 用于校准 CPU Parakeet 的 0.7–1.0 GiB 增量估算 |
| Parakeet QNN 加载后 RSS 峰值 | **尚未实测**（已列入 `RUNTIME_TEST_MATRIX.md` 采集缺口） | 当前仅知模型 595 MiB + context 约 617 MB ≈ 1.2 GB 磁盘占用；内存估算 0.7–1.2 GiB 需后续真机确认 |
| HyTrans CPU 模式（天玑） | 翻译冒烟正常（0.53s / 27.4 tok/s）；系统可用约 3.2 GB（无 WebView 重载时） | 模型权重 1286 MiB + KleidiAI 运行时 |

---

## 4. 不同运行场景的内存占用与最低要求

> 说明：模型按需加载并保留；以下为**保守估算**。`App+引擎总占用` 含 WebView/Java/系统开销约 0.3–0.5 GiB；“最低可用内存”指启动该场景前 Android 的 `MemAvailable` 建议下限（不是整机 RAM）。NPU/ION 共享内存可能与 PSS 统计不完全重合，8 GB 设备实测锚点见第 3 节。

| 场景 | 已加载引擎/模型 | 估算运行时增量 RAM | App+引擎总占用（估算） | 最低可用内存要求 | 建议整机 RAM |
|---|---|---:|---:|---:|---|
| VoxTrans 纯文本翻译 | VoxNexus CPU | 0.5–0.8 GiB | 0.8–1.3 GiB | **≥1.2–1.5 GiB** | 4 GB 可尝试；建议 ≥6 GB |
| VoxTrans 文本 + 常用语音/OCR | VoxNexus + SenseVoice + OCR | 0.9–1.5 GiB | 1.2–2.0 GiB | **≥1.8–2.2 GiB** | ≥6 GB |
| VoxTrans + 欧洲语音（CPU） | VoxNexus + SenseVoice + OCR + Parakeet CPU | 1.6–2.5 GiB | 1.9–3.0 GiB | **≥2.5–3.0 GiB** | 推荐 ≥8 GB（6 GB 偏紧） |
| VoxTrans + 欧洲语音（QNN，骁龙 HTP v75） | VoxNexus + SenseVoice + OCR + Parakeet QNN | 1.6–2.7 GiB（QNN RSS 待实测） | 1.9–3.2 GiB | **≥2.5–3.2 GiB** | 推荐 ≥8 GB（另需磁盘 1.2 GB 模型/context） |
| HyTrans 纯文本翻译（Hexagon / CPU） | Hy-MT3 | 1.6–2.0 GiB（Hexagon 实测系统可用下降约 1.5–2.0 GiB） | 1.9–2.5 GiB | **≥2.2–2.5 GiB** | 推荐 ≥8 GB |
| HyTrans 文本 + SenseVoice + OCR | Hy-MT3 + SenseVoice + OCR | 2.0–2.7 GiB | 2.3–3.2 GiB | **≥2.8–3.2 GiB** | ≥8 GB |
| HyTrans + Parakeet CPU | 上述 + Parakeet CPU | 2.3–3.0 GiB | 2.6–3.5 GiB | **≥3.0–3.5 GiB** | ≥8 GB |
| HyTrans 全模型常驻（最大） | Hy-MT3 + SenseVoice + OCR + Parakeet CPU | 2.7–3.7 GiB | 3.0–4.2 GiB | **≥3.5–4.0 GiB** | 8 GB 偏紧；12 GB+ 舒适 |
| 双 App 同开（均只做翻译，不含 QNN） | Hy-MT3 + VoxNexus | 2.1–2.8 GiB | 2.7–3.8 GiB | **≥3.0–3.5 GiB** | 8 GB 可用；避免同时再加载多个 ASR |

### 4.0 引擎加载与互斥说明（避免误算内存）

- **SenseVoice 与 Parakeet 可以同时驻留**：`AsrController` 分别维护 `asrLoaded` 与 `parakeetLoaded`/`parakeetViaQnn`，按源语言与路由按需加载并保留。中英日韩粤 → SenseVoice；法语/德语/西语等非英语欧洲语种 → Parakeet。
  - 只使用中文/英语/日韩粤：只加载 SenseVoice，不会额外加载 Parakeet（上表“+SenseVoice”的内存即够）。
  - 一旦本次进程内用过欧洲语种（或手动切到 Parakeet），Parakeet 会被加载并保留；之后再用中文/英语时 SenseVoice 也会保留 → 两者同时驻留，内存约为 **SenseVoice 0.3–0.5 GiB + Parakeet（CPU 0.7–1.0 / QNN 0.7–1.2）GiB**，上表已按“同时加载 SenseVoice + Parakeet”取上限。
  - 切换 OCR 页不会卸载 ASR（v1.9.1 起），因此两者驻留状态会保持到导入/重载模型或 `releaseAsrEngines()`/应用销毁。
- **Parakeet CPU 与 Parakeet QNN 运行时互斥，不会同时加载**：
  - `AsrController` 只有一份 Parakeet 状态（`parakeetLoaded` + `parakeetViaQnn`）：支持 QNN 且 QNN 模型就绪时只初始化 `ParakeetQnnEngine`；不支持的设备（如天玑）或 QNN 不可用/失败时只初始化 CPU `ParakeetEngine`。
  - QNN 初始化/识别失败时会先 `ParakeetQnnEngine.reset()` 释放 QNN，再加载 CPU Parakeet 作为兜底，不会让两个引擎同时驻留。
  - 注意：VoxTrans-FullPack **磁盘上同时包含** Parakeet CPU GGUF 与 QNN 模型/context（用于兜底/设备变体），但运行时只实例化其中一个；Snapdragon QNN 模式不额外占用 CPU Parakeet 的运行内存，天玑模式不加载 QNN。

### 4.1 最低内存结论（按体验档位）

| 档位 | 适用场景 | 最低可用内存（启动前） | 设备建议 |
|---|---|---|---|
| **最低可运行** | VoxTrans 纯文本翻译 | **1.2–1.5 GiB** | 4 GB 设备可尝试；建议 6 GB 起 |
| **轻量完整** | VoxTrans 翻译 + SenseVoice + OCR（Parakeet 按需） | **1.8–2.2 GiB**（不含 Parakeet）；**2.5–3.0 GiB**（含 Parakeet） | 6 GB 可用；8 GB 推荐 |
| **HyTrans 标准** | HyTrans 翻译 + SenseVoice + OCR（Parakeet 按需加载） | **2.8–3.2 GiB**；若常驻 Parakeet CPU 需 **3.0–3.5 GiB** | 8 GB 推荐 |
| **重负载/全常驻** | HyTrans 全部模型常驻或双 App 并发加载 ASR | **3.5–4.0 GiB+** | 8 GB 偏紧，12 GB+ 舒适 |

> 注意：
> - 8 GB Android 设备的系统常占用约 3–4 GB，实际 `MemAvailable` 约 3.2–4.0 GB（空闲）；HyTrans 全模型常驻可能逼近上限，建议按需只启用一种外语 ASR、避免同时跑 OCR 大图/文档大任务。
> - HyTrans 的 Hexagon 翻译与 VoxTrans 的 Parakeet QNN 不要同时使用（HTP 冲突/8 GB 风险），跨 App 时会自动互斥停止/释放。
> - QNN 的 RSS 峰值是唯一仍待实测项（模型/context 磁盘约 1.2 GB，内存估 0.7–1.2 GiB）；完成实测后更新本表。

---

## 5. 存储空间最低要求（首次安装/导入）

| App / 设备情况 | APK | FullPack zip | 导入后模型落盘 | 首次导入峰值占用（保守） | 导入后保留（删除 zip） |
|---|---:|---:|---:|---:|---:|
| HyTrans（骁龙/天玑） | 90.0 MiB | 2007.7 MiB | 2007.7 MiB | **约 4.1–4.5 GiB**（APK + zip + 解压模型） | **约 2.1 GiB**（另加历史/日志） |
| VoxTrans（骁龙 HTP v75，含 QNN） | 134.8 MiB | 1663.2 MiB | 1663.2 MiB + QNN context 约 588 MiB（617 MB） | **约 4.5–5.0 GiB**（另需 QNN context 余量） | **约 2.4 GiB** |
| VoxTrans（天玑/非 HTP v75，跳过 QNN） | 134.8 MiB | 1663.2 MiB | 1067.8 MiB（不含 QNN） | **约 2.9–3.3 GiB** | **约 1.2 GiB** |

> 导入时 App 会在目标目录写 `.packpart` 临时文件，校验完成后原子替换；`FullPack zip` 导入成功后可在文件管理器删除，不影响已安装模型。QNN 模型与 context 存在内部存储（`files/parakeet_qnn/`），不能只放外部存储。

---

## 6. 复现与维护

- 精确文件大小与 SHA-256：
  - `resources/SHA256SUMS`（原始模型文件）
  - `resources/packs/manifests/*.json`（模型包每个文件的 `size`/`sha256` 与 `estimatedInstallBytes`）
  - `resources/packs/index.json`（两个 FullPack 的 zip 大小与 SHA-256）
- 内存估算变化时，请同步更新本文件与 `docs/RUNTIME_TEST_MATRIX.md`；新增/替换模型时更新第 1 节表格。
- 相关文档：`docs/ENGINE_SELECTION.md`（为什么选这些模型/量化）、`docs/TEST_PLAN.md`（测试方案）、`docs/FINAL_REPORT.md`（实测验收）。
