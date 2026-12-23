# HyTrans / VoxTrans 架构与接口说明（定版）

> 阶段开发逻辑与核心数据总览见 [DEVELOPMENT_LOGIC.md](DEVELOPMENT_LOGIC.md)。

> 模型、推理引擎与硬件后端（NPU/CPU/GPU）的选型依据、否决方案、实测数据与重评估条件见 [ENGINE_SELECTION.md](ENGINE_SELECTION.md)；正常/降级/故障/冲突场景实测与防误设置见 [RUNTIME_TEST_MATRIX.md](RUNTIME_TEST_MATRIX.md)。

## 1. 总体结构

一套代码通过 Gradle product flavor 产出两个可并存安装的 App：

| Flavor | 应用名 | 包名 | 模型目录 | 引擎 |
|---|---|---|---|---|
| `hymt` | HyTrans 离线翻译 | `com.hytrans.app` | `.../com.hytrans.app/files/models/` | llama.cpp b13368 `llama-server`（CPU + Hexagon NPU） |
| `voxnexus` | VoxTrans 离线翻译 | `com.hytrans.vox` | `.../com.hytrans.vox/files/models/` | VoxNexus MT v0.1.3 CLI 常驻 worker 池（CPU）；可选 QNN Parakeet（骁龙 HTP v75，CPU 兜底） |

```
WebView (assets/www: index.html + app.css + app.js)
        │  window.Android.*（@JavascriptInterface）
        │  window.onNativeEvent(JSON)（emit）
        ▼
MainActivity (Java，按 R.string.variant_mode 分支)
 ├─ [hymt]    llama.cpp llama-server 子进程（127.0.0.1:动态端口，OpenAI 兼容 HTTP + SSE）
 ├─ [voxnexus] libvoxnexus_cli.so 常驻 worker 进程池（stdin/stdout 逐行协议，按 源->目标 缓存）
 ├─ SenseVoiceEngine (Kotlin 对象) → sherpa-onnx JNI → ONNX Runtime CPU（两个 flavor 共用）
 ├─ ParakeetEngine (Kotlin 对象) → libparakeet_jni.so → transcribe.cpp/ggml CPU（可选外语 ASR，两个 flavor 共用，CPU 兜底）
 ├─ [voxnexus] ParakeetQnnEngine (Kotlin 对象) → QNN 版 sherpa-onnx JNI → Hexagon HTP v75（可选外语 ASR，失败/非 v75 回退 CPU）
 ├─ OcrEngine (Kotlin 对象) → libppocr_jni.so → RapidOCRLite v5.0.0a18 CPU（PP-OCRv6 small，两个 flavor 共用）
 ├─ Android TextToSpeech（系统 TTS）
 ├─ AudioRecord 16kHz PCM + 能量 VAD（对讲模式）
 └─ 文件选择/导出/分享/剪贴板/Toast/WakeLock
```

- 无 AndroidX、无第三方 Java 依赖；`android.useAndroidX=false`。
- 界面为纯 HTML/CSS/JS（无构建链、无 CDN），原生只负责能力与状态。
- 完全离线：HyTrans 仅访问本机回环，VoxTrans 通过子进程 stdin/stdout 通信；唯一外网行为是用户主动点击的「下载语音模型」。
- 定版取舍与真机数据见 `FINAL_REPORT.md`。

## 2. 主要文件

| 文件 | 职责 |
|---|---|
| `MainActivity.java` | Activity/WebView 初始化、Bridge、HyTrans llama-server 管理（CPU/Hexagon）、VoxTrans worker 池管理、ASR 录音与识别调度、模型包导入（v1.9.9）、Parakeet QNN 模型导入/删除、对讲事件、TTS、文件 IO、权限（v1.9.3 起统一 `hytrans-io` 线程池并接入崩溃日志） |
| `ModelStore.java` | 模型目录/收集/复制、GGUF/ELF 校验、SHA-256 校验支持；Parakeet QNN 内部目录与能力探测（`parakeetQnnSupported/parakeetQnnReady/parakeetQnnContextReady/parakeetAvailable`）；模型 `bundled` 标记与跨 App HTP 广播请求 |
| `AsrController.java` | 双 ASR 路由、懒加载/保留、长语音分段流式、Parakeet QNN 优先与 CPU 一次性回退（`loadParakeetEngine/recognizeParakeet`）；`resolveEngineForLang` / `prewarmEngine` / `releaseExcept`；并发线程预算接入（CPU 翻译重叠时已加载引擎按新预算降线程重载） |
| `ThreadBudget.java` | 纯逻辑线程预算：`translationThreads(cores,desired)`、`asrThreads(cores,translationThreads,desired,cpuTranslationOverlap)`；串行不扣核、CPU 并发时为 UI 预留 1 核（≥6 核） |
| `MemoryBudget.java` | 纯逻辑内存估算与准入门槛：SenseVoice 512 / Parakeet CPU 800 / Parakeet QNN 1200 / OCR 256 MB；预热预留 512 MB、加载余量 256 MB |
| `AsrRouting.java` | ASR 语言能力/路由纯逻辑（从 `assets/asr_routes.txt` 读取配置），供 `AsrController` 与 JVM 单测使用 |
| `OcrDocxWriter.java` | OCR 译文 DOCX（OOXML ZIP）生成，纯 Java、可单测 |
| `AppLogger.java` | 应用日志追加/轮转/尾部读取与崩溃堆栈格式化（`files/crash.log`） |
| `EngineCapabilities.java` | SoC/加速能力探测（`hytrans.engine.v2`）：`hexagon{available,packaged,htpLib,reason}`、`backends:[cpu,hexagon]`、`cores`、`tuned{threads(经 ThreadBudget),ctx:2048,temperature:0.7,topP:0.6,topK:20,repeatPenalty:1.05,maxTokens:2048}` |
| `HexagonBackend.java` | 骁龙 Hexagon NPU 就绪检查：骁龙 SoC + `libggml-hexagon.so` + `libggml-htp-v*.so` 是否打包 |
| `kotlin/com/hytrans/app/SenseVoiceEngine.kt` | SenseVoice `OfflineRecognizer` 单例封装（init / recognize / reset） |
| `kotlin/com/hytrans/app/ParakeetEngine.kt` | Parakeet TDT 0.6B v3 CPU 封装（nativeOpen/nativeRun/nativeClose，串行调用；模型 16kHz float PCM） |
| `kotlin/com/hytrans/app/ParakeetQnnEngine.kt` | Parakeet TDT 0.6B v3 QNN 封装（`provider="qnn"`、`nemo_transducer`、`OfflineTransducerModelConfig` + `QnnConfig`，`htpPerfMode=true`；>10s 自动按 10s 分块；仅 VoxTrans 骁龙 HTP v75 由 `AsrController` 调用） |
| `kotlin/com/hytrans/app/OcrEngine.kt` | OCR 封装（init/recognize/reset；加载 RapidOCRLite 动态库 `libppocr_jni.so`，输入 RGB 像素返回行级 JSON） |
| `third_party/parakeet_jni/` | JNI 包装源码 + CMake（静态链接 transcribe.cpp v0.6.0 与 ggml；产物 `libparakeet_jni.so` 约 3.2 MB） |
| `third_party/ppocr_jni/` | RapidOCRLite C API 的 JNI 包装 + CMake（`scripts/build-ppocr-jni.sh` 构建；产物 `libppocr_jni.so` 约 1.7 MB） |
| `kotlin/com/k2fsa/sherpa/onnx/*.kt` | sherpa-onnx 2.0.2 Kotlin API（含 Qwen3-ASR 配置定义，但当前未启用） |
| `assets/www/index.html` | 页面结构；`#brandTitle/#brandSub/#aboutTitle/#aboutVersion/#accelCard/#genCard` 供 variant 切换 |
| `assets/www/app.css` | 主题变量、卡片/导航/对讲分屏；末尾 `.variant-voxnexus` 隐藏术语/风格/加速/生成参数等节点 |
| `assets/www/app.js` | 状态存储、变体 UI、SSE 流式/ Vox 逐行调用、文档分块、语音输入、对讲状态机、原生事件分发（OCR 模块已拆至 `ocr.js`）；`translateText(text, opts)` 统一契约：HyTrans 使用 `opts.prompt` 或 `buildPrompt(text, opts.tgtCode)`，VoxTrans 使用 `opts.srcCode/tgtCode`；对讲固定传 `buildIntercomPrompt(text, srcCode, dstCode)`（v1.9.11 修复历史回归） |
| `assets/www/ocr.js` | OCR 页状态与逻辑：模型状态/下载进度、选图/拍照结果、识别文本、自动流式翻译、历史写入、TXT/MD/DOCX 导出 |
| `assets/asr_routes.txt` | ASR 语言与路由单一配置（`sense=`/`parakeet=`）；Java 读取、JS 通过 `getAsrRoutingConfig()` 加载，默认值仅作离线兜底 |
| `version.properties` | 单一版本来源；Gradle、构建脚本、发布校验读取，`getDeviceInfo().versionName` 注入关于页 |
| `src/test/java/com/hytrans/app/*Test.java` | JVM 单测：`AsrRoutingTest`、`OcrDocxWriterTest`、`AppLoggerTest`、`ThreadBudgetTest`、`MemoryBudgetTest` |
| `scripts/smoke/check_runtime.js` | 真机运行时探针：`lastPrewarm` 一致性、OCR 预热/释放、`translationBusy` 并发预算开关（配合 `run.js <hymt\|vox> runtime`） |
| `src/hymt/res/values/strings.xml` | `variant_mode=hymt`、品牌名/副标题 |
| `src/voxnexus/res/values/strings.xml` | `variant_mode=voxnexus`、品牌名/副标题/关于标题 |
| `src/hymt/jniLibs/arm64-v8a/` | 30 个 .so：llama.cpp CPU+Hexagon HTP、KleidiAI 7 变体、sherpa-onnx/ORT、parakeet_jni、ppocr_jni、OpenSSL、libc++ 等 |
| `src/voxnexus/jniLibs/arm64-v8a/` | 23 个 .so：VoxNexus CLI/引擎/llama+ggml CPU 变体、QNN 版 sherpa-onnx/ORT、parakeet_jni/ppocr_jni、5 个 QNN v75 运行库（hymt 仍为 30 个 .so，不含 QNN 库） |

## 3. HyTrans 推理服务（hymt flavor）

- 可执行文件：`ApplicationInfo.nativeLibraryDir/libllama_server.so`（官方 `llama-server` 改名）。
- 启动参数（`Bridge.startServer(modelPath, threads, ctx, optionsJson)`）：
  ```
  libllama_server.so -m <模型路径> --host 127.0.0.1 --port <pickPort()> \
    -c 2048 -t 4 -ngl 0 --device none --jinja --alias hy-mt3 -b 512 -ub 512
  ```
  `LD_LIBRARY_PATH = nativeLibraryDir`、`GGML_BACKEND_PATH = nativeLibraryDir`；stdout/stderr 写入 `files/llama-server.log`。
- 后端（`optionsJson = {"backend":"cpu"|"hexagon"}`）：
  - `cpu`：`-ngl 0 --device none`（防止算子被调度到其他已加载后端）；
  - `hexagon`：`-ngl 99 --device HTP0`，需 `HexagonBackend.isAvailable()`；环境变量 `GGML_HEXAGON_DEVICES=HTP0`、`GGML_HEXAGON_LIBHTP_DIR=nativeLibraryDir`，且 `LD_LIBRARY_PATH` 追加 `/vendor/lib64`（仅此模式，避免天玑厂商旧 libc++ 冲突）。
- 健康检查轮询 `http://127.0.0.1:<port>/health`（500ms × 240）；进程退出由后台线程监控并置 `error`。
- 前端：`streamChat()` 以 `/v1/chat/completions`、`stream:true` 读取 SSE；生成参数来自 `autoTune()`（`EngineCapabilities.tuned`）；`ensureEngineReady()` 等待就绪，失败时 `maybeFallbackEngine()/fallbackEngineToCpu()` 自动切回 CPU。
- 提示词：`buildPrompt()` 按目标语言 + 术语表 + 风格生成；对讲使用 `buildIntercomPrompt()`。

## 4. VoxTrans 推理服务（voxnexus flavor）

- 原生判定：`isVoxVariant()` 读取 `R.string.variant_mode == "voxnexus"`。
- 引擎可执行文件：`nativeLibraryDir/libvoxnexus_cli.so`（VoxNexus 官方 `voxnexus-mt-cli` 改名），模型为 `activeModelPath`（`.gguf`）。
- `Bridge.startServer()`：校验模型文件与 CLI 存在后，不启动 llama-server，仅设置状态：`backend="voxnexus"`、`threads=1`、`ctx=512`、`port=1`、`state=ready`（或 `error`）；`stopServerInternal()` 调用 `stopVoxWorkers()` 关闭全部 worker。
- **worker 池**（`LinkedHashMap<String,VxWorker>`，最多 4 个，键为 `src->tgt`）：
  - 启动命令：`libvoxnexus_cli.so -m <model> -s <src> -t <tgt> --max-input-tokens 512 --max-output-tokens 512`；
  - 环境：`LD_LIBRARY_PATH=nativeLibraryDir`、`GGML_BACKEND_PATH=nativeLibraryDir`；
  - stdin 写入单行文本（`\r/\n` 替换空格、去首尾空白），stdout 读一行译文；stderr 后台线程写入 `files/voxnexus.log` 并记录 `lastError`；
  - 进程退出或空输出视为失败并移除该 worker；超过 4 个时淘汰最旧 worker；所有调用在 `vxLock` 内串行。
- **Bridge**：
  - `getVariant()` 返回 `"hymt"` / `"voxnexus"`；
  - `voxTranslate(text, src, tgt)` 返回 JSON `{ok:true,text}` 或 `{ok:false,error}`；非 voxnexus 版本调用返回不可用错误。
- **JS 调用链**：
  - `applyVariantUI()`：设置 `body.variant-voxnexus`、`document.title`、品牌标题/副标题、关于标题、默认语言（源 `zh-CN`、目标 `en`）、强制 `engineBackend=auto`；隐藏术语表标签/页面、翻译风格、`#accelSection`、`#genSection`、`#engineTuning`、`#glossaryHint`。
  - 语言集合：`VOX_SUPPORTED` 33 项（`ar,bn,cs,de,en,es,fa,fr,gu,he,hi,id,it,ja,km,ko,mr,ms,my,nl,pl,pt,ru,ta,te,th,tr,uk,ur,vi,zh-CN,zh-TW,tl`）；映射 `VOX_CODE_MAP`：`zh-CN→zh-Hans`、`zh-TW→zh-Hant`、`tl→fil`；源语言下拉不再提供「自动识别」。
  - `voxTranslateText(text, {srcCode,tgtCode,signal,onDelta})`：`splitVoxLine()` 按行并按标点切成 ≤120 字符片段（目标为中日韩时片段拼接无空格，否则加空格；保留行间换行）；逐片同步调用 `Android.voxTranslate`，过长错误自动二分重试；每次片段间 `await sleep(0)` 并触发 `onDelta`；返回 `{text, timings:null, usage:null}`。
  - `translateText()` 统一入口：hymt 走 `streamChat(buildPrompt())`，voxnexus 走 `voxTranslateText()`；文本/文档/对讲三处调用都经此入口。
  - Vox 模式下 `startEngine()` 直接以 `{backend:"voxnexus"}` 调用 `Android.startServer(model,1,512,...)`；`maybeFallbackEngine()` 直接返回 false，不触发 CPU 回退逻辑。

## 5. 语音识别（SenseVoice-Small）

- 两个 flavor 共用；模型路径（各 App 独立外部私有目录）：
  - `.../com.hytrans.app/files/asr/{model.int8.onnx,tokens.txt}`
  - `.../com.hytrans.vox/files/asr/{model.int8.onnx,tokens.txt}`
- 引擎：sherpa-onnx 2.0.2，`OfflineSenseVoiceModelConfig(language="auto", useInverseTextNormalization=true)`、`greedy_search`、CPU 4 线程。
- 录音：`AudioRecord(16000, MONO, PCM_16BIT)` → float（`/32768`）→ `SenseVoiceEngine.recognize()`；首次识别懒加载。
- 文件上限：普通语音输入 60 秒；对讲单句最长 20 秒，停顿约 1.1 秒（RMS 阈值 450）自动结束，`asrState`：`requesting → recording → (loading) → processing → idle`。
- **Qwen3-ASR 0.6B**：未接入（实测比 SenseVoice 慢 10–18 倍，详见 `FINAL_REPORT.md` 第 4 节）；sherpa Kotlin API 中保留了配置定义但未使用。

### 5.1 Parakeet TDT 0.6B v3 Q4_K_M（可选外语 ASR，v1.7.0 新增）
- 模型文件：`.../files/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf`（约 463 MB，CC-BY-4.0，25 种欧洲语言，自动检测语言，标点/大小写）。
- 原生引擎：`libparakeet_jni.so`（Ndk r29 交叉编译，静态链接 transcribe.cpp v0.6.0 + ggml CPU，无 Vulkan/Metal/CUDA/OpenMP）。
  - C API：`transcribe_open(model, load_params(backend=CPU), session_params(n_threads=4), &session)` → `transcribe_run(session, pcmFloat, n, runParams?)` → `transcribe_full_text(session)` → `transcribe_close`。
  - 仅接受 16kHz 单声道 float PCM（不做重采样；与现有 AudioRecord 链路一致）；同一 session 不支持并发，JNI 内用 mutex 串行。
  - `runParams.language` 传入源语言提示（仅当属于 Parakeet 25 语种时；否则自动检测）。
- **路由**（`MainActivity.resolveAsrEngine(lang)` 与 JS `resolveAsrRoute(lang)` 保持一致）：
  - `settings.asrEngine = auto`（默认）：中文/粤语/日语/韩语/英语使用 SenseVoice（更快、模型小）；其他 Parakeet 支持的欧洲语言使用 Parakeet（需已安装）；SenseVoice 未安装时可回退 Parakeet。
  - `sensevoice`：优先 SenseVoice；未安装则回退 Parakeet。
  - `parakeet`：东亚洲语言（zh-CN/zh-TW/yue/ja/ko）自动回退 SenseVoice；其他语言用 Parakeet；未安装回退 SenseVoice。
  - 两个 ASR 引擎均按需懒加载并保留已加载实例（不在每次识别时卸载另一个），避免中欧混合对讲/多语种切换时的模型重载抖动；仅在 `onDestroy` 或模型重新导入/下载时释放。
- **请求流程**：JS 在启动语音/对讲前调用 `Android.setAsrEngine(settings.asrEngine)` 与 `Android.setAsrLang(当前说话语言)`；原生在 `prepareAsrRoute()` 中确定 `requestAsrEngine/requestAsrLang`；`recognizePcm()` 按引擎调用并返回 `asrResult.engine`。
- **模型管理 Bridge**：`getParakeetStatus()`、`importParakeetModel()`（SAF 选择 `.gguf`，校验大小 ≥400MB 与 GGUF 魔数，复制到 `files/parakeet/`）、`downloadParakeetModel()`（hf-mirror URL，进度事件）；事件 `parakeetProgress {stage,name,progress,copied,total}`、`parakeetReady {status}`、`parakeetError {error}`。
- **UI（v1.7.1 合并优化，v1.7.2 细化）**：两个语音模型合并为单张「语音识别」卡片：顶部 `#asrRouteBadge` 显示当前模式 + 生效引擎（如「自动 · SenseVoice」）+ 就绪状态，`#asrEngineChips`（自动 / SenseVoice / Parakeet 欧洲）下方 `#asrEngineDetail` 提示当前模式规则；模型行 `#asrModelSense`（`#asrBadge/#asrDetail/#btnAsrDownload/#btnAsrImport`）与 `#asrModelParakeet`（`#parakeetBadge/#parakeetDetail/#btnParakeetDownload/#btnParakeetImport`）显示状态与模型大小，按当前源语言解析出的生效引擎自动高亮 `.active`；未安装的引擎 chip 禁用，设置指向未安装引擎时自动回退到 `auto`；两个进度区共处卡片内。语音浮层 `#voiceEngineLabel` 在打开时显示将使用的引擎。
- **ARMv8.2 优化与兜底（v1.8.0）**：`libparakeet_jni.so` 用 `-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+i8mm+fp16` 编译（DOTPROD/MATMUL_INT8/FP16 检测全部通过）；`libparakeet_jni_base.so` 为 ARMv8-A 基线兜底。`ParakeetEngine` 读取 `/proc/cpuinfo` Features，同时具备 `asimddp/i8mm/asimdhp/fphp` 才加载优化库，否则加载基线库。
- **动态线程（v1.8.0）**：`parakeetThreads()`：≥8 核时高通平台取 4（大小核调度更稳）、其他平台取 6（实测天玑 6 线程更优）；6 核取 4；其余取 2–4。
- **长语音分段流式（v1.8.0，v1.8.1 扩展到双引擎）**：`AsrStreamSession` 在录音期间由 `recordThread` 按“≥5s 且停顿 ≥0.6s 或最长 10s”切块入队；`hytrans-asr-stream` worker 线程边录边调用当前引擎（SenseVoice 或 Parakeet）的 `recognize()` 并发出 `asrPartial {text, mode, side}`；停止时尾部剩余 PCM（≥0.1s）入队并追加结束哨兵，`finishAsrStream` 等待 worker 结束、合并所有片段并发出最终 `asrResult {engine}`（`elapsedMs` 仅统计停止后等待时间；片段拼接时 CJK 韩文/日文/中文相邻不加空格，拉丁文本加空格）。取消/过短录音调用 `cancelAsrStream()` 置 cancelled、清空队列并退出 worker。短语音（<5s）在停止后作为单段识别，行为与旧版一致。
- **细节修复（v1.8.1）**：录满 60 秒时原生主动触发 `stopVoiceInputInternal()`（不再只依赖 WebView 计时器）；`beginRecording` 启动异常时取消流式 worker 并释放 AudioRecord；`startVoiceInputOnMain` 在 `asrBusy` 时拒绝重复触发并提示；partial worker 在取消后不再发出事件。
- **注意**：Parakeet 不支持中文/日文/韩文；pipeline 中先转写原文，再调用现有翻译引擎（Hy-MT3 / VoxNexus）；模型不随 APK 分发。

#### 5.1.1 Parakeet QNN 加速（VoxTrans v1.4.0，骁龙 HTP v75 可选）
- **启用条件**：`ModelStore.parakeetQnnSupportReason()` 要求 `variant_mode == "voxnexus"`、Qualcomm 平台、`Build.SOC_MODEL` 含 `SM8650/SM8635/SM7675`，且 `nativeLibraryDir` 存在 `libQnnHtp.so`、`libQnnHtpPrepare.so`、`libQnnSystem.so`、`libQnnHtpV75Stub.so`、`libQnnHtpV75Skel.so`；HyTrans 返回「仅 VoxTrans 支持 QNN 加速」，天玑/其他骁龙返回原因并走 CPU。
- **目录与校验**：QNN 模型必须放在内部存储 `getFilesDir()/parakeet_qnn/`（linker namespace 不允许外部存储 dlopen）：`libencoder.so`（≥400 MB ELF）、`libdecoder.so`（≥10 MB ELF）、`libjoiner.so`（≥1 MB ELF）、`tokens.txt`（≥10 KB）；`parakeetQnnContextReady()` 检查首次生成的 `encoder.bin`（>10 MB）/`decoder.bin`（>1 MB）/`joiner.bin`（>100 KB）；`parakeetQnnSize()` 统计模型 + 缓存；`parakeetAvailable() = parakeetReady() || (qnnSupported && qnnReady)`。
- **引擎**：`ParakeetQnnEngine.init(modelDir, nativeLibDir, debug=false)` 调 `OfflineRecognizer.prependAdspLibraryPath(libDir)`，配置 `FeatureConfig(16000,80)`、`OfflineTransducerModelConfig(encoder/decoder/joiner, QnnConfig(backendLib=libQnnHtp.so, systemLib=libQnnSystem.so, contextBinary="<dir>/encoder.bin,<dir>/decoder.bin,<dir>/joiner.bin", htpPerfMode=true))`、`tokens`、`provider="qnn"`、`modelType="nemo_transducer"`、`greedy_search`；`recognize()` 对 >10s 音频按 10s 分块（每块独立 stream，拼接去空白）；`reset()` 释放 recognizer。
- **调度与兜底**（`AsrController`）：`loadParakeetEngine()` 在支持且模型就绪且未失败时先发 `onNotice`（首次提示生成 NPU 缓存约 30 秒）并初始化 QNN；若初始化抛错或 `recognize()` 抛错，置 `parakeetQnnFailed=true`、`ParakeetQnnEngine.reset()`、通知「已切换 CPU 兜底」，仅回退一次 CPU `ParakeetEngine`（要求 CPU GGUF 就绪）。`getParakeetBackend()` 返回 `"qnn"/"cpu"/""`，`threadsFor("parakeet")` 在 QNN 模式返回 0；`resolveEngine()` 使用 `modelStore.parakeetAvailable()`。`resetParakeet()` 同时重置 CPU/QNN 与失败标记（重新导入/删除后清除）。
- **防误设置/冲突提醒（v1.4.1，v1.4.2 增强）**：QNN 模型导入前预检内部存储（已选文件体积 + 未生成 context 时 650 MB / 已有 context 时 16 MB 余量），不足直接报错不开始复制；QNN 详情在支持平台固定提示「勿与 HyTrans Hexagon 同用」；无 CPU 兜底模型时徽章显示「已就绪·无兜底」，详情与 `#asrEngineDetail` 均提示未装 CPU 兜底；首次 QNN 加载 Toast 提示已请求停止 HyTrans Hexagon 翻译；加载 QNN 前发送 `com.hytrans.app.action.STOP_ENGINE` 请求 HyTrans 停止 Hexagon 引擎并等待 350 ms，HyTrans 启动 Hexagon 前发送 `com.hytrans.vox.action.RELEASE_QNN` 请求释放 QNN 实例并等待 350 ms；`getDiagnostics()` 追加 `parakeetQnnSupported/qnnReady/qnnContextReady/qnnSize/parakeetBackend` 与 `ocrReady/ocrLoaded/ocrSize`。
- **Bridge/事件**：`getParakeetStatus()` 返回 `ready/cpuReady/loaded/size/name` + `qnnSupported/qnnReady/qnnSize/qnnContextReady/qnnReason/qnnLoaded/backend`；`importParakeetQnnModel()` 打开 `ACTION_OPEN_DOCUMENT`（`*/*`、`EXTRA_ALLOW_MULTIPLE=true`），回调中按文件名匹配 4 个目标文件（`.so` 含 encoder/decoder/joiner，`.txt`/tokens），流式复制到 `.part` 临时文件 → ELF 校验（`.so`）→ 原子改名，缺文件报 `parakeetError`，齐全后删除旧 context、调用 `resetParakeet()` 并发 `parakeetReady`；`deleteParakeetQnnModel()` 后台重置 Parakeet 并清空内部 `parakeet_qnn/` 后发 `parakeetReady`。进度复用 `parakeetProgress {stage:"import",name,progress,copied,total}`；`asrResult`（单次/流式）新增 `backend` 字段。
- **UI**：设置页语音识别卡新增 `#asrModelParakeetQnn`（`#parakeetQnnBadge/#parakeetQnnDetail/#btnParakeetQnnImport/#btnParakeetQnnDelete`），不支持时整体 `hidden`；支持时显示「导入 QNN / 重新导入」与二次确认「删除」，详情显示模型大小、首次加载约 30 秒或 NPU 缓存已生成；`parakeetQnnPreferred()` 仅在支持、QNN 已就绪且未实际回退 CPU（`loaded && backend==="cpu"`）时优先显示 QNN，路由徽章/对讲引擎标签/性能行/语音浮层随之显示「Parakeet QNN」或 CPU 兜底；`parakeetReady()` 兼容旧的 `ready` 与 `cpuReady`。
- **限制**：首次加载生成约 617 MB context（约 12–28 秒），模型 596 MB，合计约 1.2 GB 内部存储；固定 10 秒窗口依赖现有 5s+静音/10s 硬切分段；VoxTrans APK 因 QNN 运行库由约 50 MB 增至约 135 MB；HyTrans 不启用 QNN，SenseVoice QNN 与 RapidOCRLite Vulkan 暂不落地。

### 5.2 OCR 图片翻译（PP-OCRv6 small，v1.9.0 新增）
- 两个 flavor 共用；模型路径：`.../com.hytrans.app/files/ocr/` 与 `.../com.hytrans.vox/files/ocr/`，包含 `PP-OCRv6_det_small.onnx`（9.9 MB）、`PP-OCRv6_rec_small.onnx`（21.2 MB）、`ppocrv6_dict.txt`（75 KB）以及可选的 `ch_ppocr_mobile_v2.0_cls_mobile.onnx`（0.6 MB）。`ModelStore.ocrReady()` 校验 det >5MB、rec >10MB、dict >10KB；cls 可缺省。
- 原生引擎：`libppocr_jni.so`（RapidOCRLite v5.0.0a18 静态链接，纯 C++20，无 ONNX Runtime/OpenCV，Apache-2.0）。`OcrEngine.init(det,rec,dict,clsPath,threads)` 调 `rpocr_create`（`RPOCR_BACKEND_CPU`、`RPOCR_MODEL_PPOCR`、`rec_parallelism=threads`、`use_cls=cls存在?1:0`），线程数 `clamp(cores/2,2,4)`；`recognize(rgb,w,h)` 返回 JSON `{ok,lines:[{text,confidence,x,y,w,h}]}`，行文本按检测顺序换行拼接。
- 图片流程：`Bridge.pickOcrImage()`（SAF `image/*`）或 `Bridge.captureOcrImage()`（拍照）→ `runOcrImage(uri)`（后台线程）：`decodeOcrBitmap(uri,1600)`（EXIF 方向校正 + 最长边 ≤1600 采样）→ `makeOcrPreview`（≤480px JPEG base64 预览）→ 懒加载 OCR 引擎 → ARGB 转 RGB → `OcrEngine.recognize` → 发送 `ocrResult {name,text,lineCount,avgConfidence,elapsedMs,totalMs,width,height,preview}`；期间发送 `ocrState {state:loading|recognizing|idle}`，失败发 `ocrError`。无识别文字时前端隐藏原文/译文卡并提示重试。
- 拍照（v1.9.2，v1.9.3 兜底清理）：`captureOcrImage()` 向 MediaStore 插入临时照片 `Pictures/HyTrans/OCR_yyyyMMdd_HHmmss.jpg`，以 `ACTION_IMAGE_CAPTURE` + `EXTRA_OUTPUT` 调起系统相机（不声明/申请 CAMERA 权限）；成功后在 `runOcrImageFromCamera(uri)` 中识别并在 `finally` 删除临时 MediaStore 记录，取消/启动失败同样清理并发送 `ocrState idle`；无相机应用时发 `ocrError`；App 启动时后台清理超过 24 小时的残留 `OCR_*.jpg`，`onDestroy` 也会清理未完成的 pending Uri。
- 前端 `#tab-doc` 内 `#ocrPane`（v1.9.15 起与文档合并为「文档/OCR」，页内「文档翻译 / 图片 OCR」子标签切换）：源/目标语言选择（复用 `languagesForVariant()`，与主界面 `settings.source/target` 同步；VoxTrans 无「自动识别」）→ 选择图片 → 预览/识别文本可编辑 → 自动调用 `doOcrTranslate()` 流式翻译（`translateText`，可停止）→ 结果写历史 `mode:'ocr'`；支持复制、TTS 朗读、保存 **TXT / MD / DOCX**（`Android.exportText` / `Android.exportOcrDocx`；DOCX 由 `writeOcrDocx` 生成最小 OOXML ZIP：`[Content_Types].xml`、`_rels/.rels`、`word/document.xml`，含标题、原文、译文段落）。
- 模式隔离：`switchTab('ocr')` 兼容映射到「文档/OCR」并选中图片 OCR 子页；切换离开 OCR 子页时调用 `leaveOcrView()` 释放 OCR 引擎，**不再自动卸载** SenseVoice/Parakeet（v1.9.1 调整：性能够用，保留已加载 ASR 模型；`Android.releaseAsrEngines()` 仍保留为手动接口）；离开 OCR 页调用 `Android.releaseOcrEngine()` 释放 OCR 引擎（识别中跳过）。
- 初始界面（v1.9.2）：修复 `.ocr-preview-wrap` 的 `display:flex` 覆盖 `hidden` 导致未选图时显示破图占位框的问题（新增 `.ocr-preview-wrap[hidden]{display:none}`）；选择区新增「拍照」按钮 `#btnOcrCamera` 与提示文案。
- 模型管理：设置页「OCR 模型」卡 `#ocrBadge/#ocrDetail/#btnOcrDownload/#btnOcrImport`；`downloadOcrModel()` 从 ModelScope 顺序下载 4 个文件并发送 `ocrProgress {stage:'download',...}`；`importOcrModel()` 多选 SAF 文件按文件名归位（cls/textline_ori、rec、det、dict/.txt），进度事件 `stage:'import'`，完成发 `ocrReady`；错误发 `ocrError`。

### 5.3 预热、内存准入与并发线程预算（v1.9.17 / v1.4.13 新增）
- **预热**：JS 在进入语音浮层、切到对讲页/对讲切语种/开始对讲录音、OCR 子页时调用 `Android.prewarmAsr(lang)` / `Android.prewarmOcr()`；原生后台线程判断路由（`resolveEngineForLang`，不修改 `langHint`）、跳过录音/识别/导入/模型包安装中，QNN 仅在已有 NPU context 时预热（首次 12–28s 编译不在后台做），内存门槛 `MemoryBudget.canPrewarm`（预留 512 MB）通过后加载；预热成功发 silent 的 `asrReady/parakeetReady/ocrReady`，前端只更新状态不弹 toast。离开 OCR 页或预热期间已离开时释放，不驻留。
- **`onTrimMemory` 与加载前准入**：`RUNNING_CRITICAL/COMPLETE` 触发激进驱逐（OCR → 非当前 ASR → Vox worker 保留 1 个；不碰翻译引擎、不打断录音/识别/OCR 识别中），其余级别触发常规驱逐（OCR、非目标 ASR、多余 worker）；引擎加载前经 `onBeforeEngineLoad` 回调 `ensureAdmission`，可用内存 < 估算需求 + 256 MB 时按同样顺序驱逐但不阻断用户加载；可用内存读取失败（-1）时放行。`getDiagnostics()` 输出 `cores/lastTrimLevel/translationBusy/asrThreadsSense/asrThreadsParakeet/cpuTranslationOverlap/ocrViewActive/lastPrewarm`；`lastPrewarm` 记录最近一次预热的语种/引擎/结果（`ok`、`skip-loaded`、`skip-busy`、`skip-qnn-first`、`skip-mem avail=... required=...`、`skip-inactive`、`skip-not-ready`、`error ...`、`released-left`），供真机冒烟与排查。
- **真机 runtime 冒烟**：`scripts/smoke/check_runtime.js` + `run.js <hymt|vox> runtime`（冷启动）验证上述诊断字段、ASR/OCR 预热结果与 OCR 离开释放、`translationBusy` 上报后的 `cpuTranslationOverlap`（Hexagon=false，CPU/Vox=true）。
- **线程预算**：翻译线程 `ThreadBudget.translationThreads(cores,desired)`（≥8 核最多 4、6 核最多 3、更少 c-2）；ASR 串行取期望值（不扣核），CPU 翻译并发（HyTrans 非 Hexagon / VoxTrans）时 `ThreadBudget.asrThreads` 从总核数扣除翻译线程并为 ≥6 核预留 1 核；Hexagon NPU 翻译不占 CPU 核，不扣减；Parakeet QNN 为 HTP，`threadsFor` 返回 0。翻译忙碌由 JS 经 `Android.setTranslationBusy` 上报（引用计数成对）；已加载 CPU ASR 线程数超过并发预算时，在该引擎下一次识别前重载为低线程（只降不升，避免抖动）。

## 6. TTS / 对讲 / 文档

- **TTS**：`TextToSpeech` + `AudioAttributes(USAGE_MEDIA, CONTENT_TYPE_SPEECH)`；`splitForTts` 按句切块（首块 `QUEUE_FLUSH`、后续 `QUEUE_ADD`）；不支持语言回退默认语音并提示；Manifest `<queries>` 必须保留 `TTS_SERVICE`。
- **对讲模式**：上下分屏（顶部旋转 180°），`Android.startIntercomInput/stop/cancel`；双方语言 `icLangA/icLangB`，相同自动交换；翻译完成写历史并可按开关自动朗读；`icReplayA/B` 重读。
- **文档翻译**：SAF 选 txt/md/docx，原生提取后分块逐段调用 `translateText()`，进度/停止/复制/导出/分享；`ensureEngineReady()` 对两版本通用。
- **滚动**：译文/文档/对讲容器内部滚动（`.output-text` 等），`bindFollowScroll/resetFollowScroll/followScrollBottom` 基于 `dataset.follow`，用户上滑暂停自动跟随。

## 7. Native Bridge API（`window.Android.*`）

| 方法 | 说明 |
|---|---|
| `getVariant()` | 返回 `hymt` / `voxnexus` |
| `getDeviceInfo()` | JSON：SDK/设备/ABI/nativeDir/modelsDir/engineBinary/variant/appName/models/status/版本号/内存 |
| `getRuntimeInfo()` | JSON：当前 App 进程 PSS 内存 `pssMb`、系统可用内存 `availMemMb`、Java 堆上限 `maxHeapMb`（v1.8.3 新增加载性能展示） |
| `getSharedText()` | 接收 `ACTION_SEND` / `ACTION_PROCESS_TEXT` 文本 |
| `startServer(modelPath, threads, ctx, optionsJson)` / `stopServer()` / `getServerStatus()` | 引擎生命周期；`optionsJson` 对 hymt 指定 backend，对 vox 忽略 backend（固定 voxnexus）；状态含 `backend/port/threads/ctx/model/error/alive` |
| `voxTranslate(text, src, tgt)` | VoxNexus 单行同步翻译（仅 voxnexus 版本可用） |
| `setAsrEngine(engine)` / `setAsrLang(lang)` | 设置 ASR 路由模式（auto/sensevoice/parakeet）与当前请求语言提示 |
| `getParakeetStatus()` / `importParakeetModel()` / `downloadParakeetModel()` | Parakeet 外语语音模型状态（含 QNN 字段）、CPU GGUF 导入（SAF）、下载（hf-mirror） |
| `importParakeetQnnModel()` / `deleteParakeetQnnModel()` | 仅 VoxTrans 骁龙 HTP v75：导入 QNN 模型 4 文件（SAF 多选，内部存储）／删除 QNN 模型与 context |
| `getOcrStatus()` / `pickOcrImage()` / `captureOcrImage()` / `downloadOcrModel()` / `importOcrModel()` | OCR 模型状态/相册选图/拍照识别/模型下载/模型导入（SAF 多选）；下载与导入均做 SHA-256 校验 |
| `getAsrRoutingConfig()` | 返回 `assets/asr_routes.txt` 文本，保证 JS 路由表与原生一致 |
| `releaseAsrEngines()` / `releaseOcrEngine()` | 手动释放 SenseVoice+Parakeet（当前 UI 不自动调用）/ 释放 OCR 引擎（OCR 识别中跳过） |
| `getEngineCapabilities()` | SoC/Hexagon 能力、后端可用性与 `tuned` 参数（JSON，`hytrans.engine.v2`） |
| `listModels()` / `importModel()` / `deleteModel(path)` | GGUF 模型管理（单文件导入按流复制并上报进度；删除应用模型目录内文件） |
| `importModelPack()` | 打开 SAF 选择对应 App 的 FullPack zip，后台校验 manifest/设备约束/SHA-256 后一次安装全部模型（v1.9.9） |
| `pickTextFile()` / `exportText(filename, content)` / `exportOcrDocx(filename, source, translation)` | 文档导入与 SAF 导出（.md 用 `text/markdown`；OCR DOCX 生成 OOXML） |
| `getAsrStatus()` / `startVoiceInput()` / `stopVoiceInput()` / `cancelVoiceInput()` | 普通语音输入 |
| `startIntercomInput(side)` / `stopIntercomInput()` / `cancelIntercomInput()` | 对讲录音（带 VAD） |
| `importAsrModel()` / `downloadAsrModel()` | 导入/下载 SenseVoice 模型 |
| `speak(text, lang)` / `stopSpeak()` | 系统 TTS |
| `copyText()` / `shareText()` / `toast()` / `setKeepAwake()` / `openUrl()` | 系统能力 |

## 7.1 工程化配置（v1.9.3 起）
- **模型校验**：OCR 4 个模型、SenseVoice 两文件、Parakeet 模型在下载与导入时均做 SHA-256 校验（常量与 `resources/SHA256SUMS` 一致），校验失败不覆盖已有模型。
- **安全**：`AndroidManifest.xml` 移除全局 `usesCleartextTraffic=true`，改用 `res/xml/network_security_config.xml` 仅允许 `127.0.0.1`/`localhost` 明文（本机推理服务、模型下载均为 HTTPS）；WebView 关闭 `allowContentAccess` 与 `allowFileAccessFromFileURLs`（保留 `allowUniversalAccessFromFileURLs` 供 file 页面访问本机回环）。
- **发布构建**：`buildTypes.release` 开启 R8（`minifyEnabled true` + `shrinkResources true` + `proguard-rules.pro` 保留 Bridge/原生/JNI 类）；支持通过环境变量 `HYTRANS_KEYSTORE`/`HYTRANS_KEYSTORE_PASSWORD`/`HYTRANS_KEY_ALIAS`/`HYTRANS_KEY_PASSWORD` 注入正式签名，未提供时产物为未签名 release。
- **日志**：安装全局 `UncaughtExceptionHandler` 写入轮转文件 `files/crash.log`（≤512KB），`getDiagnostics()` 追加其尾部。
- **线程**：一次性 IO/下载/导入/OCR 任务统一提交到 `hytrans-io` 线程池并在 `onDestroy` 关闭，仅录音/引擎进程等长生命周期线程保留独立 `Thread`。
- **CSS**：全局 `[hidden] { display:none !important; }` 防止局部 `display` 覆盖 `hidden` 再次导致占位元素外露。
- **VoxTrans QNN（v1.4.0）**：QNN 模型固定内部目录、ELF 校验与 context 失效清理；`ParakeetQnnEngine` 异常自动回退 CPU；`QNN 运行库` 仅打入 voxnexus flavor；许可证随 `resources/licenses/qnn/` 与关于页声明同步。

## 8. 原生事件（`window.onNativeEvent(e)`）

| `e.type` | 字段 | 场景 |
|---|---|---|
| `serverStatus` | `status/port/threads/ctx/model/error/alive/backend` | 引擎状态变化（两版本共用） |
| `modelImportProgress` / `modelImportError` / `modelImported` / `modelDeleted` | 进度、模型列表 | 模型管理 |
| `modelPackImported` | `packId/displayName/packVersion/skipped/translationPath/models/asr/ocr/parakeet` | 模型包导入完成，刷新模型/ASR/OCR 状态并自动加载翻译模型 |
| `modelPackError` | `error` | 模型包取消/格式/校验/空间/写入失败提示 |
| `fileText` / `fileTextError` | `name/text` 或 `error` | 文档读取 |
| `exported` / `exportError` | `name` 或 `error` | SAF 导出 |
| `sharedText` | `text` | 分享进入 |
| `asrState` / `asrResult` / `asrError` | 状态、`text/elapsedMs/audioMs/engine/streamed/threads/backend` 或 `error`；对讲附加 `mode:"intercom", side` | 语音识别 |
| `asrProgress` / `asrReady` | 下载进度 / 状态 | SenseVoice 模型下载/就绪 |
| `parakeetProgress` / `parakeetReady` / `parakeetError` | 进度（`stage:"download"/"import",name,progress,copied,total`）、状态、错误 | Parakeet CPU/QNN 模型下载/导入/删除 |
| `asrPartial` | `text`；对讲附加 `mode/side` | Parakeet 长语音分段流式部分结果（语音浮层 `#voicePartial` / 对讲面板实时文本） |
| `ocrState` | `state: loading/recognizing/idle` | OCR 识别阶段（取消选择时也发 `idle` 复位） |
| `ocrProgress` / `ocrReady` / `ocrError` | `stage/name/progress/copied/total`；状态；错误 | OCR 模型下载/导入与错误 |
| `ocrResult` | `name/text/lineCount/avgConfidence/elapsedMs/totalMs/width/height/preview` | OCR 识别结果（前端收到后自动翻译） |

## 9. 前端状态与存储

- `LS_SETTINGS='hytrans.settings.v1'`、`LS_GLOSSARY='hytrans.glossary.v1'`、`LS_HISTORY='hytrans.history.v1'`。
- `settings` 字段：`model, source, target, style, customStyle, theme, autoTranslateVoice, icLangA, icLangB, icAutoSpeak, engineBackend, asrEngine`；`engineBackend` 默认 `auto`（旧值通过 `autoModeV1` 迁移）；`asrEngine` 默认 `auto`（`auto/sensevoice/parakeet`），模型不可用时回退 `auto`。
- 生成参数不再由用户设置：`AUTO_GEN` / `EngineCapabilities.tuned`：`threads=4, ctx=2048, temperature=0.7, topP=0.6, topK=20, repeatPenalty=1.05, maxTokens=2048`。
- `LANGUAGES` 全表 78 项；voxnexus 通过 `languagesForVariant()` 过滤为 33 项；`syncLanguageUI()` / `icSyncLangUI()` 保证选择合法且双方语言不同。
- 对讲状态：`intercom = {phase, side, abort, timer, startAt, last:{A,B}}`；`icApplyPhaseUI()` 同步面板状态与 `setKeepAwake`。
- 历史最多 100 条，并限制单条 `src` ≤12 万字符、`out` ≤40 万字符、总 JSON ≤约 2 MB；超出时裁剪旧记录/长文本，`saveHistory()` 捕获 `QuotaExceededError` 逐级降级，避免 `localStorage` 配额溢出；`renderHistory()` 按 `mode` 显示 文本 / 文档·文件名 / 对讲 / OCR·文件名。
- OCR 状态：`ocrStatus {ready,loaded,size}`、`ocrResult {name,source,translation}`、`ocrPicking/ocrTranslating/ocrTaskBusy`；原生 `getOcrStatus()` 每次读取真实文件与加载状态。
- Parakeet 状态：`parakeetStatus` 含 CPU 与 QNN 字段（`ready/cpuReady/loaded/size/name/qnnSupported/qnnReady/qnnSize/qnnContextReady/qnnReason/qnnLoaded/backend`）；`lastAsrPerf.backend` 记录 `qnn/cpu`。
- **性能展示（v1.8.3）**：推理引擎卡 `#enginePerf` 显示模型加载耗时与上次翻译耗时/tok/s（VoxTrans 无 tok/s 时显示字数）；语音识别卡 `#asrPerf` 显示上次识别引擎/线程/耗时/RTF 或分段实时停止后等待时间与音频时长；模型徽章在首次使用后从「已就绪」变为「已加载」；关于卡 `#aboutMem` 显示 App 进程内存与系统可用内存（进入设置页/启动时刷新，设置页停留每 3s 刷新）。
- **UI 细节（v1.8.5）**：推理引擎/加速后端/生成参数合并为单卡（`#accelSection`/`#genSection`，VoxTrans 隐藏后两者）；ASR 下载/导入按钮处理中禁用并显示 `处理中…`，进度带平均速度与剩余时间估算；对讲页 `#icEngineA/B` 显示每侧识别引擎，不支持当前语言时麦克风禁用并带原因；输出/文档新增「回到底部」按钮（`#btnOutputBottom/#btnDocBottom`）；关于卡新增「第三方许可」弹窗与「复制诊断信息」（Bridge `getDiagnostics()` 含版本/设备/后端/模型/ASR/日志尾部）；`voxnexus.log` 超过 2MB 自动轮转；`prefers-reduced-motion` 关闭过渡动画。
- **OCR 模式（v1.9.0，v1.9.1 保留 ASR，v1.9.2 拍照与初始界面，v1.9.15 合并入「文档/OCR」）**：底部导航「文档/OCR」内 `#ocrPane` 与设置页「OCR 模型」卡；页面含语言卡、`#btnOcrPick/#btnOcrCamera/#ocrFileName/#ocrMeta/#ocrProgressWrap/#ocrPreviewWrap`、可编辑 `#ocrSourceText`、`#ocrResultCard/#ocrOutputText/#btnOcrBottom`、复制/朗读/保存 TXT·MD·DOCX；输出滚动接入 `jumpButtonFor`。进入 OCR 页保留 ASR 已加载状态；未选图时预览区不显示，空识别结果隐藏原文/译文卡并提示。

### 9.1 离线模型包导入与跨 App HTP 互斥（v1.9.9 / v1.4.5）
- **模型交付**：APK 不再内置模型；`resources/packs/` 只保留 `HyTrans-FullPack-1.0.0.zip`（Hy-MT3 + SenseVoice + PP-OCRv6 small + Parakeet CPU）与 `VoxTrans-FullPack-1.0.0.zip`（VoxNexus + SenseVoice + PP-OCRv6 small + Parakeet CPU + Parakeet QNN 4 文件）。每个 zip 根目录首条目为 `manifest.json`（schema、packId、packVersion、appVariants、files[path/kind/target/required/size/sha256，QNN 文件带 deviceConstraints/extraRequiredBytes]），其余为模型文件；`resources/packs/index.json`/`manifests/`/`SHA256SUMS` 由 `scripts/build-model-packs.py` 生成。
- **导入流程**：`Bridge.importModelPack()` → SAF 选择 zip → `importModelPackFromUri(uri)`（后台线程）：
  1. 流式打开 `ZipInputStream`，首条目必须为 `manifest.json`（≤2 MB）；校验 `schema=1`、`appVariants` 包含当前 `variant_mode`。
  2. 逐文件校验路径安全（拒绝绝对路径/`..`/反斜杠）、目标目录合法（models/asr/ocr/parakeet/parakeet_qnn_internal）；`deviceConstraints` 不匹配的文件标记 skip（VoxTrans QNN 在非骁龙 HTP v75 设备跳过，不占内部存储）。
  3. 空间预检：安装文件总大小 + 条件文件 `extraRequiredBytes`（QNN context 650 MB）+ 32 MB 余量。
  4. 解压到目标目录 `.packpart` 临时文件，边写边算 SHA-256 并严格校验 size；跳过条目也校验 size；未知/重复条目报错。全部条目校验通过后删除旧目标并 `renameTo` 原子替换；失败清理 `.packpart`，不破坏旧模型。
  5. 提交后：清理 QNN context（如有 QNN 文件）；重置 AsrController/OcrEngine；停止旧翻译引擎（`serverGen` 递增）并发出 `modelPackImported`（含 `translationPath`、模型/ASR/OCR/Parakeet 状态、skipped 数）。前端刷新状态，设置 `currentModel=translationPath` 并 `startEngine()`。
  6. 进度通过 `modelImportProgress`（name/copied/total/progress）显示；错误走 `modelPackError`；取消发「已取消选择」。
- **兼容与备用**：设置页顶部独立「离线模型包」主卡片与全宽「导入离线模型包」按钮；单文件「导入 GGUF（备用）」及语音/OCR/QNN 单独导入/下载按钮继续保留（高级/修复用）；旧 `BundledModels`/`bundledModelsReady` 已移除；`verify-release.sh` 校验 APK 不含 `assets/bundled/` 且模型包索引仅含两个 FullPack。
- **跨 App HTP 互斥**：`MainActivity` 动态注册导出广播接收器（Android 13+ 使用 `RECEIVER_EXPORTED`）：HyTrans 收到 `com.hytrans.app.action.STOP_ENGINE` 且当前 Hexagon 时先 `serverGen.incrementAndGet()` 再 `stopServerInternal()` + `emitStatus()`；VoxTrans 收到 `com.hytrans.vox.action.RELEASE_QNN` 时调用 `AsrController.releaseParakeetQnn()`。VoxTrans QNN 初始化前请求停止 HyTrans Hexagon（仅对端已安装才发广播并等 350 ms）；HyTrans 启动 Hexagon 前请求释放 VoxTrans QNN（仅对端已安装才等待）。HyTrans 启动线程在创建进程前检查 `gen != serverGen.get()` 退出（v1.9.7 修复 loading 竞态）。

## 10. 权限
- `INTERNET`：WebView 访问本机回环（仅此用途）。
- `RECORD_AUDIO`：语音输入 / 对讲（运行时申请）。
- `WAKE_LOCK`：文档/对讲处理期间保持常亮。
- `res/xml/network_security_config.xml`：仅允许 `127.0.0.1` / `localhost` 明文（本机推理回环），其余流量默认禁止明文。
- Manifest `<queries>`：保留 `TTS_SERVICE`；`uses-native-library`：`libcdsprpc.so`、`libadsprpc.so`。

## 11. 测试要点（改动后自测）
1. HyTrans：中↔英文本、长文本流式、停止；文档 txt/md/docx 翻译/导出；语音输入/对讲/朗读；术语表/风格/历史；加速后端 auto/cpu/hexagon 切换与自动回退。
2. VoxTrans：品牌/标题/关于版本（`VoxTrans` / `v1.4.12`）、语言下拉 33 项且无“自动识别”、术语/风格/加速/生成参数 UI 隐藏、中英互译、超长句切分、对讲与文档路径。
3. 两版本首次启动无模型时提示正常；导入模型后加载成功；`Android/data/<包名>/files/models` 目录由 App 创建（避免 shell 预创建导致不可见）。
4. Parakeet：安装 Q4 模型后设置页显示「已就绪」；源语言德语/法语自动路由 Parakeet，中文/英语自动走 SenseVoice；`asrResult.engine` 与 `voiceEngineLabel` 一致；英文/法/德/西转写正确；未安装时 parakeet chip 禁用。
5. 长语音：Parakeet 说 15s 以上时 `asrPartial` 在录音期间更新预览；停止后很快返回合并结果；取消后无残留 worker 输出。
6. OCR：设置页 OCR 模型显示「已就绪/已加载」；初始 OCR 页不显示破图预览占位；进入 OCR 页不自动卸载 ASR（已加载状态保持）；相册选图与拍照均可识别→自动翻译→保存 TXT/MD/DOCX（DOCX 可被 unzip/Word 打开）；拍照取消/完成均清理临时照片；无文字结果隐藏原文/译文卡并提示；离开 OCR 页后 `getOcrStatus().loaded=false`。
7. 工程检查：`scripts/ci.sh` 或 `./gradlew test` 通过；`node scripts/smoke/run.js hymt ui|translate`、`node scripts/smoke/run.js vox ui` 自动冒烟通过；`scripts/build-ppocr-jni.sh` 固定提交 3ee105a；版本变更只需改 `version.properties`。
8. 构建产物通过 `zipalign -c -P 16 4` 校验，Android 16 无 16KB 对齐弹窗。
9. 对讲翻译：A/B 语言互换后 B 英语→A 中文仍正确；把主界面目标设为英文时对讲仍按对讲双方语言翻译（`node scripts/smoke/run.js hymt|vox intercom`）。
10. 模型包（两版本）：设置页出现「导入模型包」按钮；选择对应 FullPack 后校验/导入成功，模型列表、ASR、OCR、QNN 状态刷新并自动启动翻译模型；错误 App/损坏包/取消/空间不足给出明确错误且不破坏旧模型；VoxTrans 在非骁龙 HTP v75 设备跳过 QNN 文件；替换模型后旧 QNN context 清理；跨 App 广播能停止 HyTrans Hexagon / 释放 Vox QNN。
10. Parakeet QNN（仅 VoxTrans 骁龙 SM8650/SM8635/SM7675）：设置页出现「Parakeet QNN」行，多选导入 4 个文件后显示「已就绪」、删除按钮出现；首次识别提示生成 NPU 缓存约 30 秒并以 `backend:"qnn"` 返回；删除 QNN 模型后 `qnnReady=false` 且 CPU 兜底仍可用；HyTrans 上该行保持隐藏且 `qnnSupported=false`；天玑/其他骁龙显示原因并走 CPU；未装 CPU 兜底时显示「已就绪·无兜底」警告；QNN 详情提示勿与 HyTrans Hexagon 同用；导入前检查内部存储空间。
