# 开发逻辑与核心数据总览（阶段总结）

> 适用版本：HyTrans **1.9.8**（versionCode 29） / VoxTrans **1.4.4**（versionCode 19）
> 更新日期：2026-12-17
> 作者：**略懂的大龙猫**

本文把整个阶段的开发主线、架构、模型/引擎/硬件取舍、核心实测数据和防错逻辑串起来，作为后续维护、对比测试和迭代的总入口。更细的内容见文末“文档地图”。

---

## 1. 阶段目标与交付物

0. **单 App 独立稳定优先**：用户通常只在两个 App 中二选一；每个 App 必须在没有对端 App 的情况下完整可用、可安装、可回退。跨 App HTP 互斥仅在两 App 同时安装时生效，且未安装对端时不发广播、不等待。
1. **两个可并存安装的离线翻译 App**
   - **HyTrans（`com.hytrans.app`）**：质量优先，Hy-MT3-1.8B，78 语种、术语表/风格、文档翻译、对讲、OCR、语音输入，骁龙用 Hexagon NPU、天玑用 KleidiAI CPU。
   - **VoxTrans（`com.hytrans.vox`）**：轻量快速，VoxNexus-MT-0.6B，33 语种，CPU 翻译；骁龙 HTP v75 可选 Parakeet QNN NPU 语音识别，CPU 自动兜底。
2. **完全离线**：推理全在本机；唯一联网行为是用户主动点击的模型下载。
3. **开箱即用**：SenseVoice + PP-OCRv6 small 内置两版本；VoxNexus 0.6B 内置 VoxTrans；仅 HyTrans 的 HY-MT3 大模型需手动导入；Parakeet CPU/QNN 按设备/语种可选手动导入。
4. **可靠防错**：模型校验、QNN 失败回退、无 CPU 兜底警告、跨 App HTP 互斥、导入空间预检、诊断日志、崩溃日志、16 KB 对齐发布校验。

阶段产物：
- `dist/HyTrans-1.9.8-debug.apk`（365,576,777 B ≈ 349 MiB）
  SHA-256 `0572f8f4e0d1154b9762dc07b2eee827a5d8db8d1bafa436e2306b8c33c4383c`
- `dist/VoxTrans-1.4.4-debug.apk`（775,319,706 B ≈ 740 MiB）
  SHA-256 `30935c7cde286f7bcda1e21c4bdf6fa25b0e5233973076094c616686d6aaa828`

---

## 2. 开发逻辑主线

整个项目按“约束 → 模型/引擎选型 → 运行时架构 → 防错与并发 → 验证/发布”推进：

1. **硬约束先行**
   - 离线、Android 10+（minSdk 29）、`arm64-v8a`、无 AndroidX/第三方 Java 依赖。
   - 目标设备：骁龙 8 Gen 3（SM8650Q / HTP v75 / 7.6 GB RAM / Android 16）和天玑 9400+（MT6991 / Android 17）。
   - 不凭空假设 GPU/NPU 可用：每种加速都必须有实测数据与自动回退。
2. **模型按体积与场景分层**
   - 大模型（HY-MT3 1.8B、Huihui 1.8B）手动导入，避免 APK 失控并支持按需替换质量。
   - 基础小模型（SenseVoice 228 MiB、PP-OCRv6 small 32 MiB、VoxNexus 346 MiB）内置，降低安装门槛（不同目录/Android 15/16 FUSE/多文件操作易错）。
   - 变体模型（Parakeet CPU 463 MiB、Parakeet QNN 596 MiB + context）不内置，按 SoC/语种手动选择。
3. **引擎按平台分工**
   - 翻译：HyTrans 用 llama.cpp `llama-server`（骁龙 Hexagon / 天玑 KleidiAI / 自动回退 CPU）；VoxTrans 用 VoxNexus 官方 CLI worker 池 CPU。
   - 语音：SenseVoice 用 sherpa-onnx 2.0.2 CPU；Parakeet 用 transcribe.cpp JNI CPU；VoxTrans 骁龙 HTP v75 可选 sherpa-onnx QNN JNI。
   - OCR：PP-OCRv6 small + RapidOCRLite 纯 C++20 CPU 静态库。
4. **防错与并发设计**
   - 懒加载并保留 ASR 模型、长语音分段流式、OCR/ASR 状态隔离。
   - QNN 模型内部 `files/parakeet_qnn/` 存放（Android linker namespace）、首次 context 编译约 12–28 秒、失败自动回退 CPU。
   - 跨 App HTP 互斥广播（VoxTrans QNN ↔ HyTrans Hexagon），杜绝 8 GB 设备上同时占用 HTP 导致系统异常。
5. **验证驱动**
   - 基准报告、运行矩阵、JVM 单测、CDP 真机冒烟、CI、release 校验（对齐/哈希/文档/内置 assets）。

---

## 3. 系统架构与关键调用链

```
WebView 前端（assets/www: index.html / app.css / app.js / ocr.js）
   │ window.Android.*（@JavascriptInterface）
   │ window.onNativeEvent(JSON)
   ▼
MainActivity（Java，按 variant_mode 区分 hymt / voxnexus）
   ├─ [hymt] libllama_server.so 子进程（127.0.0.1 动态端口，OpenAI 兼容 + SSE）
   ├─ [voxnexus] libvoxnexus_cli.so worker 池（stdin/stdout，按语言对缓存最多 4 个）
   ├─ SenseVoiceEngine.kt → sherpa-onnx 2.0.2 JNI CPU
   ├─ ParakeetEngine.kt → libparakeet_jni.so（transcribe.cpp CPU，ARMv8.2 + 基线库）
   ├─ [voxnexus] ParakeetQnnEngine.kt → QNN JNI（provider=qnn，HTP v75）
   ├─ OcrEngine.kt → libppocr_jni.so（RapidOCRLite CPU）
   ├─ BundledModels.java（首次启动释放内置模型）
   ├─ ModelStore.java（目录/校验/能力探测/广播请求）
   ├─ AsrController.java（双 ASR 路由/线程/分段流式/QNN 与 CPU 回退）
   └─ Android TTS / AudioRecord / SAF / 文件导出 / 日志
```

关键数据流：
- **文本翻译**：前端 `translateText()` → HyTrans `streamChat()`（SSE）或 VoxTrans `voxTranslateText()`（逐片调用 `Android.voxTranslate`）→ 历史记录 `localStorage`（上限 100 条 + 容量裁剪）。
- **语音输入/对讲**：`AudioRecord` 16 kHz PCM → 录音期间按 ≥5s+0.6s 静音或 10s 硬切分段 → `AsrController` 边录边识别（`asrPartial`）→ 停止后合并 → 翻译 → 可选 TTS。
- **OCR**：相册/拍照 → EXIF 校正 + 最长边 ≤1600 → OCR → 可编辑原文 → 自动翻译 → TXT/MD/DOCX 导出。
- **模型加载**：Gradle 打包内置 assets → 首启 `BundledModels.syncAll()` 原子复制 → `bundledModelsReady` 事件 → 模型列表/引擎自动启动；手动模型通过 SAF 导入并校验大小/魔数/SHA-256。
- **错误处理**：Bridge 统一发 `*Error` 事件 → 前端 toast/卡片状态复原；全局 `crash.log` 轮转记录；`getDiagnostics()` 输出设备、内存、后端、模型、ASR/QNN/OCR 状态与日志尾部。

---

## 4. 模型交付与存储逻辑

| 模型 | 大小 | 交付 | 存储/路径 | 校验 |
|---|---:|---|---|---|
| Hy-MT3-1.8B Q4_K_M | 1286 MB | 手动（HyTrans） | `Android/data/com.hytrans.app/files/models/` | GGUF 魔数 + 大小/SHA |
| Huihui-HY-MT1.5-1.8B abliterated | 1081 MB | 可选手动 | 同上 | GGUF |
| VoxNexus-MT-0.6B Q4_0 | 346 MB | **VoxTrans 内置** | `Android/data/com.hytrans.vox/files/models/` | 内置资产 + 体积；`bundled=true` 不可删 |
| SenseVoice-Small int8 + tokens | 228 MB | **两版本内置** | `Android/data/<pkg>/files/asr/` | 内置资产 + 体积阈值（>50 MB） |
| PP-OCRv6 small det/rec/dict + cls | 32 MB | **两版本内置** | `Android/data/<pkg>/files/ocr/` | 内置资产 + 体积阈值 |
| Parakeet TDT 0.6B v3 Q4_K_M | 463 MB | 可选手动 | `Android/data/<pkg>/files/parakeet/` | GGUF + 大小 ≥400 MB + SHA-256 |
| Parakeet QNN 4 文件 | 596 MB + ~617 MB context | 可选手动（仅 VoxTrans 骁龙 HTP v75） | 内部 `files/parakeet_qnn/` | ELF/大小/四文件齐全；导入前空间预检 |

交付逻辑要点：
- Gradle `syncBundledModels` 每次构建检查 `resources/models/` 并同步到生成 assets（缺失时跳过，CI 可构建轻量包但 `verify-release.sh` 会拒绝缺少内置模型的正式包）。
- 内置模型不覆盖已有有效文件（保留用户手动导入/覆盖的模型）。
- 内置 VoxNexus 模型列表显示「内置」并隐藏删除按钮；`deleteModel()` 原生拒绝删除。
- 许可证：组件许可清单、QNN NOTICE/LICENSE、VoxNexus/PP-OCRv6/SenseVoice 上游许可说明见 `THIRD_PARTY_NOTICES.md` 与 `resources/licenses/`；对外分发内置模型的 APK 前请随附对应许可文本。

---

## 5. 引擎与硬件协同

### 5.1 平台分工
- **骁龙 8 Gen 3**
  - HyTrans：翻译用 Hexagon HTP0（prefill 1083.6 / decode 36.3 t/s）；SenseVoice/OCR/CPU Parakeet 用 CPU；QNN 在 HyTrans 中禁用，避免与 Hexagon 翻译同时占用 HTP。
  - VoxTrans：翻译固定 CPU（0.6B 已经很快）；Parakeet 可选用 QNN HTP v75（热态 ~250 ms/10s，RTF 0.025–0.039，较 CPU 0.13–0.15 提升约 3.5–4.3×），失败自动回退 CPU Parakeet。
- **天玑 9400+**
  - HyTrans 翻译用 KleidiAI armv9.2 CPU 变体（prefill 78–97 / decode 20–22 t/s）；VoxTrans CPU（107–111 tok/s）；SenseVoice/OCR/Parakeet 均 CPU。
  - 天玑 Vulkan 实测明显弱于 KleidiAI CPU；MediaTek NPU 无通用 GGUF/ASR 路径，不采用。
- **GPU**：两平台均不用于核心推理（Adreno OpenCL Q4 输出异常且更慢；Mali Vulkan 慢于 CPU）。

### 5.2 跨 App HTP 互斥协议（v1.9.6+，v1.9.7 修复 loading 竞态）
- VoxTrans `AsrController.loadParakeetEngine()` 在 QNN 初始化前调用 `ModelStore.requestStopHyTransEngine()`（`com.hytrans.app.action.STOP_ENGINE`）并等待 350 ms。
- HyTrans `startServerInternal()` 的 `serverStarter` 在 Hexagon 启动前调用 `ModelStore.requestReleaseVoxQnn()`（`com.hytrans.vox.action.RELEASE_QNN`）并等待 350 ms。
- 接收端：HyTrans 收到 `STOP_ENGINE` 且 `activeBackend=hexagon` 时递增 `serverGen` 再 `stopServerInternal()`，使正在 `loading` 的启动线程因 gen 不匹配直接退出；VoxTrans 收到 `RELEASE_QNN` 时只释放 QNN 实例（保留 CPU 状态）。
- 仅当两个 App 均升级到 1.9.6/1.4.2 以上时自动互斥生效；旧版无接收器，仍显示「勿与 HyTrans Hexagon 同用」提示。

---

## 6. 核心数据总览（均为真机实测/历史记录）

### 6.1 性能
| 项目 | HyTrans | VoxTrans | 说明 |
|---|---:|---:|---|
| 翻译（骁龙） | Hexagon 36.3 t/s；App 0.40–0.44s / 34.4–36.5 tok/s | CPU 0.13–0.85s（46 字句）；内部分码 180–195 t/s | Vox 端到端快约 2.6–4.0× |
| 翻译（天玑） | KleidiAI 20–22 t/s（App 21–22 tok/s） | CPU 107–111 t/s | Vox 端到端快约 3.6–4.9× |
| SenseVoice（CPU） | RTF 0.02–0.03（骁龙/天玑） | 同左 | 中/英/日/韩/粤 |
| Parakeet CPU | RTF ≈ 0.12–0.17（骁龙 4 线程）/0.13–0.16（天玑 6 线程） | 同左 | 25 种欧洲语言 |
| Parakeet QNN（骁龙 HTP v75） | 不启用 | ~250 ms/10s（RTF 0.025–0.039） | 较 CPU 快 3.5–4.3×，文本一致 |
| OCR（PP-OCRv6 small） | 约 0.5s（1000×560 6 行，置信度 100%） | 同左 | CPU 2–4 线程 |

### 6.2 加载/资源
| 项目 | 数值 |
|---|---|
| QNN 首次 context 生成 | 12–28s（历史 27.8s，集成 12.05s），生成 ~617 MB |
| QNN 缓存后加载 | 1.7–2.4s；CPU Parakeet 加载 0.37–0.49s |
| QNN 模型+context | ~1.2 GB 内部存储 |
| 内置模型首次释放 | 模拟缺失验证：VoxTrans 3 文件（VoxNexus/SenseVoice/OCR）与 HyTrans 2 文件（SenseVoice/OCR）SHA-256 与 `resources/models/` 一致 |
| APK 体积 | HyTrans 349 MiB；VoxTrans 740 MiB（含 QNN 运行库 ~86 MiB 与内置模型） |
| 内存 | 空闲系统可用 ~3.2–3.9 GB；HyTrans Hexagon 就绪时 ~1.4–2.0 GB，停止后回到 ~3.2–3.7 GB；VoxTrans 进程 PSS ~150–310 MB |
| 引擎进程 | HyTrans Hexagon 时另有 `libllama_server.so` 子进程；VoxTrans CLI worker 最多 4 个 |

### 6.3 验证结果
- `scripts/ci.sh`：JS 语法 + 双 flavor JVM 单测 + 双 flavor Debug/Release 编译通过。
- `scripts/verify-release.sh`：16 KB ZIP 对齐、APK SHA-256、文档版本/哈希一致、内置模型 assets 存在且 flavor 隔离（HyTrans 不含 VoxNexus）。
- 真机 CDP 冒烟：`hymt ui|translate`、`vox ui|translate` 通过（1.9.7 / 1.4.3）。
- 故障/降级实测见 `docs/RUNTIME_TEST_MATRIX.md`：QNN 缺文件回退 CPU、无 CPU 兜底警告、取消导入、存储预检、跨 App 广播停止（含 loading 竞态验证）。

---

## 7. 防错与可靠性设计清单

1. **模型完整性**：内置资产体积阈值 + `.part` 原子替换；手动导入/下载 GGUF 做魔数、最小体积与 SHA-256 校验；QNN 四文件 ELF/体积校验；失败不覆盖旧模型。
2. **存储保护**：QNN 导入前检查可用空间（已选文件体积 + 650 MB/16 MB 缓存余量）；内置模型释放前按缺失资产大小 + 32 MB 余量预检可用空间，不足时跳过复制并返回错误，前端在模型空列表显示「内置模型释放失败…」，不破坏已有文件。
3. **硬件冲突**：HyTrans 不显示 QNN；跨 App 双向广播互斥 + UI/Toast 提示；HyTrans Hexagon 失败/退出自动回退 CPU；VoxTrans QNN 失败回退 CPU。
4. **单 App 独立性**：对端未安装时跳过跨 App 广播与 350 ms 等待；VoxTrans 不依赖 HyTrans 即可完成翻译/语音/OCR，HyTrans 不依赖 VoxTrans；`getDiagnostics()` 输出 `bundledSynced/bundledError`。
5. **状态一致性**：导入/下载/识别互斥标志（`parakeetQnnImporting`/`asrBusy`/`recording` 等）；取消选择复位进度；删除 QNN 重置引擎并清理缓存。
6. **数据/UI**：历史记录容量裁剪与配额降级；OCR 预览 `[hidden]` 修复；全局 `[hidden]{display:none!important}`；模型空列表给出 variant 化提示；内置模型不可删除。
7. **安全**：网络仅允许 `127.0.0.1` 明文（`network_security_config.xml`）；WebView 关闭 content/file-from-file；R8 保留 JNI/Bridge 规则；跨 App 广播只做停止/释放无害操作。
8. **可诊断**：`crash.log` 轮转、`llama-server.log`/`voxnexus.log`、`getDiagnostics()` 含版本/设备/内存/引擎/模型/ASR/QNN/OCR 状态与日志尾部。

---

## 8. 标准化开发/发布流程

1. 只改 `version.properties` 提升版本（Gradle/构建/校验/关于页统一读取），同步更新 `docs/CHANGELOG.md`。
2. 涉及选型/引擎/硬件/模型交付：更新 `docs/ENGINE_SELECTION.md`、`docs/ARCHITECTURE.md`、`docs/RUNTIME_TEST_MATRIX.md`。
3. 构建与签名：`scripts/build-and-sign.sh`（或 `.ps1`）→ `zipalign -P 16 4` + `apksigner`。
4. 自动化：`scripts/ci.sh`、`scripts/verify-release.sh`；真机 `scripts/smoke/run.js hymt ui|translate`、`vox ui|translate`。
5. 真机回归：HyTrans 翻译/切换后端/OCR/语音；VoxTrans 内置模型/翻译/QNN 导入状态/冲突提示；必要时做故障恢复测试（改名前备份、测试后恢复并校验）。
6. 提交：`git -c user.name="略懂的大龙猫" -c user.email="dalongmao@local" commit ...`，打版本 tag；APK 推送设备 `/sdcard/Download/`。

---

## 9. 当前限制与下一阶段待办

- **天玑真机未连接**：本轮未复测天玑上的新 APK（内置模型释放、QNN 行隐藏、CPU 路由）；代码保持设备无关的 CPU 路径。
- **真实首次安装**：内置模型首次释放通过“移走现有文件”模拟，尚未在备用机做 `pm clear`/全新安装计时与异常中断测试。
- **真实语音触发 QNN 端到端**：跨 App 广播已验证可停止 HyTrans、释放接口可调用；尚未通过真实语音在 VoxTrans 触发 QNN 加载做完整并发回归。
- **QNN 运行期内存峰值**：目前记录模型/context 体积与系统可用内存，未测 QNN 引擎加载后的进程 RSS 峰值。
- **QNN 模型变体范围**：仅 v75 库打包；v79/v81 等未来若需支持要补对应 Stub/Skel 并真机验证。
- **内置模型体积**：APK 增大到约 349 / 740 MiB；若未来需要发布渠道包，需评估 split APK/按需下载策略（当前为离线优先完整包）。
- **许可证分发**：对外公开分发内置模型 APK 前，建议把 `resources/licenses/` 里的完整许可文本也作为合法合规材料随包/随发布页提供。

---

## 10. 文档地图

| 想知道什么 | 看哪里 |
|---|---|
| 阶段全局逻辑/核心数据 | 本文 `docs/DEVELOPMENT_LOGIC.md` |
| 定版方案、真机验收与产物哈希 | `docs/FINAL_REPORT.md` |
| 代码结构、Bridge API、事件协议、内置模型/HTP 广播实现 | `docs/ARCHITECTURE.md` |
| 为什么选这些模型/引擎、否决方案、重评估条件 | `docs/ENGINE_SELECTION.md` |
| 正常/降级/故障/冲突实测矩阵与防错措施 | `docs/RUNTIME_TEST_MATRIX.md` |
| 原生库清单、来源、16 KB 对齐 | `docs/NATIVE_LIBS.md` |
| 骁龙 Hexagon 与 QNN 细节 | `docs/NPU_QNN.md`、`docs/experiments/PARAKET_QNN_BENCH.md` |
| 版本变更记录 | `docs/CHANGELOG.md` |
| 模型资源清单与校验值 | `resources/README.md`、`resources/SHA256SUMS` |
| 第三方许可/来源 | `THIRD_PARTY_NOTICES.md`、`resources/licenses/` |
