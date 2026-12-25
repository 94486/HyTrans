# HyTrans / VoxTrans 架构与接口说明

> 定位：说明代码怎么组织、模块之间怎么调用、前后端（WebView ↔ 原生）约定是什么。  
> 相关文档：开发脉络与取舍见 [DEVELOPMENT_LOGIC.md](DEVELOPMENT_LOGIC.md)、[ENGINE_SELECTION.md](ENGINE_SELECTION.md)、[FINAL_REPORT.md](FINAL_REPORT.md)；实测场景见 [RUNTIME_TEST_MATRIX.md](RUNTIME_TEST_MATRIX.md)；局域网服务见 [LAN_SERVER_DESIGN.md](LAN_SERVER_DESIGN.md)、[LAN_SERVER_API.md](LAN_SERVER_API.md)；许可合规见 [OPEN_SOURCE_REVIEW.md](OPEN_SOURCE_REVIEW.md)。

## 1. 总体结构

一套代码通过 Gradle product flavor 产出两个可并存安装的 App：

| Flavor | 应用名 | 包名 | 模型目录 | 翻译引擎 |
|---|---|---|---|---|
| `hymt` | HyTrans 离线翻译 | `com.hytrans.app` | `.../com.hytrans.app/files/models/` | llama.cpp b13368 `llama-server`（CPU / Hexagon NPU） |
| `voxnexus` | VoxTrans 离线翻译 | `com.hytrans.vox` | `.../com.hytrans.vox/files/models/` | VoxNexus MT v0.1.3 CLI 常驻 worker 池（CPU） |

```
WebView（assets/www：index.html + app.css + app.js + ocr.js）
   │  window.Android.*（@JavascriptInterface）
   │  window.onNativeEvent(JSON)（原生 → 前端事件）
   ▼
MainActivity（按 R.string.variant_mode 区分版本）
 ├─ EngineHost → [hymt]    llama.cpp llama-server 子进程（127.0.0.1 动态端口，OpenAI 兼容 HTTP + SSE）
 │               [voxnexus] libvoxnexus_cli.so 常驻 worker 池（stdin/stdout 逐行，按 源→目标 缓存）
 ├─ AsrController → SenseVoiceEngine（Kotlin）→ sherpa-onnx → ONNX Runtime CPU（两版本共用）
 │                → ParakeetEngine（Kotlin）→ libparakeet_jni.so → transcribe.cpp/ggml CPU（两版本共用）
 │                → [voxnexus] ParakeetQnnEngine（Kotlin）→ sherpa-onnx QNN → Hexagon HTP v75（可选，CPU 兜底）
 ├─ OcrEngine（Kotlin）→ libppocr_jni.so → RapidOCRLite v5.0.0a18 CPU（PP-OCRv6 small）
 ├─ Android TextToSpeech（系统 TTS 朗读）
 ├─ AudioRecord 16 kHz PCM + 能量 VAD（对讲模式）
 ├─ LanServerService → LanGateway → GatewayCore → HyTransBackend / VoxBackend（局域网 API + WebUI）
 └─ 文件选择 / 导出 / 分享 / 剪贴板 / Toast / WakeLock
```

约定：

- 无 AndroidX、无第三方 Java 运行时依赖（`android.useAndroidX=false`）。
- 界面为纯 HTML/CSS/JS，无构建链、无 CDN；原生只提供能力与状态，业务状态大多在前端。
- 完全离线：HyTrans 只访问本机回环，VoxTrans 通过子进程 stdin/stdout 通信；唯一主动联网是用户点击的模型下载与局域网地址枚举（无外部请求）。

## 2. 源文件与职责

### 2.1 前端（`app/src/main/assets/`）

| 文件 | 职责 |
|---|---|
| `www/index.html` | 页面结构：翻译、对讲、文档/OCR、术语、历史、设置、底部导航、各类弹窗。`#brandTitle/#brandSub/#aboutTitle/#aboutVersion/#accelSection/#genSection` 等节点供版本切换 |
| `www/app.css` | 主题变量（浅色/深色）、卡片/导航/对讲分屏/弹窗；`.variant-voxnexus` 规则隐藏术语、风格、加速后端、生成参数等节点 |
| `www/app.js` | 状态存储、变体 UI、SSE 流式与 Vox 逐行调用、文档分块、语音输入、对讲状态机、局域网服务面板、原生事件分发。`translateText(text, opts)` 是文本/文档/对讲的统一入口；对讲固定传入 `prompt: buildIntercomPrompt(...)` |
| `www/ocr.js` | OCR 页：模型状态与进度、选图/拍照、识别文本、自动流式翻译、历史写入、TXT/MD/DOCX 导出 |
| `asr_routes.txt` | ASR 语言与路由的唯一配置（`sense=` / `parakeet=`）；Java 直接读取，JS 经 `getAsrRoutingConfig()` 获取，前端内置集合仅作兜底 |
| `serverweb/{index.html,app.js,style.css}` | 局域网翻译 WebUI（独立静态页面，由网关按路径提供） |

### 2.2 原生（`app/src/main/java/com/hytrans/app/` 与 `kotlin/`）

| 文件 | 职责 |
|---|---|
| `MainActivity.java` | Activity 与 WebView 初始化、导航白名单、`window.Android.*` Bridge、录音与识别调度、模型/语音/OCR 导入导出、FullPack 安装编排、对讲事件、TTS、权限；耗时任务在 `hytrans-io` 线程池执行，离线留 `crash.log` |
| `EngineHost.java` | 进程内唯一的翻译引擎管理者：HyTrans `llama-server` 进程或 VoxTrans CLI worker 池；对外暴露状态、事件、本机忙碌标记；Activity 销毁后仍可被前台服务持有 |
| `EngineCapabilities.java` | SoC/加速探测（`hytrans.engine.v2`）：`hexagon{available,packaged,htpLib,reason}`、`backends:[cpu,hexagon]`、`cores`、`tuned{threads,ctx:2048,temperature:0.7,topP:0.6,topK:20,repeatPenalty:1.05,maxTokens:2048}` |
| `HexagonBackend.java` | 骁龙 Hexagon 就绪检查：骁龙 SoC + `libggml-hexagon.so` + `libggml-htp-v*.so` 是否打包 |
| `AsrController.java` | 双 ASR 的路由、懒加载与保留、长语音分段流式、Parakeet QNN 优先与一次性回退 CPU、并发线程预算重载；`resolveEngineForLang` / `prewarmEngine` / `releaseExcept` |
| `AsrRouting.java` | ASR 语言能力/路由纯逻辑（读 `assets/asr_routes.txt`），供 `AsrController` 与单测使用 |
| `ThreadBudget.java` | 线程预算纯逻辑：`translationThreads` / `asrThreads`；串行不扣核，CPU 翻译并发时为 UI 预留 1 核（≥6 核） |
| `MemoryBudget.java` | 内存估算与准入门槛：SenseVoice 512 / Parakeet CPU 800 / Parakeet QNN 1200 / OCR 256 MB；预热预留 512 MB，加载余量 256 MB |
| `ModelStore.java` | 模型目录、文件收集、GGUF/ELF 与 SHA-256 校验；Parakeet QNN 内部目录与能力判断（`parakeetQnnSupported/Ready/ContextReady`、`parakeetAvailable`）；跨 App HTP 广播请求 |
| `ModelPackPlan.java` / `ModelPackCommitter.java` | FullPack manifest 校验与安装规划（路径穿越、重复、目标目录、大小、SHA 格式、设备约束、跳过、空间估算）/ 落盘提交（旧文件 `.packbak` 备份 → 逐个替换 → 失败回滚） |
| `TransferIO.java` / `HttpDownloader.java` | 流复制 + 节流进度回调 / 统一下载（`.part` 临时文件、超时、重定向、校验、清理） |
| `DocxReader.java` / `OcrDocxWriter.java` | `.docx` 正文提取（32 MB 上限）/ OCR 译文 DOCX（最小 OOXML ZIP） |
| `AppLogger.java` | 日志追加、轮转、尾部读取与崩溃堆栈格式化（`files/crash.log`） |
| `ServerLanguages.java` / `ServerPrompt.java` / `VoxTextChunker.java` | 局域网服务端语言表与校验 / 提示词构建（与前端 `buildPrompt` 同语义）/ Vox 切片与拼接规则（与前端 `splitVoxLine` 同语义） |
| `LanConfig.java` / `NetworkAddresses.java` | 局域网配置持久化（`SharedPreferences("lan_server")`）/ 枚举本机私网 IPv4 地址 |
| `MiniHttpServer.java` | 最小 HTTP/1.1 子集：单请求连接、有界连接线程池、请求头/体大小与读取超时、慢客户端写看门狗 |
| `GatewayCore.java` | 调度核心：有界队列 + 单 Dispatcher；本机空闲才出队，本机开始忙碌时抢占；超时/取消/停止 |
| `HyTransBackend.java` / `VoxBackend.java` | 上游实现：本机 `llama-server` SSE / `EngineHost` Vox worker 分片 |
| `LanGateway.java` | 鉴权、参数校验、`/v1/*` 路由、WebUI 静态资源 |
| `LanServerService.java` | 前台服务：通知、WakeLock/WifiLock、空闲 30 分钟自动停止、网络地址刷新、状态快照 |
| `kotlin/com/hytrans/app/SenseVoiceEngine.kt` | SenseVoice `OfflineRecognizer` 单例封装（init / recognize / reset） |
| `kotlin/com/hytrans/app/ParakeetEngine.kt` | Parakeet CPU 封装（JNI `nativeOpen/Run/Close`，串行调用，16 kHz float PCM） |
| `kotlin/com/hytrans/app/ParakeetQnnEngine.kt` | Parakeet QNN 封装（`provider="qnn"`、`nemo_transducer`、`htpPerfMode=true`；>10s 自动 10s 分块；仅 VoxTrans 骁龙 HTP v75 由 `AsrController` 调用） |
| `kotlin/com/hytrans/app/OcrEngine.kt` | OCR 封装（init / recognize / reset；输入 RGB 像素返回行级 JSON） |
| `kotlin/com/k2fsa/sherpa/onnx/*.kt` | sherpa-onnx 2.0.2 Kotlin API（含 Qwen3-ASR 配置定义，当前未启用） |
| `third_party/parakeet_jni/` | Parakeet JNI 包装 + CMake（静态链接 transcribe.cpp v0.6.0 与 ggml） |
| `third_party/ppocr_jni/` | RapidOCRLite C API 的 JNI 包装 + CMake |
| `src/test/java/com/hytrans/app/*Test.java` | JVM 单测：`AsrRoutingTest`、`OcrDocxWriterTest`、`AppLoggerTest`、`ThreadBudgetTest`、`MemoryBudgetTest`、`TransferIOTest`、`HttpDownloaderTest`、`DocxReaderTest`、`ModelPackPlanTest`、`ModelPackCommitterTest` |

### 2.3 资源与原生库

| 路径 | 说明 |
|---|---|
| `src/hymt/res/values/strings.xml` | `variant_mode=hymt`、品牌名/副标题 |
| `src/voxnexus/res/values/strings.xml` | `variant_mode=voxnexus`、品牌名/副标题/关于标题 |
| `src/hymt/jniLibs/arm64-v8a/` | 30 个 `.so`：llama.cpp CPU + Hexagon HTP、KleidiAI 7 变体、sherpa-onnx/ORT、parakeet_jni、ppocr_jni、OpenSSL、libc++ 等 |
| `src/voxnexus/jniLibs/arm64-v8a/` | 23 个 `.so`：VoxNexus CLI/引擎/llama+ggml CPU 变体、QNN 版 sherpa-onnx/ORT、parakeet_jni/ppocr_jni、5 个 QNN v75 运行库（不含 OpenSSL 与 KleidiAI） |
| `version.properties` | 唯一版本号来源；Gradle、构建脚本、发布校验与关于页（`getDeviceInfo().versionName`）共用 |

## 3. 翻译引擎

### 3.1 HyTrans（`hymt`）

- 可执行文件：`nativeLibraryDir/libllama_server.so`（官方 `llama-server` 改名）。
- 启动参数（`Bridge.startServer(modelPath, threads, ctx, optionsJson)`）：

  ```
  libllama_server.so -m <模型路径> --host 127.0.0.1 --port <pickPort()> \
    -c 2048 -t 4 -ngl 0 --device none --jinja --alias hy-mt3 -b 512 -ub 512
  ```

  `LD_LIBRARY_PATH`、`GGML_BACKEND_PATH` 指向 `nativeLibraryDir`；stdout/stderr 写入 `files/llama-server.log`。

- 后端（`optionsJson = {"backend":"cpu"|"hexagon"}`）：
  - `cpu`：`-ngl 0 --device none`（防止算子被调度到其他已加载后端）；
  - `hexagon`：`-ngl 99 --device HTP0`，需 `HexagonBackend.isAvailable()`；环境变量 `GGML_HEXAGON_DEVICES=HTP0`、`GGML_HEXAGON_LIBHTP_DIR=nativeLibraryDir`，且 `LD_LIBRARY_PATH` 追加 `/vendor/lib64`（仅此模式，避免天玑厂商旧 libc++ 干扰）。
- 健康检查轮询 `http://127.0.0.1:<port>/health`（500 ms × 240）；进程退出由后台线程监控并置 `error`。
- 前端：`streamChat()` 调 `/v1/chat/completions`（`stream:true`）读 SSE；生成参数取 `autoTune()`（`EngineCapabilities.tuned`）；`ensureEngineReady()` 等待就绪，启动/运行失败由 `maybeFallbackEngine()` → `fallbackEngineToCpu()` 自动切回 CPU（每轮只回退一次）。

### 3.2 VoxTrans（`voxnexus`）

- 版本判定：`isVoxVariant()` 读取 `R.string.variant_mode == "voxnexus"`；前端用 `Android.getVariant()` 与 `body.variant-voxnexus`。
- 可执行文件：`nativeLibraryDir/libvoxnexus_cli.so`（官方 `voxnexus-mt-cli` 改名），模型为 `activeModelPath`（`.gguf`）。
- `Bridge.startServer()`：只校验模型与 CLI 存在，不启动 llama-server；状态置为 `backend="voxnexus"`、`threads=1`、`ctx=512`、`port=1`、`state=ready`（或 `error`）。`stopServerInternal()` 调 `stopVoxWorkers()` 关闭全部 worker。
- **worker 池**（`LinkedHashMap<String, VxWorker>`，最多 4 个，键为 `src->tgt`）：
  - 命令：`libvoxnexus_cli.so -m <model> -s <src> -t <tgt> --max-input-tokens 512 --max-output-tokens 512`；
  - 环境同上；stdin 写入单行文本（`\r/\n` 替换空格、去首尾空白），stdout 读一行译文；stderr 后台线程写 `files/voxnexus.log` 并记录 `lastError`；
  - 进程退出或空输出视为失败并移除该 worker；超过 4 个淘汰最旧；调用在 `vxLock` 内串行。
- **Bridge**：`getVariant()` 返回 `"hymt"` / `"voxnexus"`；`voxTranslate(text, src, tgt)` 返回 `{ok:true,text}` 或 `{ok:false,error}`。
- **前端调用链**：
  - `applyVariantUI()`：设置 `body.variant-voxnexus`、`document.title`、品牌标题/副标题、关于卡标题，默认源 `zh-CN` / 目标 `en`，强制 `engineBackend=auto`；隐藏术语表标签与页面、翻译风格、`#accelSection`、`#genSection`、`#engineTuning`、`#glossaryHint`。
  - 语言：`VOX_SUPPORTED` 33 项；映射 `VOX_CODE_MAP`：`zh-CN→zh-Hans`、`zh-TW→zh-Hant`、`tl→fil`；源语言不提供「自动识别」。
  - `voxTranslateText(text, {srcCode,tgtCode,signal,onDelta})`：`splitVoxLine()` 按行并按标点切成 ≤120 字符片段（目标为中日韩时不加空格拼接，否则加空格；保留行间换行）；逐片同步调 `Android.voxTranslate`，「过长」类错误自动二分重试；片段间 `await sleep(0)` 并回调 `onDelta`；返回 `{text, timings:null, usage:null}`。
  - `translateText()`：hymt 走 `streamChat(buildPrompt())`，voxnexus 走 `voxTranslateText()`；文本/文档/对讲统一经此入口。

## 4. 语音识别

### 4.1 模型、路由与录音

- 两版本共用；模型目录各自独立：`Android/data/<包名>/files/asr/{model.int8.onnx,tokens.txt}`、`.../files/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf`。
- SenseVoice：sherpa-onnx 2.0.2，`OfflineSenseVoiceModelConfig(language="auto", useInverseTextNormalization=true)`、`greedy_search`、CPU 4 线程，模型约 229 MB。
- 录音：`AudioRecord(16000, MONO, PCM_16BIT)` → float（`/32768`）→ `SenseVoiceEngine.recognize()`；首次识别懒加载。
- 时长限制：普通语音输入 60 秒；对讲单句最长 20 秒，停顿约 1.1 秒（RMS 阈值 450）自动结束。`asrState`：`requesting → recording → (loading) → processing → idle`。
- 路由（`AsrRouting` 与 JS `resolveAsrRoute` 一致）：
  - `auto`（默认）：中文/粤语/日语/韩语/英语用 SenseVoice；其他 Parakeet 支持的欧洲语言用 Parakeet（需已安装）；SenseVoice 未安装可回退 Parakeet。
  - `sensevoice`：优先 SenseVoice，未安装回退 Parakeet。
  - `parakeet`：东亚语言（zh-CN/zh-TW/yue/ja/ko）回退 SenseVoice；其他用 Parakeet；未安装回退 SenseVoice。
  - 两个引擎按需懒加载并保留已加载实例（仅 `onDestroy` 或模型重新导入/下载时释放），避免多语种切换抖动。
- 请求流程：JS 在启动语音/对讲前调 `Android.setAsrEngine(...)` / `setAsrLang(当前说话语言)`；原生 `prepareAsrRoute()` 确定 `requestAsrEngine/requestAsrLang`；`recognizePcm()` 按引擎调用并在 `asrResult.engine` 返回实际引擎。
- Qwen3-ASR 0.6B 未接入（实测比 SenseVoice 慢 10–18 倍，Kotlin API 中保留配置定义但未使用）。

### 4.2 Parakeet TDT 0.6B v3（可选外语引擎）

- CPU 后端：`libparakeet_jni.so`（NDK r29 静态编译 transcribe.cpp v0.6.0 + ggml CPU，无 Vulkan/Metal/CUDA/OpenMP）；同一 session 不支持并发，JNI 内用 mutex 串行；`runParams.language` 仅在属于 25 个语种时作为提示传入。
- 优化库选择：`libparakeet_jni.so` 用 `-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+i8mm+fp16` 构建，`libparakeet_jni_base.so` 为 ARMv8-A 基线；`ParakeetEngine` 读取 `/proc/cpuinfo` Features，同时具备 `asimddp/i8mm/asimdhp/fphp` 才加载优化库。
- 线程：`parakeetThreads()`——≥8 核时高通取 4、其他平台取 6；6 核取 4；其余 2–4。
- 长语音分段流式：`AsrStreamSession` 在录音期间按「≥5s 且停顿 ≥0.6s 或最长 10s」切块入队；后台 worker 边录边识别并发出 `asrPartial {text, mode, side}`；停止时剩余 PCM（≥0.1s）入队并追加结束哨兵，`finishAsrStream` 等待合并并发出最终 `asrResult`（`elapsedMs` 只统计停止后的等待；拼接时 CJK 相邻不加空格，拉丁加空格）。取消/过短录音走 `cancelAsrStream()`。短语音（<5s）仍在停止后一次性识别。
- 注意：Parakeet 不支持中文/日文/韩文；识别结果再交翻译引擎。

### 4.3 Parakeet QNN（仅 VoxTrans，骁龙 HTP v75）

- 启用条件：`ModelStore.parakeetQnnSupportReason()` 要求 `variant_mode == "voxnexus"`、Qualcomm 平台、`Build.SOC_MODEL` 含 `SM8650/SM8635/SM7675`，且 `nativeLibraryDir` 存在 `libQnnHtp.so`、`libQnnHtpPrepare.so`、`libQnnSystem.so`、`libQnnHtpV75Stub.so`、`libQnnHtpV75Skel.so`。HyTrans 返回「仅 VoxTrans 支持 QNN 加速」。
- 模型与缓存：必须放在内部 `getFilesDir()/parakeet_qnn/`（linker namespace 不允许外部存储 dlopen）：`libencoder.so`（≥400 MB ELF）、`libdecoder.so`（≥10 MB ELF）、`libjoiner.so`（≥1 MB ELF）、`tokens.txt`（≥10 KB）；首次加载生成 `encoder.bin`（>10 MB）/`decoder.bin`（>1 MB）/`joiner.bin`（>100 KB），合计约 617 MB。
- 引擎：`ParakeetQnnEngine.init(modelDir, nativeLibDir)` 调 `OfflineRecognizer.prependAdspLibraryPath`，配置 `FeatureConfig(16000,80)`、`QnnConfig(backendLib=libQnnHtp.so, systemLib=libQnnSystem.so, contextBinary="<dir>/encoder.bin,<dir>/decoder.bin,<dir>/joiner.bin", htpPerfMode=true)`、`provider="qnn"`、`modelType="nemo_transducer"`、`greedy_search`；`recognize()` 对 >10s 音频按 10s 分块。
- 调度与兜底（`AsrController`）：初始化前先提示首次生成缓存约 30 秒并发 `onNotice`；初始化或识别抛错时置 `parakeetQnnFailed=true`、释放 QNN，仅回退一次 CPU `ParakeetEngine`（要求 CPU GGUF 就绪）。`getParakeetBackend()` 返回 `"qnn"/"cpu"/""`；QNN 模式下 `threadsFor("parakeet")` 返回 0。`resetParakeet()` 同时清空 CPU/QNN 与失败标记。
- 防误与互斥：导入前预检内部存储（模型体积 + 未生成 context 时 650 MB / 已有 context 时 16 MB 余量）；无 CPU 兜底时徽章显示「已就绪·无兜底」并在详情与 `#asrEngineDetail` 警告；QNN 详情固定提示「勿与 HyTrans Hexagon 同用」；加载前发 `com.hytrans.app.action.STOP_ENGINE` 并等 350 ms，HyTrans 启动 Hexagon 前发 `com.hytrans.vox.action.RELEASE_QNN` 并等 350 ms。
- 限制：固定 10 秒窗口依赖现有分段；模型 596 MB + 缓存 617 MB 占内部存储约 1.2 GB；VoxTrans APK 因 QNN 运行库约 135 MiB；HyTrans 不启用 QNN。

### 4.4 预热、内存准入与线程预算

- **预热**：JS 在进入语音浮层、切到对讲页/对讲切语种/开始对讲录音、OCR 子页时调 `Android.prewarmAsr(lang)` / `prewarmOcr()`；原生在后台判断路由（不修改 `langHint`），跳过录音/识别/导入/安装中；QNN 仅在已有 NPU context 时预热；内存门槛（`MemoryBudget.canPrewarm`，预留 512 MB）通过后加载；预热成功发 silent 的 `asrReady/parakeetReady/ocrReady`，前端只更新状态不弹 toast。离开 OCR 页或预热期间已离开时释放。
- **`onTrimMemory` 与加载准入**：`RUNNING_CRITICAL/COMPLETE` 激进驱逐（OCR → 非当前 ASR → Vox worker 保留 1 个；不碰翻译引擎，不打断录音/识别/OCR 识别中），其余级别常规驱逐。引擎加载前经 `onBeforeEngineLoad` → `ensureAdmission`：可用内存 < 估算需求 + 256 MB 时按同序驱逐但不阻断用户加载；内存读取失败（-1）放行。
- **诊断字段**：`cores/lastTrimLevel/translationBusy/asrThreadsSense/asrThreadsParakeet/cpuTranslationOverlap/ocrViewActive/lastPrewarm`；`lastPrewarm` 取值为 `ok`、`skip-loaded`、`skip-busy`、`skip-qnn-first`、`skip-mem avail=… required=…`、`skip-inactive`、`skip-not-ready`、`error …`、`released-left`。
- **线程预算**：翻译线程 `ThreadBudget.translationThreads(cores, desired)`（≥8 核最多 4，6 核最多 3，更少 `c-2`）；ASR 串行时取期望值，CPU 翻译并发（HyTrans 非 Hexagon / VoxTrans）时 `ThreadBudget.asrThreads` 从总核数扣除翻译线程并为 ≥6 核预留 1 核；Hexagon 翻译不占 CPU 核，不扣减；Parakeet QNN 为 HTP，`threadsFor` 返回 0。前端经 `Android.setTranslationBusy` 引用计数上报忙碌；已加载 CPU ASR 超预算时在该引擎下次识别前降线程重载（只降不升）。
- **真机探针**：`scripts/smoke/check_runtime.js` + `run.js <hymt|vox> runtime`（冷启动）校验上述字段、ASR/OCR 预热与 OCR 离开释放、`translationBusy` 上报后的 `cpuTranslationOverlap`。

## 5. OCR 图片翻译（PP-OCRv6 small）

- 模型目录：`.../files/ocr/`，含 `PP-OCRv6_det_small.onnx`（9.9 MB）、`PP-OCRv6_rec_small.onnx`（21.2 MB）、`ppocrv6_dict.txt`（75 KB）、可选 `ch_ppocr_mobile_v2.0_cls_mobile.onnx`（0.6 MB）。`ModelStore.ocrReady()` 校验 det >5 MB、rec >10 MB、dict >10 KB。
- 引擎：`libppocr_jni.so`（RapidOCRLite v5.0.0a18 静态链接，纯 C++20，无 ONNX Runtime/OpenCV）；`OcrEngine.init(det, rec, dict, clsPath, threads)` 调 `rpocr_create`（`RPOCR_BACKEND_CPU`、`RPOCR_MODEL_PPOCR`、`rec_parallelism=threads`、`use_cls` 按 cls 是否存在），线程数 `clamp(cores/2, 2, 4)`；`recognize(rgb, w, h)` 返回 `{ok, lines:[{text,confidence,x,y,w,h}]}`，行文本按检测顺序换行拼接。
- 图片入口：`Bridge.pickOcrImage()`（SAF `image/*`）或 `captureOcrImage()`（`ACTION_IMAGE_CAPTURE` + MediaStore 临时照片 `Pictures/HyTrans/OCR_yyyyMMdd_HHmmss.jpg`，不申请 CAMERA 权限；识别后在 `finally` 删除临时记录，启动时清理 24 小时前残留）。
- 识别流程（后台线程）：`decodeOcrBitmap(uri, 1600)`（EXIF 方向校正 + 最长边 ≤1600）→ `makeOcrPreview`（≤480 px JPEG base64）→ 懒加载 OCR 引擎 → ARGB 转 RGB → `OcrEngine.recognize` → 发 `ocrResult {name,text,lineCount,avgConfidence,elapsedMs,totalMs,width,height,preview}`；期间发 `ocrState {loading|recognizing|idle}`，失败发 `ocrError`；无识别文字时前端隐藏原文/译文卡并提示重试。
- 前端：`#tab-doc` 内 `#docSubTabs` 切换「文档翻译 / 图片 OCR」；OCR 子页含语言卡（与主界面 `settings.source/target` 同步，VoxTrans 无「自动识别」）、选图/拍照、可编辑识别文本、自动流式翻译（可停止）、结果卡片（复制、朗读、保存 TXT/MD/DOCX）；OCR 结果写历史 `mode:'ocr'`。DOCX 由 `OcrDocxWriter` 生成最小 OOXML ZIP（`[Content_Types].xml`、`_rels/.rels`、`word/document.xml`，含标题、原文、译文）。
- 模式隔离：进入 OCR 子页不卸载 SenseVoice/Parakeet（保留已加载 ASR）；离开 OCR 子页调 `leaveOcrView()` → `Android.releaseOcrEngine()` 释放 OCR 引擎（识别中跳过）。`releaseAsrEngines()` 保留为手动释放接口，界面不自动调用。
- 模型管理：`downloadOcrModel()` 从 ModelScope 顺序下载 4 个文件并发 `ocrProgress`；`importOcrModel()` SAF 多选按文件名归位（cls/textline_ori、rec、det、dict/.txt）；两者均做 SHA-256 校验，失败不覆盖旧模型，完成发 `ocrReady`。

## 6. TTS / 对讲 / 文档 / 滚动

- **TTS**：`TextToSpeech` + `AudioAttributes(USAGE_MEDIA, CONTENT_TYPE_SPEECH)`；`splitForTts` 按句切块（首块 `QUEUE_FLUSH`、后续 `QUEUE_ADD`）；不支持目标语言时先同语系回退（`zh-TW/zh-HK/yue → zh-CN/zh`、`en-GB → en-US/en`），仍失败则枚举 `getEngines()` 尝试其他已安装语音引擎，全部不可用才提示；`ttsSeq` 丢弃过期回调；Manifest `<queries>` 必须保留 `TTS_SERVICE`。
- **对讲模式**：上下分屏（顶部面板旋转 180°），`Android.startIntercomInput(side)` / `stopIntercomInput()` / `cancelIntercomInput()`；双方语言 `icLangA/icLangB`，相同自动交换；`intercom.phase`：`idle → requesting → recording → transcribing → translating → idle`；翻译完成写历史并按开关自动朗读；`icReplayA/B` 重读。每次录音有 epoch 令牌，取消或切换后迟到的 `asrResult/asrError` 被丢弃（原生 `voiceEpoch` + 前端 phase 双重守卫）。
- **文档翻译**：SAF 选 txt/md/docx；`splitChunks()` 按空行分段、按句末标点切分，每块 ≤1100 字符，过短尾块并入上一块；原生提取文本（`DocxReader`，32 MB 上限）后前端逐块调用 `translateText()`，支持进度、停止、复制、导出、分享；单块失败只标记该块。
- **滚动**：译文/文档/对讲容器内部滚动；`bindFollowScroll/resetFollowScroll/followScrollBottom` 基于 `dataset.follow`，容器在底部时自动跟随流式输出，用户上滑后暂停并显示「回到底部」（`#btnOutputBottom/#btnDocBottom/#btnOcrBottom`）。

## 7. Native Bridge API（`window.Android.*`）

| 分组 | 方法 | 说明 |
|---|---|---|
| 基础 | `getVariant()` | 返回 `hymt` / `voxnexus` |
| 基础 | `getDeviceInfo()` | JSON：SDK/设备/ABI/nativeDir/modelsDir/engineBinary/variant/appName/author/models/status/versionName/versionCode/maxMemoryMb 等 |
| 基础 | `getRuntimeInfo()` | JSON：App 进程 `pssMb`、系统可用 `availMemMb`、`maxHeapMb` |
| 基础 | `getDiagnostics()` | 诊断文本：版本/设备/内存/引擎/ASR/OCR/QNN/预热/TTS/局域网/日志尾部 |
| 基础 | `getSharedText()` | 接收 `ACTION_SEND` / `ACTION_PROCESS_TEXT` 文本 |
| 引擎 | `startServer(modelPath, threads, ctx, optionsJson)` / `stopServer()` / `getServerStatus()` | 引擎生命周期；`optionsJson` 对 hymt 指定 backend，对 vox 忽略；状态含 `backend/port/threads/ctx/model/error/alive` |
| 引擎 | `voxTranslate(text, src, tgt)` | VoxNexus 单行同步翻译（仅 voxnexus） |
| 引擎 | `getEngineCapabilities()` | SoC/Hexagon 能力、后端可用性与 `tuned` 参数（`hytrans.engine.v2`） |
| 引擎 | `setTranslationBusy(bool)` | 前端翻译忙碌引用计数，供 ASR 线程预算与局域网网关让位 |
| 模型 | `listModels()` / `importModel()` / `deleteModel(path)` | GGUF 模型管理（单文件导入流式复制并上报进度） |
| 模型 | `importModelPack()` | SAF 选择对应 FullPack zip，后台校验后一次安装全部模型 |
| ASR | `setAsrEngine(engine)` / `setAsrLang(lang)` | ASR 路由模式（auto/sensevoice/parakeet）与当前请求语言 |
| ASR | `getAsrStatus()` / `startVoiceInput()` / `stopVoiceInput()` / `cancelVoiceInput()` | 普通语音输入 |
| ASR | `startIntercomInput(side)` / `stopIntercomInput()` / `cancelIntercomInput()` | 对讲录音（带 VAD） |
| ASR | `importAsrModel()` / `downloadAsrModel()` | 导入 / 下载 SenseVoice 模型 |
| ASR | `getParakeetStatus()` / `importParakeetModel()` / `downloadParakeetModel()` | Parakeet 状态（含 QNN 字段）、CPU GGUF 导入（SAF）/ 下载（hf-mirror） |
| ASR | `importParakeetQnnModel()` / `deleteParakeetQnnModel()` | 仅 VoxTrans 骁龙 HTP v75：导入 QNN 4 文件 / 删除模型与缓存 |
| ASR | `getAsrRoutingConfig()` | 返回 `assets/asr_routes.txt` 文本 |
| ASR | `prewarmAsr(lang)` / `prewarmOcr()` / `releaseAsrEngines()` / `releaseOcrEngine()` | 预热与释放 |
| OCR | `getOcrStatus()` / `pickOcrImage()` / `captureOcrImage()` / `downloadOcrModel()` / `importOcrModel()` | OCR 状态 / 相册选图 / 拍照 / 下载 / 多选导入 |
| 文件 | `pickTextFile()` / `exportText(filename, content)` / `exportOcrDocx(filename, source, translation)` | 文档导入与 SAF 导出（`.md` 用 `text/markdown`） |
| 系统 | `speak(text, lang)` / `stopSpeak()` | 系统 TTS |
| 系统 | `copyText()` / `shareText()` / `toast()` / `setKeepAwake()` / `openUrl()` | 系统能力 |
| 局域网 | `getLanServerStatus()` / `setLanServerEnabled(bool)` / `regenerateLanToken()` / `setLanServerPort(port)` / `setLanIdleStopMin(min)` | 局域网服务状态与开关（见第 11 节） |

## 8. 原生事件（`window.onNativeEvent(e)`）

| `e.type` | 字段 | 场景 |
|---|---|---|
| `serverStatus` | `status/port/threads/ctx/model/error/alive/backend` | 引擎状态变化（两版本共用） |
| `modelImportProgress` / `modelImportError` / `modelImported` / `modelDeleted` | 进度、模型列表、错误 | 单文件模型管理 |
| `modelPackImported` | `packId/displayName/packVersion/skipped/translationPath/models/asr/ocr/parakeet` | FullPack 导入完成，刷新状态并自动加载翻译模型 |
| `modelPackError` | `error` | 模型包取消/格式/校验/空间/写入失败提示 |
| `fileText` / `fileTextError` | `name/text` 或 `error` | 文档读取 |
| `exported` / `exportError` | `name` 或 `error` | SAF 导出 |
| `sharedText` | `text` | 外部分享进入 |
| `asrState` / `asrResult` / `asrError` | 状态、`text/elapsedMs/audioMs/engine/streamed/threads/backend` 或 `error`；对讲附 `mode:"intercom", side` | 语音识别 |
| `asrProgress` / `asrReady` | 下载进度 / 状态 | SenseVoice 下载与就绪 |
| `parakeetProgress` / `parakeetReady` / `parakeetError` | `stage:"download"/"import", name, progress, copied, total`；状态；错误 | Parakeet CPU/QNN 下载、导入、删除 |
| `asrPartial` | `text`；对讲附 `mode/side` | 长语音分段流式部分结果 |
| `ocrState` | `loading` / `recognizing` / `idle` | OCR 识别阶段（取消选择时也发 `idle` 复位） |
| `ocrProgress` / `ocrReady` / `ocrError` | `stage/name/progress/copied/total`；状态；错误 | OCR 模型下载/导入与错误 |
| `ocrResult` | `name/text/lineCount/avgConfidence/elapsedMs/totalMs/width/height/preview` | OCR 识别结果（前端收到后自动翻译） |
| `lanServerStatus` | `data` 同状态 JSON | 局域网服务状态（见第 11 节） |

## 9. 前端状态与存储

- 存储键：`hytrans.settings.v1`、`hytrans.glossary.v1`、`hytrans.history.v1`。
- `settings` 字段：`model, source, target, style, customStyle, theme, autoTranslateVoice, icLangA, icLangB, icAutoSpeak, engineBackend, asrEngine`。`engineBackend` 默认 `auto`（旧值经 `autoModeV1` 迁移）；`asrEngine` 默认 `auto`，模型不可用自动回退 `auto`。
- 语言表：`LANGUAGES` 78 项；voxnexus 经 `languagesForVariant()` 过滤为 33 项；`syncLanguageUI()` / `icSyncLangUI()` 保证选择合法且双方语言不同。
- 生成参数不再由用户设置：`AUTO_GEN` / `EngineCapabilities.tuned`（`threads=4, ctx=2048, temperature=0.7, topP=0.6, topK=20, repeatPenalty=1.05, maxTokens=2048`），设置页只读展示。
- 对讲状态：`intercom = {phase, side, abort, timer, startAt, last:{A,B}}`；`icApplyPhaseUI()` 同步面板样式与 `setKeepAwake`。
- 历史：最多 100 条，单条 `src` ≤12 万字符、`out` ≤40 万字符，总 JSON ≤约 2 MB；超限裁剪旧记录/长文本，`saveHistory()` 捕获 `QuotaExceededError` 逐级降级；`renderHistory()` 按 `mode` 显示文本 / 文档（文件名）/ 对讲 / OCR（文件名）。
- 运行时状态：`ocrStatus {ready,loaded,size}`、`ocrResult {name,source,translation}`；`parakeetStatus` 含 CPU 与 QNN 字段（`qnnSupported/qnnReady/qnnSize/qnnContextReady/qnnReason/qnnLoaded/backend`）；`lastAsrPerf.backend` 记录 `qnn/cpu`。
- 性能展示：推理引擎卡 `#enginePerf` 显示模型加载耗时与上次翻译耗时/tok/s（VoxTrans 无 tok/s 显示字数）；语音识别卡 `#asrPerf` 显示上次识别引擎/线程/耗时/RTF 或分段停止后等待时间；模型徽章首次使用后由「已就绪」变为「已加载」；关于卡 `#aboutMem` 显示 App 内存与系统可用内存（进入设置页与每 3 秒刷新）。
- 关于卡与鸣谢：关于卡片展示软件名称（`#aboutTitle`）、版本号（`#aboutVersion` 由 `getDeviceInfo().versionName` 注入）、作者、开源地址 `#aboutRepo`（点击调用 `openUrl` 打开 `https://github.com/94486/HyTrans`）、开源协议 `MITNC-1.0`、内存（`#aboutMem`）与「开源鸣谢 / 复制诊断信息」两个按钮；不展示第三方许可内容。「开源鸣谢」弹窗 `#licenseMask` 两个版本共用同一份 HTML，按 `body.variant-voxnexus` 与 `[data-only="hymt|voxnexus"]` 只显示当前版本实际引入的模块，按「翻译模型 / 语音与 OCR 模型 / 推理引擎与原生库」三组、每条只列模块名称与许可协议；VoxTrans 的 VoxNexus-MT-0.6B 条目保留 `Powered by VoxNexus` 署名（许可 §5.2）。许可全文不随 APK 打包，见 [OPEN_SOURCE_REVIEW.md](OPEN_SOURCE_REVIEW.md) 与根目录 `THIRD_PARTY_NOTICES.md`。
- 无障碍与动效：`prefers-reduced-motion` 关闭动画；全局 `[hidden] { display:none !important; }` 防止局部 `display` 覆盖 `hidden`。

## 10. 离线模型包导入与跨 App HTP 互斥

- **模型交付**：APK 不内置模型；`resources/packs/` 仅保留 `HyTrans-FullPack-1.0.0.zip`（Hy-MT3 + SenseVoice + PP-OCRv6 small + Parakeet CPU）与 `VoxTrans-FullPack-1.0.0.zip`（再加 Parakeet QNN 4 文件）。zip 根目录首条目为 `manifest.json`（schema、packId、packVersion、appVariants、files[path/kind/target/required/size/sha256，QNN 文件带 deviceConstraints/extraRequiredBytes]）；`index.json`、`manifests/`、`SHA256SUMS` 由 `scripts/build-model-packs.py` 生成。
- **导入流程**（`importModelPackFromUri`，后台线程）：
  1. `ZipInputStream` 首条目必须为 `manifest.json`（≤2 MB），校验 `schema=1` 与 `appVariants` 包含当前 `variant_mode`。
  2. 逐文件校验路径安全（拒绝绝对路径/`..`/反斜杠）与目标目录（models/asr/ocr/parakeet/parakeet_qnn_internal）；`deviceConstraints` 不匹配的文件标记跳过（如非骁龙 HTP v75 跳过 QNN，不占内部存储）。
  3. 空间预检：安装文件总大小 + 条件文件 `extraRequiredBytes` + 32 MB 余量。
  4. 解压到 `.packpart` 临时文件，边写边算 SHA-256 并严格校验 size；跳过条目也校验 size；未知/重复条目报错；全部通过后删除旧目标并 `renameTo` 原子替换（`ModelPackCommitter`，失败回滚 `.packbak`）。
  5. 提交后清理 QNN context、重置 AsrController/OcrEngine、停止旧翻译引擎并发出 `modelPackImported`；前端刷新状态并启动新翻译模型。
  6. 进度走 `modelImportProgress`，错误走 `modelPackError`，取消提示「已取消选择」。
- **备用入口**：单文件「导入 GGUF（备用）」与语音/OCR/QNN 单独下载/导入继续保留（高级/修复用）；旧 `BundledModels`/`bundledModelsReady` 已移除；`verify-release.sh` 校验 APK 不含 `assets/bundled/` 且模型包索引仅含两个 FullPack。
- **跨 App HTP 互斥**：`MainActivity` 动态注册导出广播接收器（Android 13+ 用 `RECEIVER_EXPORTED`）。HyTrans 收到 `com.hytrans.app.action.STOP_ENGINE` 且正用 Hexagon 时先 `serverGen.incrementAndGet()` 再 `stopServerInternal()` + `emitStatus()`（启动线程建进程前检查 `gen != serverGen.get()` 即退出）；VoxTrans 收到 `com.hytrans.vox.action.RELEASE_QNN` 时调 `AsrController.releaseParakeetQnn()`。仅当对端 App 已安装时才发广播与等待，单 App 使用无额外延迟。

## 11. 局域网翻译服务

每个 App 独立提供「设置 → 局域网翻译服务」开关（默认关闭，冷启动不自动恢复）：一个开关在同一端口同时开启 WebUI 与 API，各自独立进程/服务/Token/配置与默认端口（HyTrans `8080`、VoxTrans `8081`），只安装其中一个也能用；跨 App 互斥仅保留上述 HTP 广播。

- **文件**：`ServerLanguages`、`ServerPrompt`、`VoxTextChunker`、`EngineHost`、`LanConfig`、`NetworkAddresses`、`MiniHttpServer`、`GatewayCore`、`HyTransBackend`、`VoxBackend`、`LanGateway`、`LanServerService`、`assets/serverweb/*`、`scripts/smoke/check_server.js`。
- **接口**：`GET /health`（无鉴权）、`GET /v1/models`、`GET /v1/models/{id}`、`POST /v1/translate`（文本/批量、SSE）、`POST /v1/chat/completions`（仅 HyTrans，OpenAI 兼容；Vox 返回 501）；鉴权 `Authorization: Bearer` 或 `X-API-Key`。详见 `LAN_SERVER_API.md`。
- **状态 JSON**（`lanServerStatus.data`）：`enabled/running/starting/port/variant/token/idleStopMin/addresses[{iface,label,ip,webui,apiBase}]/webui/apiBase/engineReady/error/stats{requests,active,queued,clients}/startedAt`。
- **生命周期**：`MainActivity.onDestroy` 在服务运行时不停止引擎（仅解绑事件与销毁 WebView），服务未运行时保持原停止行为；模型包导入/切换模型会停止引擎，LAN 请求返回 503，重启后自动恢复。
- **阻塞约束**：HTTP 连接线程与模型任务解耦；队列 8、连接 16、请求体 256 KB、请求头 16 KB、慢客户端写停滞 15 秒断开；本机 `translationBusy` 期间网关不出队；执行中未输出被抢占（503 `preempted_by_local`），已输出最多等 5 秒；客户端断开/超时取消上游并释放槽位；Vox 单 worker 读超时 20 秒并重建。
- **配置**：`SharedPreferences("lan_server")`：`port`、`token`（`hy_`/`vx_` + 32 hex）、`idleStopMin`（默认 30，0 关闭）。
- Manifest：`<queries>` 保留 `TTS_SERVICE`；`uses-native-library`：`libcdsprpc.so`、`libadsprpc.so`。

## 12. 权限与安全配置

- `INTERNET`：WebView 访问本机回环；局域网服务监听（仅同网段设备可访问）。
- `RECORD_AUDIO`：语音输入 / 对讲（运行时申请）。
- `WAKE_LOCK`：文档/对讲处理与局域网服务运行期间保活。
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`：局域网服务前台服务（`foregroundServiceType="specialUse"` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`）。
- `POST_NOTIFICATIONS`：Android 13+ 运行时申请；拒绝时服务仍运行，仅通知不显示。
- `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE`：枚举局域网地址与 WifiLock。
- 网络明文：`res/xml/network_security_config.xml` 仅允许 `127.0.0.1`/`localhost` 明文；其余出站默认禁止明文。
- WebView：仅允许加载 `file:///android_asset/www/`；http/https 跳转交系统浏览器，其余 scheme 阻止；关闭 `allowContentAccess` 与 `allowFileAccessFromFileURLs`（保留 `allowUniversalAccessFromFileURLs` 供页面访问本机回环）；仅 debug 包开启远程调试。
- 发布构建：`buildTypes.release` 开启 R8 与资源压缩（`proguard-rules.pro` 保留 Bridge/原生/JNI 类）；支持 `HYTRANS_KEYSTORE`/`HYTRANS_KEYSTORE_PASSWORD`/`HYTRANS_KEY_ALIAS`/`HYTRANS_KEY_PASSWORD` 注入正式签名。

## 13. 改动后自测清单

1. **HyTrans**：中↔英文本、长文本流式与停止；文档 txt/md/docx 翻译与导出；语音输入/对讲/朗读；术语表/风格/历史；加速后端 auto/cpu/hexagon 切换与自动回退。
2. **VoxTrans**：品牌/标题/关于标题；语言下拉 33 项且无「自动识别」；术语、风格、加速后端、生成参数 UI 隐藏；中英互译、超长句切分、对讲与文档路径。
3. **首次使用**：无模型时提示正常；导入对应 FullPack 后加载成功；模型目录由 App 自行创建（不要用 shell 预创建）。
4. **Parakeet**：安装 Q4 模型后设置页显示「已就绪」；源语言德语/法语自动路由 Parakeet，中文/英语走 SenseVoice；`asrResult.engine` 与 `voiceEngineLabel` 一致；未安装时 Parakeet chip 禁用。
5. **长语音**：说 15 秒以上时录音期间持续出现 `asrPartial`；停止后很快返回合并结果；取消后无残留 worker 输出。
6. **OCR**：设置页 OCR 模型显示「已就绪/已加载」；未选图时不显示破图占位；进入 OCR 页不自动卸载 ASR；相册选图与拍照均可识别→自动翻译→保存 TXT/MD/DOCX（DOCX 可被 unzip/Word 打开）；拍照取消/完成均清理临时照片；无文字结果隐藏原文/译文卡并提示；离开 OCR 页后 `getOcrStatus().loaded=false`。
7. **模型包**：设置页「导入离线模型包」选择对应 FullPack 后校验/导入成功，模型列表、ASR、OCR、QNN 状态刷新并自动启动翻译模型；错误 App/损坏包/取消/空间不足给出明确错误且不破坏旧模型；VoxTrans 在非骁龙 HTP v75 设备跳过 QNN 文件；替换模型后旧 QNN context 清理；跨 App 广播能停止 HyTrans Hexagon / 释放 Vox QNN。
8. **Parakeet QNN（仅 VoxTrans 骁龙 SM8650/SM8635/SM7675）**：设置页出现 Parakeet QNN 行，多选导入 4 个文件后显示「已就绪」并出现删除按钮；首次识别提示生成 NPU 缓存约 30 秒并以 `backend:"qnn"` 返回；删除后 `qnnReady=false` 且 CPU 兜底可用；HyTrans 上该行隐藏且 `qnnSupported=false`；天玑显示原因并走 CPU；无 CPU 兜底时显示「已就绪·无兜底」；导入前检查内部存储空间。
9. **对讲翻译**：A/B 语言互换后 B 英语→A 中文仍正确；主界面目标设为英文时对讲仍按双方语言翻译（`node scripts/smoke/run.js hymt|vox intercom`）。
10. **工程检查**：`scripts/ci.sh`（JS 语法 + 文档版本头 + 单测 + lint + 双 flavor debug/release 构建）与 `scripts/verify-release.sh` 通过；`node scripts/smoke/run.js hymt|vox ui|translate|intercom|runtime|server` 按需执行；产物通过 `zipalign -c -P 16 4`；关于卡版本号随 `version.properties` 变化。
