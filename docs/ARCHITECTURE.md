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
WebView（assets/www：index.html + app.css + app.js + ocr.js + brand-mark-h/v.svg）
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
 ├─ FloatingTranslateService → ScreenCapturer（MediaProjection 抓屏）+ OcrEngine + FloatingTranslator（HyTransBackend / VoxBackend）
 │    + FloatingOverlay（悬浮球 / 原位译文层 / 提示）+ TranslationRenderer（离屏排版与亮度预补偿）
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
| `www/index.html` | 页面结构：翻译、对讲、文档/OCR、术语、历史、设置、底部导航、各类弹窗。`#brandTitle/#brandSub/#brandLogo/#aboutTitle/#aboutVersion/#aboutLogo/#aboutBrandName/#aboutBrandTag/#accelSection/#genSection` 等节点供版本切换 |
| `www/app.css` | 双品牌主题变量：`:root` / `html[data-theme="dark"]` 为 HyTrans 墨玉青（浅色 `--primary:#0B6B59`/`--primary-2:#16A085`/`--bg:#F4F6F2`，深色 `--primary:#3DD6B7`/`--primary-2:#7CE9D2`/`--bg:#071411`，顶栏 `#0F7060→#0A3B33→#07211C`，浅/深色主按钮 `#0E7A66→#085546`）；`body.variant-voxnexus` / `html[data-theme="dark"] body.variant-voxnexus` 覆盖为 VoxTrans 雾海蓝（浅色 `--primary:#1E5F94`/`--primary-2:#5C9BC8`/`--bg:#F3F5F7` 中性雾瓷冷灰，深色 `--primary:#6FB4E4`/`--primary-2:#9CCBEA`/`--bg:#0A1118`，顶栏 `#20527A→#102A42→#0A1C2C`，浅/深色主按钮 `#2C74A8→#1A4E7A`；另含 Vox 专用投影/渐变收敛规则降低大面积蓝疲劳）；另有 `--primary-rgb`/`--primary-2-rgb`/`--primary-grad-start/end`/`--topbar-bg`/`--topbar-sub`/`--brand-bg`/`--switch-off`/`--on-primary-solid` 令牌驱动按钮、分段控件、关于卡、引导条、开关与阴影；卡片/导航/对讲分屏/弹窗、关于卡品牌行 `.about-brand`；`.variant-voxnexus` 规则隐藏术语、风格、加速后端、生成参数等节点 |
| `www/app.js` | 状态存储、变体 UI（VoxTrans 同步切换顶栏/关于卡/favicon 为 `brand-mark-v.svg`）、SSE 流式与 Vox 逐行调用、文档分块、语音输入、对讲状态机、局域网服务面板、原生事件分发。`translateText(text, opts)` 是文本/文档/对讲的统一入口；对讲固定传入 `prompt: buildIntercomPrompt(...)` |
| `www/ocr.js` | OCR 页：模型状态与进度、选图/拍照、识别文本、自动流式翻译、历史写入、TXT/MD/DOCX 导出 |
| `www/brand-mark-h.svg` / `brand-mark-v.svg` | 程序内品牌图（与启动器图标同源的龙猫气泡 + 右下角字幕气泡 H / V；HyTrans 绿色渐变底 + 薄荷青气泡 + 深绿描边/五官，VoxTrans 蓝色渐变底 + 银蓝气泡 + 深蓝描边/五官，含径向光晕与细圆环），用于顶栏、关于卡与 favicon |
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
| `LanGateway.java` | 参数校验、`/v1/*` 路由、WebUI 静态资源（免鉴权，仅依赖开关与局域网隔离） |
| `LanServerService.java` | 前台服务：通知（单色龙猫 H/V `R.drawable.ic_stat_notify`）、WakeLock/WifiLock、空闲 30 分钟自动停止、网络地址刷新、状态快照 |
| `FloatingTranslateService.java` | 悬浮翻译前台服务（`mediaProjection`）：悬浮球交互（单击/双击/长按设置与查看全文）、抓屏→OCR→按优先级逐块翻译→自适应覆盖、统一底色主题切换时用缓存帧/译文即时重渲染、维护截断全文列表与状态 `truncated`、通知栏「显示/隐藏译文」「停止」、静态事件 |
| `ScreenCapturer.java` | MediaProjection + VirtualDisplay + ImageReader 持续镜像：旋转/resize 处理、`markOverlaysHidden()`、`grabCleanFrame()` 优先取隐藏后新帧并缓存上一张干净帧 |
| `FloatingOverlay.java` | 悬浮球（拖动吸边、单击/双击判定、系统长按判定并弹出原生圆角设置面板：浅/深底色 + 有截断时「查看完整译文」入口，可滚动可选中的全文对话框）+ 全屏 0.8 透明 `FLAG_NOT_TOUCHABLE` 译文层 + 底部提示；抓屏前 `hideForCapture()` |
| `FloatingBallView.java` | 悬浮球自绘：「译」字、渐变圆、状态环（IDLE/BUSY/DONE/EMPTY/ERROR，BUSY 旋转弧） |
| `FloatingTranslator.java` | 单块翻译：直接调用 `HyTransBackend` / `VoxBackend`（同提示词/风格/术语表），可取消轮询 |
| `FloatingTranslateConfig.java` | `SharedPreferences("floating_translate")`：悬浮翻译的 source/target/style/glossary、译文底色 `bg_theme`（`light`/`dark`，默认 `light`）与悬浮球位置 |
| `TranslationRenderer.java` | 离屏渲染小圆角骨架/译文面板：统一主题配色（`ColorAdapt.unified`）+ RTL 方向/相对对齐 → `AdaptiveLayout` 核心区/邻域候选 + 优先级占位 → `FloatingTypography` 协调字号 + 真实字体度量在 `[5.5sp, 最大字号]` 二分求最大可容纳字号 → 核心区放不下时邻近气泡/截断保留全文 → 均衡折行 → alpha 感知圆角边缘混合 + 逐像素亮度预补偿 |
| `AdaptiveLayout.java` / `FloatingScript.java` | 纯逻辑（可 JVM 单测）：块优先级与排序、核心区四向避障、TOP/FULL/UP 锚点去重、附近气泡四向空白候选、RTL 单行对齐修正；RTL 目标语言代码与首个强方向字符判定 |
| `OverlayLayout.java` / `ColorAdapt.java` / `FloatingTypography.java` / `PrecompMath.java` / `OverlayText.java` / `OcrBlockGrouper.java` / `FRect.java` | 纯逻辑（可 JVM 单测）：块几何/对齐推断与旧槽位解析、统一浅/深色板与自适应配色、整屏基准字号/单块字号协调、0.8 窗口反解数学、禁则+均衡折行、OCR 行→段落块合并 |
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
| `src/main/res/mipmap-anydpi-v26/ic_launcher.xml` + 各 flavor 的 `drawable/ic_launcher_background.xml` | 自适应图标入口；背景按 flavor 区分：`hymt` 绿色渐变底（`#1C6E5F → #0E3A34 → #071F1C`）+ 青绿光晕 + 圆环，`voxnexus` 蓝色渐变底（`#1E4FB8 → #10295A → #07142B`）+ 蓝光晕 + 圆环 |
| `src/hymt/res/drawable/ic_launcher_foreground.xml` + `ic_launcher_monochrome.xml` | HyTrans 图标前景：龙猫气泡 + 右下角字幕气泡字母 **H**（薄荷青渐变 `#A7F3D0 → #5EEAD4` + 深绿描边/五官 `#0B3B36`/`#12211F`）；单色主题图标气泡内镂空 H |
| `src/voxnexus/res/drawable/ic_launcher_foreground.xml` + `ic_launcher_monochrome.xml` | VoxTrans 图标前景：龙猫气泡 + 右下角字幕气泡字母 **V**（银蓝渐变 `#C3CBFF → #8B97FF` + 深蓝描边/五官 `#0E1B3D`/`#131C36`）；单色主题图标气泡内镂空 V |
| 各 flavor 的 `drawable/launch_background.xml` + `values/styles.xml` | 冷启动窗口背景：按 flavor 的绿/蓝渐变 + 居中 96dp 自适应启动图标；状态栏/导航栏 `#0F172A`、colorAccent `#14B8A6` |
| `src/hymt/res/drawable/ic_stat_notify.xml` / `src/voxnexus/res/drawable/ic_stat_notify.xml` | 通知栏单色图标：龙猫气泡 + 字幕气泡镂空 H / V（悬浮翻译与局域网服务前台通知共用） |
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
- 引擎：`libppocr_jni.so`（RapidOCRLite v5.0.0a18 静态链接，纯 C++20，无 ONNX Runtime/OpenCV）；`OcrEngine.init(det, rec, dict, clsPath, threads)` 调 `rpocr_create`（`RPOCR_BACKEND_CPU`、`RPOCR_MODEL_PPOCR`、`rec_parallelism=threads`、`use_cls` 按 cls 是否存在），线程数 `clamp(cores/2, 2, 4)`；`recognize(rgb, w, h)` 返回 `{ok, lines:[{text,confidence,x,H,w,h}]}`，行文本按检测顺序换行拼接。
- 图片入口：`Bridge.pickOcrImage()`（SAF `image/*`）或 `captureOcrImage()`（`ACTION_IMAGE_CAPTURE` + MediaStore 临时照片 `Pictures/HyTrans/OCR_yyyyMMdd_HHmmss.jpg`，不申请 CAMERA 权限；识别后在 `finally` 删除临时记录，启动时清理 24 小时前残留）。
- 识别流程（后台线程）：`decodeOcrBitmap(uri, 1600)`（EXIF 方向校正 + 最长边 ≤1600）→ `makeOcrPreview`（≤480 px JPEG base64）→ 懒加载 OCR 引擎 → ARGB 转 RGB → `OcrEngine.recognize` → 发 `ocrResult {name,text,lineCount,avgConfidence,elapsedMs,totalMs,width,height,preview}`；期间发 `ocrState {loading|recognizing|idle}`，失败发 `ocrError`；无识别文字时前端隐藏原文/译文卡并提示重试。
- 前端：`#tab-doc` 内 `#docSubTabs` 切换「文档翻译 / 图片 OCR / 悬浮翻译」三个平级子页；共享语言卡 `#ocrLangCard` 位于切换条下方，在图片 OCR 与悬浮翻译子页显示（与主界面 `settings.source/target` 同步，VoxTrans 无「自动识别」），文档翻译子页隐藏。OCR 子页含选图/拍照、可编辑识别文本、自动流式翻译（可停止）、结果卡片（复制、朗读、保存 TXT/MD/DOCX）；OCR 结果写历史 `mode:'ocr'`。DOCX 由 `OcrDocxWriter` 生成最小 OOXML ZIP（`[Content_Types].xml`、`_rels/.rels`、`word/document.xml`，含标题、原文、译文）。
- 模式隔离：进入 OCR 子页不卸载 SenseVoice/Parakeet（保留已加载 ASR）；离开 OCR 子页调 `leaveOcrView()` → `Android.releaseOcrEngine()` 释放 OCR 引擎（识别中跳过）。`releaseAsrEngines()` 保留为手动释放接口，界面不自动调用。
- 模型管理：`downloadOcrModel()` 从 ModelScope 顺序下载 4 个文件并发 `ocrProgress`；`importOcrModel()` SAF 多选按文件名归位（cls/textline_ori、rec、det、dict/.txt）；两者均做 SHA-256 校验，失败不覆盖旧模型，完成发 `ocrReady`。
- 悬浮翻译复用本 OCR 引擎（见第 12 节）：截图缩放到最长边 1600 送 `OcrEngine.recognize`，行框按比例映射回全分辨率帧；`FloatingTranslateService.isRunning()` 时 `releaseOcrInternal()` / `onDestroy` 不重置 OCR 引擎，服务缺省时自行用 `ModelStore.ocr*File(Context)` 重新 `init`。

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
| 文件 | `pickTextFile()` / `exportText(filename, content)` / `exportOcrDocx(filename, source, translation)` / `exportDocx(filename, pairsJson, bilingual)` | 文档导入与 SAF 导出（`.md` 用 `text/markdown`；`exportDocx` 由 `DocxRewriter` 回写原 DOCX 或回退生成，支持仅译文 / 双语对照） |
| 文件 | `setDocForeground(on, progress)` | 长文档翻译期间启动/更新/停止 `DocTaskService` 前台通知（切后台继续翻译） |
| 系统 | `speak(text, lang)` / `stopSpeak()` | 系统 TTS |
| 系统 | `copyText()` / `shareText()` / `toast()` / `setKeepAwake()` / `openUrl()` | 系统能力 |
| 局域网 | `getLanServerStatus()` / `setLanServerEnabled(bool)` / `setLanServerPort(port)` / `setLanIdleStopMin(min)` / `setLanApiKeyEnabled(bool)` / `regenerateLanApiKey()` | 局域网服务状态与开关、可选 API Key 开关与重新生成（状态 JSON 含 `apiKeyEnabled/apiKey`，仅本机桥接返回，HTTP 不暴露；见第 11 节） |
| 悬浮翻译 | `getFloatingTranslateStatus()` / `setFloatingTranslateConfig(source, target, style, glossaryJson)` / `setFloatingTranslateBgTheme(theme)` / `setFloatingTranslateEnabled(bool)` | 状态快照（同 `floatingTranslateStatus.data`）/ 同步语言·风格·术语表 / 切换译文底色（`light`/`dark`，运行中即时重绘）/ 开关（依次走通知权限→悬浮窗权限→录屏授权→启动服务，见第 12 节） |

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
| `floatingTranslateStatus` | `data` 同状态 JSON：`supported/enabled/running/starting/translating/hasTranslation/visible/count/truncated/overlayPermission/engineReady/ocrReady/source/target/bgTheme/variant/error/startedAt` | 悬浮翻译启动、翻译进度、译文显示/隐藏、未完整显示数量、底色切换、停止与错误（见第 12 节） |

## 9. 前端状态与存储

- 存储键：`hytrans.settings.v1`、`hytrans.glossary.v1`；翻译历史已移除，旧 `hytrans.history.v1` 在 `loadStores()` 中清理（`LS_LEGACY_HISTORY`）。
- `settings` 字段：`model, source, target, style, customStyle, theme, outView, autoTranslateVoice, icLangA, icLangB, icAutoSpeak, engineBackend, asrEngine`。`outView` 为 `translated`（默认，仅译文）/ `bilingual`（原文·译文对照）；`engineBackend` 默认 `auto`（旧值经 `autoModeV1` 迁移）；`asrEngine` 默认 `auto`，模型不可用自动回退 `auto`。
- 语言表：`LANGUAGES` 78 项；voxnexus 经 `languagesForVariant()` 过滤为 33 项；`syncLanguageUI()` / `icSyncLangUI()` 保证选择合法且双方语言不同。
- 生成参数不再由用户设置：`AUTO_GEN` / `EngineCapabilities.tuned`（`threads=4, ctx=2048, temperature=0.7, topP=0.6, topK=20, repeatPenalty=1.05, maxTokens=2048`），设置页只读展示。
- 原文/译文对照：`doTranslate()` 记录 `lastSourceText`；`renderOutputView()` 按 `settings.outView` 渲染译文或对照列表（`#outputBilingual`）。`splitBilingualSegments()` 按段落与句末标点（`。！？!?`）切分，`alignBilingualPairs()` 依次按「句数一致逐句 → 段落数一致逐段 → 按段落/句子比例归并 → 整段」对齐，生成 `.bilingual-row`（序号 + 原文 + 译文）；清空输入同步清空双语区。
- 运行时状态：`ocrStatus {ready,loaded,size}`、`ocrResult {name,source,translation}`；`docState {name,kind,text,units,results,errors,live,bilingualExport}`（段落单元 `buildDocUnits`：非空行=段落，超 1100 字再分片；`translateDocUnit` 自动重试一次；`setDocForeground` 节流 800ms 更新通知；`buildDocPairs()` 提供 DOCX 原文/译文对）；`parakeetStatus` 含 CPU 与 QNN 字段（`qnnSupported/qnnReady/qnnSize/qnnContextReady/qnnReason/qnnLoaded/backend`）；`lastAsrPerf.backend` 记录 `qnn/cpu`。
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

每个 App 独立提供设置页最上方的「设置 → 局域网翻译服务」开关（设置页卡片顺序：局域网翻译服务 → 外观 → 离线模型包 → 模型 → 语音识别 → OCR 模型 → 推理引擎 → 关于；默认关闭，冷启动不自动恢复）：一个开关在同一端口同时开启 WebUI 与 API，各自独立进程/服务/配置与默认端口（HyTrans `8080`、VoxTrans `8081`），只安装其中一个也能用；跨 App 互斥仅保留上述 HTP 广播。

- **文件**：`ServerLanguages`、`ServerPrompt`、`VoxTextChunker`、`EngineHost`、`LanConfig`、`NetworkAddresses`、`MiniHttpServer`、`GatewayCore`、`HyTransBackend`、`VoxBackend`、`LanGateway`、`LanServerService`、`assets/serverweb/*`、`scripts/smoke/check_server.js`。
- **接口**：`GET /health`、`GET /v1/models`、`GET /v1/models/{id}`、`GET /openapi.json`（公开）、`POST /v1/translate`（文本/批量、SSE）、`POST /v1/chat/completions`（HyTrans 直通本机模型；VoxTrans 为仅翻译包装：from system 指令或显式 `target/source` 推断语言、剥离 `Translate "..." to X` 外壳、复用 Vox 分片翻译管线、响应头 `X-Translation-Source/Target`）。**默认免鉴权**；开启可选 API Key 后 `/v1/*` 校验 `Authorization: Bearer` 或 `X-API-Key`（401 `unauthorized`），并按 IP 限流 240 次/分钟（429 `rate_limited`）；统一错误对象 `{code,type,message,retryable}` + `Retry-After`，SSE `error` 事件附 `retryAfterMs`。详见 `LAN_SERVER_API.md`。
- **状态 JSON**（`lanServerStatus.data`）：`enabled/running/starting/port/variant/idleStopMin/apiKeyEnabled/apiKey/addresses[{iface,label,ip,webui,apiBase}]/webui/apiBase/engineReady/error/stats{requests,active,queued,clients}/startedAt`（`apiKey` 仅本机桥接返回，不出现在 `/health`）。
- **生命周期**：`MainActivity.onDestroy` 在服务运行时不停止引擎（仅解绑事件与销毁 WebView），服务未运行时保持原停止行为；模型包导入/切换模型会停止引擎，LAN 请求返回 503，重启后自动恢复。
- **阻塞约束**：HTTP 连接线程与模型任务解耦；队列 8、连接 16、请求体 256 KB、请求头 16 KB、慢客户端写停滞 15 秒断开；本机 `translationBusy` 期间网关不出队；执行中未输出被抢占（503 `preempted_by_local`），已输出最多等 5 秒；客户端断开/超时取消上游并释放槽位；Vox 单 worker 读超时 20 秒并重建。
- **配置**：`SharedPreferences("lan_server")`：`port`、`idleStopMin`（默认 30，0 关闭）、`apiKeyEnabled`（默认 false）、`apiKey`（开启时确保生成 `ht_` + 28 位随机字符，SecureRandom，常量时间比较）；旧版遗留的 `token`/`pairCode` 键在读取时清理。
- **WebUI**：`assets/serverweb/{index.html,style.css,app.js}` 重写——状态胶囊每 4s 轮询 `/health`（模型就绪/本机占用/排队/需 API Key/离线）、可选 API Key 验证卡（localStorage 保存，消费 URL `#key=` 后清理）、流式输出与耗时/元信息、可折叠风格与术语表（HyTrans）、可重试错误提示与最多 2 次自动重试、API curl 示例与 `/openapi.json` 链接、移动端适配与安全区；品牌色随 `body.vox` 切换雾海蓝。
- Manifest：`<queries>` 保留 `TTS_SERVICE`；`uses-native-library`：`libcdsprpc.so`、`libadsprpc.so`。

## 12. 悬浮翻译（OCR 抓屏原位译文）

入口在「文档/OCR → 悬浮翻译」独立子页的「悬浮翻译」卡片（`#floatTranslateCard`，位于 `#floatPane`，与「文档翻译」「图片 OCR」平级）：开关默认关闭、不随冷启动恢复；开启前要求翻译模型与 OCR 模型均已就绪，语言/风格/术语表跟随上方共享语言卡与主界面设置（`setFloatingTranslateConfig` 同步，最多 40 条术语），显示语言以配置为准；卡片提供「译文底色」浅色/深色 chips（`#floatBgChips`），也可长按悬浮球打开设置切换，整屏统一生效。

- **权限流程**（`MainActivity.beginEnableFloating`）：`POST_NOTIFICATIONS`（Android 13+，可选，拒绝仍继续）→ `SYSTEM_ALERT_WINDOW` 跳转 `ACTION_MANAGE_OVERLAY_PERMISSION`（返回后检查 `Settings.canDrawOverlays`）→ `MediaProjectionManager.createScreenCaptureIntent()`（`REQ_FLOAT_CAPTURE`）；任一步取消或拒绝都会写 `error` 并回发 `floatingTranslateStatus`，前端开关复位。
- **服务**：`FloatingTranslateService`（`foregroundServiceType="mediaProjection"`，API 34+ 用 `startForeground(id, n, FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)`；通知渠道 `floating_translate`，ID `4202`；通知按钮「显示/隐藏译文」「停止」）；`ACTION_START/STOP/TOGGLE_VISIBILITY`，静态 `start/stop/isRunning/setUiListener/statusSnapshot/notifyScreenChanged/notifyThemeChanged`。
- **状态 JSON**（`floatingTranslateStatus.data`）：`supported/enabled/running/starting/translating/hasTranslation/visible/count/truncated/overlayPermission/engineReady/ocrReady/source/target/bgTheme/variant/error/startedAt`（`truncated` 为当前因空间不足未完整显示、可通过长按面板查看全文的处数）。
- **抓屏**（`ScreenCapturer`）：MediaProjection + VirtualDisplay + ImageReader（容量 2，listener 只累加帧序号，不 acquire/close），持续镜像并有界缓存上一帧干净画面。抓屏前 `overlay.hideForCapture()` 隐藏悬浮球、译文层与提示（不依赖 `FLAG_SECURE` 排除自家窗口），等 90 ms 让合成器刷新后取隐藏时刻之后的新帧（超时 280 ms 退回缓存干净帧），随后 `restoreAfterCapture()`。
- **流水线**（单线程 worker，`generation` + `AtomicBoolean cancelFlag` 支持取消/重入；所有悬浮窗与位图操作经主线程）：
  1. 校验引擎就绪 → 隐藏自家悬浮窗 → `grabCleanFrame(90, 280)` → 恢复悬浮窗并提示「正在识别屏幕文字…」。
  2. 帧最长边缩到 ≤1600（`OCR_MAX_SIDE`）转 RGB → `OcrEngine.recognize`；行框按 `1/scale` 映射回全分辨率。
  3. `OcrBlockGrouper.group`：置信度 ≥0.30，按文档段落规则合并行（≤12 行、≤600 字；行高近似、与块水平并集重叠 ≥0.35、行距 ≤0.90 倍行高；夹行阻挡；稳定行距下步进 >1.45 倍平均行距换段；首行缩进 ≥0.9 倍行高换段；末行短于块宽 72% 且句末标点结束换段；全大写西文标题不并入含小写正文；CJK 直接拼接，西文补空格，行尾连字符断词）；无文字则清空译文、球状态 EMPTY。
  4. 两阶段流水线（v1.12.0）：`TranslationRenderer.createSession(...)` 先显示原块骨架；worker 先逐块翻译并收集全部译文文本（`FloatingTranslator.translateBlock`：HyTrans 走 `ServerPrompt` + 风格 + 术语表；Vox 走 `VoxBackend`；`source=auto` 按文本推断 en/zh-CN；单块超时 120 s，100 ms 轮询取消），随后 `session.renderAll(texts)` **一次性两次规划替换**：Pass 1 按语义优先级占位，Pass 2 对碰撞/溢出做最多两轮局部 `tryRepair`，总代价不降则回滚；成功结束时缓存本帧/块/逐块译文（仅 worker 线程持有），供切换底色即时重渲染。
  5. 结束：有成功块提示「已翻译 N 处 · 双击显示/隐藏 · 长按设置」，存在截断时改为「已翻译 N 处 · M 处未完整显示，长按悬浮球查看全文」，球状态 DONE；全部失败或无文字清空面板、球状态 ERROR/EMPTY 并提示（同时清掉上一屏残留译文与截断列表）。随后进入滚动/内容变化监测（`FrameChangeDetector` 亮度网格差异，初始延迟 1.6s、每 900ms 检查，连续 2 次变化 ≥0.055 清除旧译文并提示「屏幕内容已变化，旧译文已清除 · 单击悬浮球重新翻译」；悬浮球与浮层区域以掩码排除）。
- **手势与显示**（`FloatingOverlay` / `FloatingBallView`）：悬浮按钮位于 74 dp 窗口内，绘制约 55 dp 的圆角方形青绿渐变「译」按钮（`#2DD4BF → #14B8A6 → #0F766E`，内描边、顶部玻璃高光 + 左上柔光斑 + 底部压暗、三层柔化投影，按压回弹缩放）；状态反馈：IDLE 静止、BUSY 外圈白色旋转弧（250° 弧，900 ms/圈）、DONE/EMPTY/ERROR 右下角弹出白色角标（✓ 绿 / – 琥珀 / ! 红，170 ms 弹出缩放，约 0.9 s 后自动回到 IDLE；角标出现期间「译」字微缩至 92% 并向左上偏移 0.4 dp 让位，不与角标重叠），可拖动并吸边，位置存 `SharedPreferences("floating_translate")` 的 `ballX/ballY`。按下时启动系统长按计时（移动超过 `2×touchSlop` 取消）：**长按** → 震动反馈并弹出原生圆角设置面板（半透明遮罩 + 标题「悬浮翻译设置」+「浅色底 / 深色底」选项，当前项高亮 ✓，点选后立即写入 `bg_theme` 并关闭；当 `truncated>0` 时额外显示「查看完整译文（N 处）」按钮，点击关闭面板并打开可滚动、可选中复制的原生全文对话框，点击空白/返回键/关闭按钮退出，抓屏、旋转、销毁时自动收起）；抬手后延迟 280 ms 判定：**单击** → 翻译/取消旧任务并重新抓屏重译；等待期内第二次抬手 → **双击** → 显示/隐藏译文（显示提示「译文已显示」，隐藏「译文已隐藏」，尚无译文提示「还没有译文，单击悬浮球翻译」）。译文层为全屏 `TYPE_APPLICATION_OVERLAY`，`alpha=0.8`、`FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | LAYOUT_IN_SCREEN | LAYOUT_NO_LIMITS | HARDWARE_ACCELERATED`，`PixelFormat.TRANSLUCENT`，cutout `ALWAYS`，API 30+ `fitInsetsTypes=0`，不拦截任何触摸。
- **自适应排版与渲染（文档/阅读式，参考 PlayTranslate）**（`TranslationRenderer` / `AdaptiveLayout` / `FloatingSemantics` / `BubbleOwnership` / `FloatingLayoutMetrics` / `FrameChangeDetector` / `FloatingScript` / `ColorAdapt` / `FloatingTypography`）：
  - 语义分类、三级统一字号与可读下限：`FloatingSemantics` 将块分为 `TITLE/BUTTON/BODY/LIST_ITEM/TABLE_CELL/LABEL/CAPTION` 等 `Kind`，给出优先级、最小字号（`PREFERRED_MIN_SP=9.0`、`BODY_MIN_SP=9.5`、`LABEL_MIN_SP=8.5`、`EMERGENCY_MIN_SP=7.5`）、compact 限宽与邻近距离上限；`AdaptiveLayout.priorityOrder(blocks, texts)` 按语义优先级排序。`FloatingTypography`（v1.12.1）把语义映射为三级视觉层级：标题级 `TITLE`、正文级 `BODY/LIST_ITEM/TABLE_CELL/BUTTON`、辅助级 `LABEL/CAPTION`；`initialLevelSp(level, baseSp)` 生成每级统一目标字号——标题约 1.22× 基准且至少高出正文 2sp（封顶 24sp）、正文 = 基准（下限 9.5sp）、辅助约 0.86× 且至少低于正文 1sp（下限 8.5sp）。同级所有块共享同一目标字号，不再按单块 OCR 字高逐块映射。
  - 统一底色与小圆角：`ColorAdapt.unified(darkBg)` 提供 `UNIFIED_LIGHT`（`#CAC9C3` 暖纸底 + `#363940` 深墨字）与 `UNIFIED_DARK`（`#383B44` 深灰蓝底 + `#C4C7CC` 浅字），均落在安全色域 `[51,204]` 且对比度 ≥4.5；所有译文块与骨架共用同一底板/字色，底板用 `drawRoundRect` 绘制 **5dp 小圆角**（上限 `min(w,h)×0.35`，无描边、常规字重），不再使用直角矩形。
  - 归属感与移动标示：`OverlayLayout.Block` 携带 `text/sourceRect/side/tag/fontSp/targetSp/movedPx/minReadableSp/accentColor/haloColor`；`BubbleOwnership` 计算原文框→译文面板的归属连线/角标几何，`FloatingOverlay` 三遍绘制（归属连线 + 原文框光晕、位图、同号圆形角标与截断「…」提示）；被移动的译文与非原位气泡带与原块同号角标，Long-press 全文面板受影响；`getOcclusionRects()` 提供避让矩形。
  - P1–P4 原位核心区：`AdaptiveLayout.coreRegion` 从原块出发向上下左右扩展并避让其他原文块与已占译文面板（保持 gap、限制页面 margin）；`anchorRegions` 生成 TOP/FULL/UP 候选，`tryCorePlacement` 用真实字体度量（`StaticLayout` + 不可断串宽度上限）在该块「同级收缩下限～同级统一目标字号」之间按 0.25sp 二分求最大字号，按「字号优先、同字号优先 TOP 少移动」择优；短译文不拉伸，宽度/水平位置按原文左/中/右对齐贴原块，垂直方向始终覆盖原框。整屏字号先由 `FloatingTypography` 按块行数加权中位数字高求基准，再按上述三级统一字号分配。
  - 同级字号共识与受限缩放（v1.12.1）：`TranslationRenderer.renderAll` 在 Pass 1 之前最多 3 轮预排，`lowerLevelsToPeerConsensus` 收集每级完整放下的块字号；`FloatingTypography.consensusSp` 取 25 分位，若低于当前目标 93% 则把整级目标统一下调到该分位（下限为初始字号 78% 与类型下限取大），随后整级按新目标重排；多数块都能接近统一目标时保持目标不变。`peerFitFloorSp` 将完整展示的收缩下限设为同级共识字号的 90% 与类型下限取大；达到下限仍放不下时优先走附近气泡，否则带省略号截断预览并在长按面板给全文，不再静默缩成同级一半大小。
  - 两次规划与碰撞：Pass 1 按 `priorityOrder` 先占核心区；Pass 2 在 `renderAll` 内对碰撞/溢出面板最多两轮 tryRepair 局部重排（总代价不降则回滚）；每个正式面板渲染后把整像素矩形写入 `Session.reservedPanels`，后续块的核心区与邻近候选都避让该矩形与其他原文块，保证面板互不重叠且不覆盖未翻译原文/控件。
  - 附近气泡 / 截断可展开：核心区在语义下限下放不下完整译文时，`nearbyRegions` 在原块上下左右空白求四向候选（受 `FloatingSemantics` 距离上限与类型最小字号约束，按距离升序去重，渲染阶段取最近可行区域按字体大小减距离/方位罚分择优）画邻近气泡并保留与原文间距，同时用同号圆形角标标明归属；所有位置都放不下时在原位按语义下限 `maxLines + ellipsize END` 省略号收尾（极端小框 `EMERGENCY_MIN_SP=7.5` 保底），标记 `Panel.truncated=true` 并保存完整译文，长按设置面板可查看全文。
  - 排版质量指标与回归集：`FloatingLayoutMetrics` 计算 `completeRate/truncatedRate/nearbyRate/readableRate`、平均字号/收缩/偏移、三级完整面板最大同级字号相对差 `peerSpread=(max−min)/max` 并输出 JSON；门禁 `readableRate≥0.90`、`truncationRate≤0.25`、`nearbyRate≤0.50`、`peerSpread≤0.12`、`minFontSp≥7.5`；`FloatingLayoutRegressionTest` 固化文档/表单/表格/列表 golden、各类型下限、四向归属几何、指标 JSON 与门禁正反例（含同级字号 18 vs 11.5 混排拦截）、滚动检测/掩码。
  - 原位优先覆盖（v1.12.3~1.12.8）：`computePlacement` 不再调用 `findNearbyPlacement`，不生成归属角标/连线；新增 `tryInlinePlacement`（紧贴核心区→开放核心区两阶段，避开已占面板并硬限制与他块原文重叠 ≤0.28）与 `forceCoreFallback` 原位截断兜底；`FloatingTypography` 三级比例收敛为 TITLE 1.10× / SECONDARY 0.92×；`relaxedPanelWidth` 将 compact/TITLE 横向上限放宽到 3.4× 源宽（LIST_ITEM 2.4×）；`FloatingLayoutMetrics` 新增 `inPlace`/`inPlaceRate` 与门禁 `inPlaceRate ≥ 0.95`。`OcrBlockGrouper` 先合并同基线小间距碎片（SSID+频段徽标，≤0.60 行高、中心对齐、兼容小框），`FloatingTranslateService` 过滤状态栏 OCR 行与 `isLikelyIconNoise` 图标单字噪声（川/8 等）。v1.12.8 补充：图标噪声过滤扩展到高置信单拉丁字母（C/P 等）；频段徽标（5G/2.4G/2.4G/5G）同行合并放宽到间距 ≤1.10×行高、高度比 ≤3.0、中心差 ≤0.45×行高；`geomOf` 给 OCR 原框增加 2~5dp 外扩（按字高封顶并裁剪屏幕）以覆盖抗锯齿边缘与徽标描边。
  - RTL 与语言敏感：`FloatingScript.isRtlLanguage` 覆盖 ar/fa/he/iw/ur/ps/sd/ug/yi/dv/ckb/ku/arc/syr/nqo 等目标语言（含地区后缀），`isRtlText` 按 Unicode 首个强方向字符判定；`StaticLayout.Builder.setTextDirection(FIRSTSTRONG_RTL/LTR)`，`layoutAlign` 将物理左/右对齐换算为相对 `ALIGN_NORMAL/ALIGN_OPPOSITE`，`AdaptiveLayout.alignForRtl` 让 RTL 单行默认右对齐（仅原块明显贴左屏边且右侧大段留白时保留左对齐），居中标题仍居中、多行沿用原几何；断行使用 `BREAK_STRATEGY_HIGH_QUALITY`、无断词连字符，并继续用 `OverlayText.wrapBalanced` 做禁则+均衡折行（仅在完整显示且不增加行数时采用）。
  - 像素合成：`flattenAndCompensate` 对每个像素按 alpha 处理——透明跳过；不透明像素按 `encode=(目标×255-51×F)/204` 直接反解；小圆角抗锯齿边缘先按底帧真实像素做 alpha 混合得到目标边缘色再反解预补偿，使圆角在 0.8 透明窗口下平滑过渡到原页面，无硬边、无原文残留。
- **底色切换与缓存**：`FloatingTranslateService.applyThemeChange()`：正在翻译时直接按新底色重新开始；空闲且有译文时 worker 用 `cachedFrame/cachedBlocks/cachedTexts` 建新 `Session` 重渲染全部译文面板并一次性替换（不重新抓屏/OCR/翻译，保留显示/隐藏状态），随后 `panels` 数量或主题已变化则丢弃新面板；屏幕旋转、停止、重新翻译时清理缓存帧。
- **生命周期与配置**：屏幕旋转/分辨率变化 `handleScreenSizeChanged`：取消进行中任务、清空旧译文并提示「屏幕方向已变化，请重新点击悬浮球翻译」；服务运行期间 `MainActivity` 不释放 OCR 引擎、不停止翻译引擎；配置存 `SharedPreferences("floating_translate")`（`source/target/style/glossary`、`bg_theme` 与 `ballX/ballY`）。
- **前端**：`#floatTranslateCard`（开关 `#floatTranslateSwitch` 复用 `lan-switch/lan-slider`、状态 `#floatTranslateStatus`、错误 `#floatTranslateError`、译文底色 `#floatBgChips`（浅色/深色 `.chip.active` + `aria-pressed`）、说明 hint）；`renderFloatTranslate()` 在有译文且状态 `truncated>0` 时追加「N 处未完整显示，长按悬浮球查看全文」；`onFloatBgSelect()` 调用 `Android.setFloatingTranslateBgTheme(theme)` 并乐观更新/刷新状态；`setDocSubTab()` 支持 `doc/ocr/float` 三段并切换 `#docPane`/`#ocrPane`/`#floatPane` 与共享语言卡 `#ocrLangCard` 显隐；`floatPushConfig()` 在语言/风格/术语表变化时同步配置；`refreshFloatStatus()` 进入悬浮翻译子页、OCR 子页与初始化时拉取；`onNativeEvent` 处理 `floatingTranslateStatus`。`scripts/smoke/check_ui.js` 校验三个分段、`#floatPane`、共享语言卡、卡片归属、`#floatBgChips` 两选项与相关函数存在。

## 13. 权限与安全配置

- `INTERNET`：WebView 访问本机回环；局域网服务监听（仅同网段设备可访问）。
- `RECORD_AUDIO`：语音输入 / 对讲（运行时申请）。
- `WAKE_LOCK`：文档/对讲处理与局域网服务运行期间保活。
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`：局域网服务前台服务（`foregroundServiceType="specialUse"` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`）。
- `FOREGROUND_SERVICE_MEDIA_PROJECTION` + `SYSTEM_ALERT_WINDOW`：悬浮翻译前台服务（`foregroundServiceType="mediaProjection"`，抓屏数据仅在本机内存处理、不上传）与悬浮窗；录屏授权每次开启时由系统弹窗确认，关闭开关或「停止」即释放 MediaProjection。
- `POST_NOTIFICATIONS`：Android 13+ 运行时申请；拒绝时服务仍运行，仅通知不显示。
- `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE`：枚举局域网地址与 WifiLock。
- 网络明文：`res/xml/network_security_config.xml` 仅允许 `127.0.0.1`/`localhost` 明文；其余出站默认禁止明文。
- WebView：仅允许加载 `file:///android_asset/www/`；http/https 跳转交系统浏览器，其余 scheme 阻止；关闭 `allowContentAccess` 与 `allowFileAccessFromFileURLs`（保留 `allowUniversalAccessFromFileURLs` 供页面访问本机回环）；仅 debug 包开启远程调试。
- 发布构建：`buildTypes.release` 开启 R8 与资源压缩（`proguard-rules.pro` 保留 Bridge/原生/JNI 类）；支持 `HYTRANS_KEYSTORE`/`HYTRANS_KEYSTORE_PASSWORD`/`HYTRANS_KEY_ALIAS`/`HYTRANS_KEY_PASSWORD` 注入正式签名。

## 14. 改动后自测清单

1. **HyTrans**：中↔英文本、长文本流式与停止；文档 txt/md/docx 翻译与导出；语音输入/对讲/朗读；术语表/风格/历史；加速后端 auto/cpu/hexagon 切换与自动回退。
2. **VoxTrans**：品牌/标题/关于标题；语言下拉 33 项且无「自动识别」；术语、风格、加速后端、生成参数 UI 隐藏；中英互译、超长句切分、对讲与文档路径。
3. **首次使用**：无模型时提示正常；导入对应 FullPack 后加载成功；模型目录由 App 自行创建（不要用 shell 预创建）。
4. **Parakeet**：安装 Q4 模型后设置页显示「已就绪」；源语言德语/法语自动路由 Parakeet，中文/英语走 SenseVoice；`asrResult.engine` 与 `voiceEngineLabel` 一致；未安装时 Parakeet chip 禁用。
5. **长语音**：说 15 秒以上时录音期间持续出现 `asrPartial`；停止后很快返回合并结果；取消后无残留 worker 输出。
6. **OCR**：设置页 OCR 模型显示「已就绪/已加载」；未选图时不显示破图占位；进入 OCR 页不自动卸载 ASR；相册选图与拍照均可识别→自动翻译→保存 TXT/MD/DOCX（DOCX 可被 unzip/Word 打开）；拍照取消/完成均清理临时照片；无文字结果隐藏原文/译文卡并提示；离开 OCR 页后 `getOcrStatus().loaded=false`。
7. **模型包**：设置页「导入离线模型包」选择对应 FullPack 后校验/导入成功，模型列表、ASR、OCR、QNN 状态刷新并自动启动翻译模型；错误 App/损坏包/取消/空间不足给出明确错误且不破坏旧模型；VoxTrans 在非骁龙 HTP v75 设备跳过 QNN 文件；替换模型后旧 QNN context 清理；跨 App 广播能停止 HyTrans Hexagon / 释放 Vox QNN。
8. **Parakeet QNN（仅 VoxTrans 骁龙 SM8650/SM8635/SM7675）**：设置页出现 Parakeet QNN 行，多选导入 4 个文件后显示「已就绪」并出现删除按钮；首次识别提示生成 NPU 缓存约 30 秒并以 `backend:"qnn"` 返回；删除后 `qnnReady=false` 且 CPU 兜底可用；HyTrans 上该行隐藏且 `qnnSupported=false`；天玑显示原因并走 CPU；无 CPU 兜底时显示「已就绪·无兜底」；导入前检查内部存储空间。
9. **对讲翻译**：A/B 语言互换后 B 英语→A 中文仍正确；主界面目标设为英文时对讲仍按双方语言翻译（`node scripts/smoke/run.js hymt|vox intercom`）。
10. **悬浮翻译**：文档/OCR 页顶部为「文档翻译 / 图片 OCR / 悬浮翻译」三个平级分段；切到悬浮翻译子页时显示共享语言卡与「悬浮翻译」卡片（图片 OCR 子页内不再有悬浮翻译卡片），未就绪时开启给出明确提示；开启时通知→悬浮窗→录屏授权依次出现，拒绝/取消后开关复位并显示错误；开启后悬浮球可拖动吸边、通知栏有「显示/隐藏译文」「停止」；切到其他应用单击悬浮球→短暂隐藏后出现骨架→逐块替换为原位译文（不挡点击），整屏所有块底色统一且为小圆角底板（浅色暖纸底/深色底可选，卡片 chips 与长按设置面板双向同步），字号按整屏基准协调并优先在原位核心区完整显示（不重叠、不覆盖其他原文/控件）；切换为阿拉伯语/希伯来语/波斯语/乌尔都语等 RTL 目标时译文段落方向正确、单行默认右对齐、居中标题仍居中；密集/小框区域先尝试附近空白气泡，仍放不下时省略号收尾且完成提示「N 处未完整显示」，长按悬浮球设置面板出现「查看完整译文（N 处）」并可滚动阅读/复制全文；再次单击会抓取当前屏幕重译（即使已有译文），新画面无文字/失败时清除旧译文；双击隐藏/显示译文并提示；长按悬浮球弹出原生设置面板选浅色底/深色底，点选后立即生效并可继续点选空白关闭，拖动不会误触长按；单双击在手势延迟 280 ms 内可区分；无文字页面给出提示且球状态为 EMPTY；翻译失败清空译文并提示；旋转屏幕提示重新翻译并清空旧译文；关闭开关或通知「停止」后悬浮球/译文/通知全部消失，App 内 OCR 引擎恢复可释放；VoxTrans 使用 33 语言配置且风格/术语表不生效；两版本均可与既有 OCR 图片翻译正常共存。
11. **双品牌视觉（图标 + 程序界面 + 原生浮层）**：两个版本各自一套品牌色，界面配色与图标底色一一对应。**HyTrans = 墨玉青（Jade）**：绿底图标 + 薄荷青气泡 + 深绿描边，界面主色 `#0B6B59`、辅色 `#16A085`、浅色暖纸底 `#F4F6F2`、深色深林底 `#071411`、顶栏 `#0F7060→#0A3B33→#07211C`、主按钮 `linear-gradient(135deg,#0E7A66,#085546)`，沉稳耐读，对应全能旗舰定位；**VoxTrans = 雾海蓝（Mist Sea）**：蓝底图标 + 银蓝气泡 + 深蓝描边，界面主色 `#1E5F94`、辅色 `#5C9BC8`、浅色中性雾瓷冷灰底 `#F3F5F7`（`--bg-soft #E7ECF1`/`--line #DCE3EA`）、深色中性深灰蓝底 `#0A1118`（`--card #141E29`/`--primary #6FB4E4`）、顶栏 `#20527A→#102A42→#0A1C2C`、主按钮 `linear-gradient(135deg,#2C74A8,#1A4E7A)`，轻快清透、耐看不刺眼，对应轻量快速定位（v1.11.13 起由钴蓝调整为低饱和雾海蓝）。桌面图标前景在 adaptive-icon 108 viewport 内整体缩放 0.94 收进 66dp 安全圆，右下角角标放大加粗并以形状区分版本（HyTrans 圆角方形 H / VoxTrans 圆形 V），单色通知图标 `ic_stat_notify` 与 `brand-mark-h/v.svg` 同步同一几何；顶栏 `#brandLogo`、关于卡 `.about-brand`（`#aboutLogo/#aboutBrandName`）及 favicon 与各自图标一致，VoxTrans 启动后自动换成 `brand-mark-v.svg`；冷启动窗口为对应 flavor 的绿/蓝渐变居中图标。前端由 `app.css` 两组 CSS 变量令牌驱动顶栏、副标题、主按钮/麦克风、选中态与分段控件 `.seg`、关于卡品牌块、模型引导条、开关轨道与 `--on-primary-solid` 激活态文字（浅/深色关键文字对比度均 ≥4.5:1）；原生侧 `src/hymt/res/values/colors.xml`（墨玉青：`brand_topbar #07211C`、`brand_accent #0B6B59`、`brand_ball_* #5EEAD4/#14A38C/#0B6B59`、`brand_panel*` 深绿面板）与 `src/voxnexus/res/values/colors.xml`（雾海蓝：`brand_topbar #0C2438`、`brand_accent #1E5F94`、`brand_ball_* #B7D9F0/#5C9BC8/#1E5F94`、`brand_panel*` 深钢蓝面板）提供 flavor 色值：`styles.xml` 的 statusBarColor/navigationBarColor/colorAccent、`MainActivity` 的状态栏/导航栏/根容器/WebView 初始底色、`FloatingBallView` 悬浮按钮渐变、`FloatingOverlay` 长按设置面板与完整译文弹窗均读取 `brand_*`；`app.js applyTheme()` 按版本写 `theme-color`（`#07211C` / `#0C2438`）与 WebView 背景。外观主题与悬浮译文底色选择统一为 `.seg` 分段控件；首页在未导入模型包/模型未加载/推理引擎异常时显示 `#modelGuide` 引导条（点击与顶栏 `#enginePill` 均调用 `goToModelSettings()` 滚动到对应卡片），就绪或加载中隐藏；悬浮按钮为青绿（HyTrans）/钴蓝（VoxTrans）圆角方形「译」按钮（旋转弧 + ✓/–/! 角标，角标出现期间「译」字微缩让位）；`scripts/smoke/check_ui.js` 的 `brandLogo/aboutLogo/aboutBrand/favicon` 断言通过。
12. **工程检查**：`scripts/ci.sh`（JS 语法 + 文档版本头 + 单测 + lint + 双 flavor debug/release 构建）与 `scripts/verify-release.sh` 通过；`node scripts/smoke/run.js hymt|vox ui|translate|intercom|runtime|server` 按需执行；产物通过 `zipalign -c -P 16 4`；关于卡版本号随 `version.properties` 变化；JVM 单测 `FloatingTranslateLogicTest`/`AdaptiveLayoutTest` 等通过。