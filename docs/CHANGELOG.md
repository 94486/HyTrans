## HyTrans v1.10.0 (versionCode 41) / VoxTrans v1.5.0 (versionCode 31)
- **新增「局域网翻译服务」开关（设置页）**：一个开关同时开启 WebUI 与 API，前台服务常驻支持 App 切后台/息屏继续服务；双 App 完全独立（独立开关/服务/默认端口 HyTrans 8080、VoxTrans 8081）。
- **API**：`POST /v1/translate`（文本/批量、SSE 流式、风格/术语仅 HyTrans）、`GET /v1/models`、`GET /v1/models/{id}`、`GET /health`；HyTrans 额外支持 OpenAI 兼容 `POST /v1/chat/completions`（Vox 返回 501）；免密码/密钥直连（忽略 Authorization/X-API-Key 头）、限流、有界队列、本机翻译优先/抢占、断连取消、慢客户端看门狗。
- **WebUI**：`assets/serverweb/` 独立页面（打开地址即用、无需登录，语言来自 `/v1/models`、流式翻译/停止/复制），不依赖 WebView 桥。
- **架构**：新增 `EngineHost` 统一引擎/Vox worker 生命周期（Vox 读超时 20s 与卡死重建），`LanServerService`（specialUse 前台服务 + 通知停止 + WakeLock/WifiLock + 空闲 30 分钟自动停止），`LanGateway`/`GatewayCore`/`MiniHttpServer`/`HyTransBackend`/`VoxBackend`/`LanConfig`/`NetworkAddresses`/`ServerPrompt`/`ServerLanguages`/`VoxTextChunker`。
- **权限**：新增 `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS`、`ACCESS_NETWORK_STATE`、`ACCESS_WIFI_STATE` 与 `LanServerService` 声明。
- **测试**：JVM 单测新增 ServerPrompt/ServerLanguages/VoxTextChunker/GatewayCore/MiniHttpServer；真机冒烟新增 `node scripts/smoke/run.js <hymt|vox> server`（Android 17 实测双版本通过，含 HOME 后台与息屏访问验证）；文档新增 `docs/LAN_SERVER_DESIGN.md`、`docs/LAN_SERVER_API.md`。设置页二维码暂未实现（后续补充）。
- **开源许可全面审查与 App 鸣谢**：关于卡按钮「第三方许可」改为「开源鸣谢」，弹窗改为「开源许可与鸣谢」，按「翻译模型 / 语音与 OCR 模型 / 推理引擎与原生库」分组列出全部第三方组件、来源与许可名称（补齐 RapidOCRLite、PP-OCRv6/PP-OCRv4 模型、Kotlin 标准库/JetBrains annotations、Huihui 可选模型；Parakeet 补充 handy-computer GGUF 量化署名；QNN 措辞改为 Qualcomm Technologies 专有许可）。**SenseVoiceSmall 许可明确为 FunASR Model License v1.1**（署名 `SenseVoiceSmall by FunAudioLLM / FunASR, Alibaba Group` 并保留模型名称），新增 `resources/licenses/funasr-sensevoice/{MODEL_LICENSE,NOTICE}`，`resources/SHA256SUMS` 增至 36 项。
- **VoxNexus 署名统一收入「开源鸣谢」**：`Powered by VoxNexus` 与许可名称（VoxNexus MT Community License 1.0 + Gemma Terms of Use，§5.2）放在弹窗的 VoxNexus-MT-0.6B 条目内（仅 VoxTrans）；关于卡片不再单独展示，避免许可信息在关于页重复堆叠。许可全文不随 APK 打包，保留在 `resources/licenses/voxnexus-mt/`。
- **合规文档**：新增 `docs/OPEN_SOURCE_REVIEW.md`（审查范围/方法、全量组件清单、App 展示落地、已修正项、发布前待办）；重写 `THIRD_PARTY_NOTICES.md` 为全量组件/许可/义务对照并保留「VoxNexus 许可合规落地说明」；同步 README、ARCHITECTURE、MODEL_INVENTORY、DEVELOPMENT_LOGIC、resources/README。
- **文档、注释与界面文案优化（1.10.0 / 1.5.0 重建）**：
  - 文档：重写 `README.md`（版本对照、功能、快速开始、模型包、工程结构、开发规范、能力对比、文档地图、合规）与 `docs/ARCHITECTURE.md`（总体结构、源文件职责、翻译/ASR/OCR/TTS 链路、Bridge 与事件表、模型包、局域网服务、权限、自测清单），清理过程性版本标注。
  - 代码注释：`MainActivity.java` 增加类级职责说明与分区标题、补全生命周期/ASR/OCR/Bridge/模型包/LAN 桥接方法注释；`app.js` 补充各功能函数与对讲状态机、`onNativeEvent` 事件字段、ASR 路由、启动顺序注释；`serverweb/app.js` 补充协议与 SSE 说明并简化请求体构造。
  - 界面：关于卡片仅保留标题、版本、作者、内存与「开源鸣谢 / 复制诊断信息」；开源鸣谢弹窗改为左对齐、固定标题栏 + 独立滚动区，组件按三组卡片化展示，版本专属条目带 `HyTrans` / `VoxTrans` 标签；OCR 保存按钮文案改为「保存 TXT / 保存 MD / 保存 DOCX」。
- **局域网翻译服务改为免鉴权直连（最终形态）**：取消 Token/配对码与 WebUI 登录页——设置页开关打开后，WebUI 直接打开地址即可使用，API 直接调用（`Authorization`/`X-API-Key` 头被忽略，兼容 OpenAI SDK 占位密钥）；设置页卡片保留 WebUI/API 地址、示例 curl、端口与空闲自动停止，移除 Token 行；`LanConfig` 清理旧 `token`/`pairCode` 键、移除 `regenerateLanToken`/`setLanPairCode`；`serverweb` 去掉登录卡片与 401 流程，加载失败时提示确认服务已开启；`check_server.js` 改为校验免鉴权 200 并移除鉴权用例；同步 LAN_SERVER_DESIGN/API、ARCHITECTURE、README、TEST_PLAN、DEVELOPMENT_LOGIC。
- **关于卡片与开源鸣谢职责重划（最终界面）**：关于卡片展示软件名称、作者「略懂的大龙猫」、开源地址 `https://github.com/94486/HyTrans`（可点击打开）与开源协议 `MITNC-1.0`，不再承载第三方许可内容；「开源鸣谢」弹窗标题改回「开源鸣谢」，去掉顶部 MITNC 卡片与来源/义务长句，按三组每条只列**模块名称与许可协议**，并按 `[data-only="hymt|voxnexus"]` 只显示当前版本实际引入的模块（VoxNexus 条目保留 `Powered by VoxNexus` 署名）。`THIRD_PARTY_NOTICES.md`、`docs/OPEN_SOURCE_REVIEW.md`、`docs/ARCHITECTURE.md`、`README.md` 同步。
- 产物（最终重建）：`dist/HyTrans-1.10.0-debug.apk`（SHA-256 `167366c8bd46610d2b5c63550eb4a23b1a98acd054c46cc2576afbcc60d8d308`，94,548,240 字节 ≈ 90 MiB）、`dist/VoxTrans-1.5.0-debug.apk`（SHA-256 `262ccbe28db12b40da92bebee952eae311bc71ba56c69facf063915c62100f84`，141,438,721 字节 ≈ 135 MiB）。双版本 `ci.sh` / `verify-release.sh` 通过；骁龙 TB710FU 与天玑 25060RK16C 真机批量安装/推送后，`hymt/vox server` 冒烟（免鉴权直连、WebUI 无登录页）4 组全部通过（HyTrans 23/23、VoxTrans 24/24）。

## HyTrans v1.9.19 (versionCode 40) / VoxTrans v1.4.15 (versionCode 30)
- **质量加固与 CI 门禁**：修正 `registerHtpPeerReceiver` 的 `@SuppressLint` 位置（lint 0 error）；`scripts/ci.sh` 增加 lint 与双 flavor release 构建；`docs/github-actions-ci.yml` 补齐 `check_runtime.js`、release 构建与文档版本检查。
- **对讲取消竞态修复**：原生 `voiceEpoch` 请求代次 + `AsrController` 回调 `requestGen` + 前端 phase 守卫，取消/离页后迟到的 `asrResult/asrError` 不再触发翻译或自动朗读。
- **OCR DOCX 修复**：`OcrDocxWriter` 按 OOXML `CT_RPr` 顺序输出 `rFonts → b → sz`，并补充 Schema 顺序单测。
- **WebView 加固**：仅允许 `file:///android_asset/www/` 页内导航，http/https 交外部浏览器、其余 scheme 拦截；关闭 `MIXED_CONTENT_ALWAYS_ALLOW` 与 `setAllowFileAccess`。
- **重构与单测**：抽取 `TransferIO`、`HttpDownloader`、`DocxReader`、`ModelPackPlan`、`ModelPackCommitter`；模型包落盘改为 `.packbak` 备份 + 失败回滚；JVM 单测由 15 增至 34 个（×4 variant 全通过）。
- **发布工程化**：`verify-release.sh` 增加 apksigner 签名校验、`resources/packs/SHA256SUMS` 校验、`scripts/check-doc-versions.sh` 文档版本头校验；过期文档版本头/资源体积说明已同步。
- 产物：`dist/HyTrans-1.9.19-debug.apk`（SHA-256 `364e775ca1d70291895abd858663c95beb8822e873cd8dc22823a35b25041a14`，94,433,338 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.15-debug.apk`（SHA-256 `9cc146a30c5331fc2dd634f0a436504544cf322c80ff4e53e5a1dc98b63c9721`，141,323,819 字节 ≈ 135 MiB）。本地 `scripts/ci.sh`、`scripts/verify-release.sh` 通过；真机回归待测。

## HyTrans v1.9.18 (versionCode 39) / VoxTrans v1.4.14 (versionCode 29)
- **预热可观测性**：`getDiagnostics()` 新增 `lastPrewarm`，记录最近一次预热结果：`asr lang=zh-CN engine=sensevoice result=ok`、`result=skip-loaded`、`skip-busy`、`skip-qnn-first`、`skip-mem avail=... required=...`、`engine=none result=skip-none`、`ocr result=skip-inactive/skip-loaded/skip-busy/skip-not-ready/skip-mem/error/released-left` 等；无结果时为空。
- **真机 runtime 冒烟固化**：新增 `scripts/smoke/check_runtime.js`，`scripts/smoke/run.js` 增加 `runtime` 检查并自动 force-stop 冷启动；校验 `getDiagnostics()` 新字段、ASR 预热结果与 `getAsrStatus().loaded` 一致（`ok` 必须已加载，`skip-mem` 必须未加载）、OCR 预热与离开释放、`translationBusy` 上报后的 `cpuTranslationOverlap`（Hexagon=false，CPU/Vox=true）及释放后复位；`scripts/ci.sh` 加入 `check_intercom.js`/`check_runtime.js` 语法检查。
- **真机验证**：两台设备（骁龙 SM8650 TB710FU / 天玑 MT6991 25060RK16C）安装 1.9.18 / 1.4.14 后，`hymt|vox` × `runtime` 4/4 通过：天玑 HyTrans（8 核 CPU）ASR/OCR 预热均 `result=ok`、`overlapOk=true`；骁龙 HyTrans（6 核 Hexagon）ASR 预热 `ok`、OCR `skip-mem avail=710 required=768`、Hexagon `cpuTranslationOverlap=false`；骁龙 VoxTrans ASR `skip-mem avail=967 required=1024`、OCR `ok`；天玑 VoxTrans ASR/OCR 均 `ok`。两台设备 `hymt|vox` × `ui|translate|intercom` 12/12 通过（骁龙 HyTrans 34.8 tok/s、天玑 HyTrans 24.9 tok/s；对讲 0.3–0.8s），无 `crash.log`；`node --check`、`./gradlew test`、`build-and-sign.ps1`、`verify-release` 的对齐/哈希/文档一致性检查通过（WSL 缺 `unzip`，APK 无 `assets/bundled/` 已单独核对为 0）。
- 产物：`dist/HyTrans-1.9.18-debug.apk`（SHA-256 `ba7e23023f557f723cb799e579eb947dfefbcf7d918bb5ef26b6f461a519a2b3`，94,433,338 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.14-debug.apk`（SHA-256 `a34e04a52af5a6ac783cdfc4598b21cf314500809cdf29558158bf13d605862b`，141,323,819 字节 ≈ 135 MiB）。

## HyTrans v1.9.17 (versionCode 38) / VoxTrans v1.4.13 (versionCode 28)
- **预热策略（按页面/语种）**：
  - 进入语音浮层、切换到对讲页、对讲切换语种/交换语种/开始录音、进入 OCR 子页时后台预热对应引擎；ASR 按当前语种路由（不改 `langHint`），对讲预热双方语种；识别/录音/导入/模型包安装中跳过。
  - Parakeet QNN 首次需 12–28 秒编译 NPU 缓存，仅在已有 context 时参与预热，后台不触发首次编译；VoxTrans 启动不预热 QNN。
  - 预热前经内存门槛 `MemoryBudget.canPrewarm`（预留 512 MB）；可用内存读取失败（-1）放行。
  - 预热成功发 silent 的 `asrReady/parakeetReady/ocrReady`，前端只刷新状态与渲染，不弹 toast、不打断进行中的任务；离开 OCR 页或预热期间已离开则释放，不驻留。
- **`onTrimMemory` 驱逐与加载前内存准入**：
  - `onTrimMemory` 在后台线程执行：`RUNNING_CRITICAL/COMPLETE` 激进驱逐（OCR → 非当前 ASR → 多余 Vox worker，保留 1 个）；其余级别常规驱逐（OCR、非目标 ASR、多余 worker）。不触碰翻译引擎，不打断录音/识别/进行中的 OCR。
  - 新增 `MemoryBudget`（SenseVoice 512 / Parakeet CPU 800 / Parakeet QNN 1200 / OCR 256 MB，加载余量 256 MB）；`onBeforeEngineLoad` 回调 `ensureAdmission`，可用内存 < 估算需求 + 256 MB 时按同顺序驱逐但不阻断用户加载。
  - `getDiagnostics()` 增加 `cores/lastTrimLevel/translationBusy/asrThreadsSense/asrThreadsParakeet/cpuTranslationOverlap/ocrViewActive`。
- **并发阶段线程预算**：
  - 新增 `ThreadBudget`：翻译线程按可见核心分配（≥8 核最多 4、6 核最多 3、更少 c-2）；ASR 串行取期望值不扣核，CPU 翻译并发（HyTrans 非 Hexagon / VoxTrans）时扣除翻译线程并为 ≥6 核预留 1 核（如 8 核 4+3+1、6 核 3+2+1）；Hexagon NPU 翻译不占 CPU 核不扣减；Parakeet QNN 记 0。
  - JS 在 `voxTranslateText/streamChat` 以引用计数经 `Android.setTranslationBusy` 上报，`try/finally` 成对释放；`EngineCapabilities.tuned.threads` 改用 `ThreadBudget` 并新增 `cores`。
  - 已加载 CPU ASR 线程数超过并发预算时，在该引擎下一次识别前重载为低线程（只降不升，QNN 不受影响，避免反复重载抖动）。
- **综合审查修复**：
  - Vox worker 池并发：`vxWorkers` 改访问序 LinkedHashMap 实现 LRU；翻译不再持全局锁做进程 I/O，worker 加独立锁与 closed 状态，驱逐/停止改为锁内摘除、锁外销毁并 `waitFor(500ms)` 后强杀。
  - OCR 生命周期：`ensureOcrLoaded`/`runOcrImage`/延迟释放加 `ocrLock` 与状态原子化；下载/导入/模型包重置 OCR 统一走 `resetOcrEngineLocked()`；JS OCR 翻译在 `ensureEngineReady` 后与结果回调中检查是否仍在 OCR 页，避免离开后仍启动翻译。
  - 语音：录音线程捕获本轮 `AudioRecord`/缓冲区局部引用并加 `recordGen` 代际校验；`asrImporting`/`modelPackImporting` 互斥覆盖 ASR/Parakeet/QNN 导入、下载与删除，下载 busy 标志改 `finally` 复位；关闭语音面板后迟到的 `asrError` 不再弹 toast/进入 error 态。
  - 其他：release 包关闭 WebView 远程调试（仅 `FLAG_DEBUGGABLE` 开启）；`getExternalFilesDir` 为 null 时回退 `filesDir`；TTS 状态字段改 `volatile`；`STOP_ENGINE` 广播改后台执行避免 ANR；`readDocx` 限制 `word/document.xml` ≤32 MB 防压缩炸弹；下载 User-Agent 改用实际版本号。
- **测试**：新增 `ThreadBudgetTest`、`MemoryBudgetTest`；`node --check`（app.js/ocr.js）、`./gradlew test`、双 flavor debug 构建与签名（`scripts/build-and-sign.ps1`）通过；真机本次未连接。
- 产物：`dist/HyTrans-1.9.17-debug.apk`（SHA-256 `d9aab8af511f7ef602a21d153cbe0e3f1a616e83eb6c86339230d752c8ce566e`，94,433,338 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.13-debug.apk`（SHA-256 `166ca9ac73c963c6fbbec98c9f0350d56f355f7059cb9d09957fbaab0f3b1d34`，141,323,819 字节 ≈ 135 MiB）。

## HyTrans v1.9.16 (versionCode 37) / VoxTrans v1.4.12 (versionCode 27)
- **开源协议切换为 MITNC-1.0（MIT + NO CLAUDE License）**：
  - 根目录 `LICENSE` 更新为官方 MITNC-1.0 条款（SPDX：`LicenseRef-MITNC-1.0`），版权人“略懂的大龙猫”；除 Anthropic, PBC 及其关联方、员工/代理、爬虫与训练/评测管线及 Claude 等产品外保留 MIT 式使用、修改、分发与商用授权。
  - README 第 9 节与 `THIRD_PARTY_NOTICES.md` 明确 MITNC-1.0 属于 source-available（源代码可用）许可、非 OSI 开源许可；第三方组件仍适用各自上游许可。
- **开源大模型生成说明**：README 底部强调“本项目代码与说明文档使用开源大模型辅助生成”；App 内许可弹窗改名为“许可与开源说明”，新增原创代码 MITNC-1.0 与开源大模型辅助生成说明。
- 验证：`node --check`、`./gradlew test`、双 flavor debug 构建与签名、`zipalign -c -P 16 4`、`scripts/verify-release.sh` 通过；真机本次未连接。
- **仓库隐私清理**：`keystore/debug.keystore` 取消 Git 跟踪并加入 `.gitignore`，构建脚本改为本地自动生成调试签名；重写 Git 历史移除调试 keystore、真机序列号与旧邮箱，README 移除签名口令说明。
- 产物：`dist/HyTrans-1.9.16-debug.apk`（SHA-256 `c18badbfc84c805b67185cd3eb854008fcf3a77171df4c002a21136d380583ff`，94,416,954 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.12-debug.apk`（SHA-256 `21e183fd8b21856e59af4e09ee811ab830ed488b9b68b36a1f709493d1c063f6`，141,307,435 字节 ≈ 135 MiB），通过 16KB 对齐与模型包索引检查。

## HyTrans v1.9.15 (versionCode 36) / VoxTrans v1.4.11 (versionCode 26)
- **标签页合并与模型包入口优化**：
  - 底部导航「文档」「OCR」合并为「文档/OCR」（底部导航 7→6 项），页内以「文档翻译 / 图片 OCR」分段切换；保留 `switchTab('ocr')` 兼容映射，文档选择后自动切回文档翻译，切换离开 OCR 分段或退出页面释放 OCR 引擎并保留已加载 ASR 模型。
  - 设置页顶部新增独立「离线模型包」主卡片与全宽主按钮「导入离线模型包」；「模型」卡仅保留右上角次要按钮「导入 GGUF（备用）」，空模型列表提示同步指向顶部入口。
  - 验证：`node --check` 通过；Headless Chrome 390×844 页面级测试（底部 6 项、子页切换、OCR 视图状态、独立模型包卡片）通过；`./gradlew test`、双 flavor debug 构建与签名、`zipalign -c -P 16 4`、`scripts/verify-release.sh` 通过；真机本次未连接。
- 产物：`dist/HyTrans-1.9.15-debug.apk`（SHA-256 `27159a77b15d764b766cd31af3d39706b4e819b6d96eb67eebd4674a01ea9062`，94,416,954 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.11-debug.apk`（SHA-256 `9582d17c35fc2db5a29230da6c09e1fb78c1c59cb2df730180d48bd6156405e1`，141,307,435 字节 ≈ 135 MiB），通过 16KB 对齐与模型包索引检查。

## HyTrans v1.9.14 (versionCode 35) / VoxTrans v1.4.10 (versionCode 25)
- **开源发布前 CI/Lint 修正**：为动态注册跨 App TTS/HTP 广播接收器的 Android 13 以下兼容分支补充 `@SuppressLint("UnspecifiedRegisterReceiverFlag")`，Android 13+ 仍使用 `RECEIVER_EXPORTED`；`./gradlew test lint` 通过。
- **仓库准备**：新增根目录 MIT `LICENSE`，README 增加许可证/第三方许可说明；脱敏测试文档中的真机序列号；模型/APK/模型包 zip 保持 Git 忽略，不入库。
- 产物：`dist/HyTrans-1.9.14-debug.apk`（SHA-256 `895f93a4d55f9b6f2fa76b3a717c38c3eb7e274f6c88a4bc65874f85024cb03f`，94,416,954 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.10-debug.apk`（SHA-256 `5d2a84237a1197bd32a1cb106f2761b5d041b443590cc917a0313ab357811513`，141,307,435 字节 ≈ 135 MiB），通过 16KB 对齐与模型包索引检查。

## HyTrans v1.9.13 (versionCode 34) / VoxTrans v1.4.9 (versionCode 24)
- **TTS 稳定性与引擎回退（骁龙联想 TTS / 天玑小米 TTS）**：
  - 定位骁龙默认 TTS `com.lenovo.menu_assistant.hd` 为联网云端引擎：离线日志 `network is not available` 后立即 onDone 无音频；联网可正常合成。并非 App TTS 代码回归。
  - App 在当前 TTS 引擎无法设置目标语言时，自动枚举设备上其他 TTS 引擎并尝试切换（如可用则使用）；所有引擎均不可用时提示「无法朗读：当前没有可用的系统语音引擎」。
  - 保留同语系语言回退（zh-TW/zh-HK/yue→zh-CN、en-GB→en-US）；按反馈**移除语言回退/离线类提示文案**，回退静默执行；诊断保留 `ttsReady/ttsEngine/ttsLocale`；onError 才提示合成失败。
  - 真机验证：天玑 1.9.13/1.4.9 小米离线引擎 zh-CN/en-US/en-GB 直接成功、zh-TW/zh-HK/yue 静默回退 zh-CN；骁龙联网 zh-CN 正常 onStart/onDone，离线自动尝试其他引擎后走失败提示。
- 产物：`dist/HyTrans-1.9.13-debug.apk`（SHA-256 `7a71b923e2f50426e4927b1cfb3b940366807d6820d21b533ef818cbffa520ea`，94,429,242 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.9-debug.apk`（SHA-256 `3b90d6bbdf3dd41a219f20c792d7c8c89e0079795447d733c5c9b7a59e88483e`，141,315,627 字节 ≈ 135 MiB），均通过 16KB 对齐与模型包索引检查。

## HyTrans v1.9.12 (versionCode 33) / VoxTrans v1.4.8 (versionCode 23)
- **修复天玑 TTS 朗读误报“不支持”**：
  - 根因：`speakNow()` 直接对 `zh-TW`/`yue(zh-HK)` 等地区标签调用 `setLanguage()`，小米默认语音引擎只支持 `zh-CN` 等部分 locale 返回 `-2`，旧逻辑直接提示不支持；`LANG_MISSING_DATA` 与 `LANG_NOT_SUPPORTED` 也未区分。TTS 代码自 Git 基线 未发生提交级修改，属于历史脆弱判定在地区变体/引擎组合下暴露。
  - 修复：新增 `ttsLocaleCandidates()` 同语系回退（繁中/粤语→zh-CN/zh、en-GB→en-US/en、其他→Locale(language)、最后默认 locale）；区分缺少语音数据/未安装语音包/完全不支持；同语系回退不弹误报；日志与 `getDiagnostics()` 增加 TTS 引擎/locale/ready 状态。
  - 真机验证（天玑 REDMI K80 Ultra / Android 17，`com.xiaomi.mibrain.speech`）：zh-CN/en-US/en-GB 直接朗读，zh-TW/zh-HK/yue 回退 zh-CN 正常，fr/de 回退默认中文并提示未安装语音包；骁龙/天玑均已安装。
- 产物：`dist/HyTrans-1.9.12-debug.apk`（SHA-256 `7cecd4c6cc20b3d56ba4225120f660c4813c94fa74f1ae813cb6b935e0ade017`，94,416,954 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.8-debug.apk`（SHA-256 `1a2b614a1657f2e7f2fdcf8770debd96849e3066376ce2f30b5ec53d5d7dd6a9`，141,307,435 字节 ≈ 135 MiB），均通过 16KB 对齐与模型包索引检查。

## HyTrans v1.9.11 (versionCode 32) / VoxTrans v1.4.7 (versionCode 22)
- **修复对讲模式英语→中文不翻译（严重回归）**：
  - 根因：`translateIntercomTurn()` 只传 `srcCode/tgtCode`，HyTrans 分支 `translateText()` 却用全局 `settings.target` 的 `buildPrompt()`，`buildIntercomPrompt()` 自基线起定义但从未调用；主界面目标为英文时对讲 B 英语→A 中文被按“翻译成英文”处理。VoxTrans 分支原本使用 `srcCode/tgtCode`，一直正常。
  - 修复：对讲显式传 `buildIntercomPrompt(text, srcCode, dstCode)`；并在统一入口让 `buildPrompt(text, targetCode)` 支持目标覆盖、HyTrans 的 `translateText()` 使用 `opts.prompt || buildPrompt(text, opts.tgtCode)`，消除同类调用遗漏；排查文本/文档/OCR/对讲/VoxTrans 全部调用点。
  - 体验细节：对讲 ASR 性能记录补充 backend；模型包取消导入提示改为「已取消导入模型包」。
- **自动化回归**：新增 `scripts/smoke/check_intercom.js` 与 `run.js <hymt|vox> intercom`（故意将主界面目标设为英文，验证对讲 B 英语→A 中文输出）。骁龙真机结果：HyTrans「嗨，你今天怎么样？」、VoxTrans「你好,你今天过得怎么样?」，两版本冒烟通过；`ci.sh`、`verify-release.sh` 通过。
- 产物：`dist/HyTrans-1.9.11-debug.apk`（SHA-256 `cf5c08566a15463d4dd655c4e84779d6d8c228dc9cd669048a397514ce679659`，94,416,954 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.7-debug.apk`（SHA-256 `ef2b6d3751bad5cd7a3c8a96a8996adadb8be59b506802a5461d606d6c02a78a`，141,307,435 字节 ≈ 135 MiB），均通过 16KB 对齐与模型包索引检查。

## HyTrans v1.9.9 (versionCode 30) / VoxTrans v1.4.5 (versionCode 20)
- **离线完整模型包方案落地**：
  - APK 移除内置模型恢复轻量：HyTrans 约 90 MiB、VoxTrans 约 135 MiB；每个 App 只保留一个离线完整模型包（`HyTrans-FullPack-1.0.0.zip` 2.11 GB / `VoxTrans-FullPack-1.0.0.zip` 1.74 GB），一次导入全部模型。
  - 设置页模型卡新增「导入模型包」按钮与说明；新增 `Android.importModelPack()`（SAF 选 zip）及流式安装器：校验 `manifest.json`（首条目）、schema/App 变体/设备约束/路径安全/空间（含 QNN context 余量）、逐文件 size+SHA-256，`.packpart` 临时文件 + 原子替换，失败清理不覆盖旧模型；QNN 文件按设备约束安装/跳过并清理旧 context；完成后重置 ASR/OCR/引擎状态、刷新模型列表并自动启动翻译模型。
  - 事件新增 `modelPackImported` / `modelPackError`；进度复用 `modelImportProgress`；保留单文件 GGUF/ASR/OCR/QNN 导入下载作为高级备用；移除 `BundledModels` 与 `bundledModelsReady` 逻辑。
- **模型包**：`resources/packs/` 仅保留两个 FullPack + `index.json`/`manifests`/`SHA256SUMS`/`README.md`；`build-model-packs.py` 同步精简；`verify-release.sh` 改为检查 APK 不含 `assets/bundled/` 且索引仅含两个 FullPack。
- **真机验收（骁龙 8 Gen 3，Android 16）**：通过系统文件选择器分别导入 VoxTrans-FullPack 与 HyTrans-FullPack：均触发 `modelPackImported`、逐文件 SHA-256 与源一致（VoxNexus/Parakeet CPU/Hy-MT3），VoxTrans 安装 QNN 4 文件（`skipped=0`）到内部目录；翻译冒烟通过（HyTrans 0.29s / 37.9 tok/s，VoxTrans 0.52–0.86s）；`hymt/vox ui|translate`、`ci.sh`、`verify-release.sh` 通过；天玑未连接。
- 产物：`dist/HyTrans-1.9.9-debug.apk`（SHA-256 `9cb00b6102ef6bbf52e52d26a20b61186b15559e606e93809eeef87e72fe0001`，94,416,954 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.5-debug.apk`（SHA-256 `6c328045f7f20ae7e40e120589b1f46fe673fcfb8a0d7ec3ea5f0761c5d082b4`，141,307,435 字节 ≈ 135 MiB），安装到骁龙验证机并推送 `/sdcard/Download/`。

## HyTrans v1.9.8 (versionCode 29) / VoxTrans v1.4.4 (versionCode 19)
- **单 App 稳定优先收敛**：
  - 跨 App HTP 互斥广播前先检查对端 App 是否安装；未安装时不发广播、不等待 350 ms，单 App 用户不承担跨 App 延迟。
  - 内置模型释放前检查内部可用空间（缺失资产总大小 + 32 MB 余量）；不足时跳过复制并返回错误，`bundledModelsReady.error` 在模型空列表显示释放失败原因，避免写满存储或留下半成品；`getDiagnostics()` 增加 `bundledSynced/bundledError`。
  - 文档明确“单 App 独立运行是主场景，跨 App 互斥是两 App 同时安装时的附加保护”。
- **验证（骁龙 8 Gen 3）**：`hymt/vox ui|translate` 冒烟通过（HyTrans 0.45s / 34.2 tok/s；VoxTrans 1.05s）；`ci.sh`、`verify-release.sh` 通过；天玑未连接。
- 产物：`dist/HyTrans-1.9.8-debug.apk`（SHA-256 `0572f8f4e0d1154b9762dc07b2eee827a5d8db8d1bafa436e2306b8c33c4383c`，365,576,777 字节 ≈ 349 MiB）、`dist/VoxTrans-1.4.4-debug.apk`（SHA-256 `30935c7cde286f7bcda1e21c4bdf6fa25b0e5233973076094c616686d6aaa828`，775,319,706 字节 ≈ 740 MiB），均通过 16KB 对齐与内置模型资产校验。

## HyTrans v1.9.7 (versionCode 28) / VoxTrans v1.4.3 (versionCode 18)
- **阶段收尾与代码审计修复**：
  - 修复 `STOP_ENGINE` 广播在 HyTrans `loading` 阶段到达时的竞态：广播处理先递增 `serverGen` 再停止并上报状态，启动线程创建进程前校验 gen 直接退出；实测 loading 阶段广播后 server 保持 `stopped`、无 `libllama_server.so` 进程、系统可用内存约 3.7 GB。
  - 修复 Gradle `syncBundledModels` 在无模型 CI 构建后补模型可能被误判 UP-TO-DATE：增加 `outputs.upToDateWhen { false }`，每次构建增量检查内置模型。
- **文档完善**：新增 `docs/DEVELOPMENT_LOGIC.md`（阶段开发逻辑、架构调用链、模型交付/引擎/硬件协同、核心数据总表、防错清单、发布流程、限制与文档地图）；同步更新 FINAL_REPORT、ARCHITECTURE、RUNTIME_TEST_MATRIX、ENGINE_SELECTION、README、resources/README、NPU_QNN。
- **最终验证（骁龙 8 Gen 3，Android 16）**：`hymt/vox ui|translate` 冒烟通过（HyTrans 0.41s / 35.9 tok/s；VoxTrans 0.85s）；`ci.sh`、`verify-release.sh` 通过；天玑本次未连接。
- 产物：`dist/HyTrans-1.9.7-debug.apk`（SHA-256 `8a47025524a4a7782e0718db21b5dddddadc1235a3f6b809e6a8e1d9798e1015`，365,576,777 字节 ≈ 349 MiB）、`dist/VoxTrans-1.4.3-debug.apk`（SHA-256 `da5c5a38b0ed37be374a567a0d5831769c15409bd100cce3a545d02525e5c144`，775,319,706 字节 ≈ 740 MiB），均通过 16KB 对齐与内置模型资产校验，安装到骁龙验证机并推送 `/sdcard/Download/`。

## HyTrans v1.9.6 (versionCode 27) / VoxTrans v1.4.2 (versionCode 17)
- **基础模型内置，简化安装**：Gradle `syncBundledModels` 将 SenseVoice-Small + PP-OCRv6 small 打包进两版本 APK，VoxNexus-MT-0.6B 仅打包进 VoxTrans；首次启动由 `BundledModels` 后台原子释放到应用目录（已有有效文件不覆盖），`bundledModelsReady` 事件刷新模型列表并自动启动内置 VoxTrans 模型。**HyTrans 仅需手动导入 HY-MT3-1.8B**；Parakeet CPU/QNN 与 Huihui 仍按设备/语种手动可选。
- **内置模型保护**：模型 JSON 增加 `bundled` 标记；VoxNexus 内置模型在模型列表显示「内置」且隐藏删除按钮，`deleteModel()` 拒绝删除；`verify-release.sh` 增加内置 assets 校验（HyTrans 不含 VoxNexus、VoxTrans 必含 7 个内置模型文件）。
- **修复跨 App HTP 冲突**：增加双向广播互斥——VoxTrans 加载 Parakeet QNN 前发送 `com.hytrans.app.action.STOP_ENGINE` 请求停止 HyTrans Hexagon 引擎（等待 350 ms）；HyTrans 启动 Hexagon 前发送 `com.hytrans.vox.action.RELEASE_QNN` 请求释放 VoxTrans QNN。实测广播停止 HyTrans server 后可用内存回到约 3.57 GB。
- **继承 v1.9.5/1.4.1 防误设置**：QNN 无 CPU 兜底警告、HTP 互斥提示、QNN 导入空间预检、诊断信息补全等保持生效；新增运行实测矩阵/内置模型验证结果见 `docs/RUNTIME_TEST_MATRIX.md`。
- **真机验证（骁龙 8 Gen 3，Android 16）**：模拟缺失后启动 VoxTrans 自动释放 VoxNexus/SenseVoice/OCR 且 SHA-256 与 `resources/models/` 一致（翻译 0.71s）；HyTrans 自动释放 SenseVoice/OCR，手动 HY-MT3 加载后 Hexagon 翻译 0.40s / 35.9 tok/s；内置 VoxNexus 删除被拒；`hymt/vox ui|translate` 冒烟通过；天玑未连接。
- 产物：`dist/HyTrans-1.9.6-debug.apk`（SHA-256 `f060a6e104a977e7bafbf77512273f974d3ab3bb250d1fa2468da5f99f54abc5`，365,576,777 字节 ≈ 349 MiB）、`dist/VoxTrans-1.4.2-debug.apk`（SHA-256 `7ae1e84d0de54054e2b6abcc92c9f4a826761023e031f3ef49708da353f54149`，775,319,706 字节 ≈ 740 MiB），均通过 16KB 对齐校验并安装到骁龙验证机。

## HyTrans v1.9.5 (versionCode 26) / VoxTrans v1.4.1 (versionCode 16)
- **运行场景实测矩阵**：新增 `docs/RUNTIME_TEST_MATRIX.md`，汇总正常/降级/故障/冲突场景（模型缺失、导入取消、无 CPU 兜底、跨 App HTP 占用等）的预期、实测与规避措施，并列出采集缺口。
- **防误设置加固**：
  - QNN 详情固定提示「勿与 HyTrans Hexagon 同用」；首次 QNN 加载 Toast 提示停止 HyTrans Hexagon 翻译。
  - QNN 已就绪但未安装 CPU 兜底模型时，徽章显示「已就绪·无兜底」，详情与引擎说明明确警告；不再误显示「CPU 兜底」。
  - QNN 模型导入前检查内部存储空间（所选文件体积 + 未生成 context 时 650 MB / 已有 context 时 16 MB 余量），不足直接报错且不开始复制。
  - `getDiagnostics()` 补充 `parakeetQnnSupported/qnnReady/qnnContextReady/qnnSize/parakeetBackend` 与 `ocrReady/ocrLoaded/ocrSize`。
- **真机验证（骁龙 8 Gen 3，Android 16）**：确认 HyTrans Hexagon 切后台仍保留 `libllama_server.so` 与 HTP/约 1.9 GB 可用内存占用；VoxTrans QNN 就绪且无 CPU 兜底时新警告文案生效（测试后恢复模型）；缺少 tokens.txt 时正确降级 CPU；取消 QNN 导入状态不变；HyTrans 1.9.5 Hexagon 翻译 0.34s / 34.4 tok/s；VoxTrans 1.4.1 翻译 0.82s；`hymt/vox ui|translate`、`ci.sh`、`verify-release.sh` 通过。天玑设备本次未连接。
- 产物：`dist/HyTrans-1.9.5-debug.apk`（SHA-256 `3de118106c6f73ce0a5536ee267abef8005e5f248d393a1a0495d00540da9909`，94,400,570 字节）、`dist/VoxTrans-1.4.1-debug.apk`（SHA-256 `e1ffd5932823d582e3ed0119da9bca7cdf0e8ae3f212c0f4f9ae1f5792580ead`，141,286,955 字节），均通过 16KB 对齐校验并安装到骁龙验证机。

## HyTrans v1.9.4 (versionCode 25) / VoxTrans v1.4.0 (versionCode 15)
- **VoxTrans 可选 Parakeet QNN（骁龙 Hexagon NPU，仅 VoxTrans）**：新增 `ParakeetQnnEngine.kt`，在骁龙 SM8650/SM8635/SM7675（HTP v75）上使用官方 sherpa-onnx 2.0.2 QNN 预编译 JNI（`provider="qnn"`、`model_type="nemo_transducer"`、`htpPerfMode=true`）运行 Parakeet TDT 0.6B v3，>10s 音频按 10s 分块；天玑及其他平台/加载或识别失败自动回退既有 CPU Parakeet GGUF。
- **模型管理与存储**：QNN 模型必须放 App 内部存储 `files/parakeet_qnn/`（绕开 Android linker namespace 限制）；设置页新增「Parakeet QNN」行，支持 SAF 多选导入 4 文件（`libencoder.so`/`libdecoder.so`/`libjoiner.so`/`tokens.txt`，ELF/大小校验、原子替换、导入后清理旧 context）与二次确认删除；`getParakeetStatus()` 增加 `qnnSupported/qnnReady/qnnSize/qnnContextReady/qnnReason/qnnLoaded/backend`，`asrResult` 增加 `backend`；路由徽章/性能行/对讲标签显示 Parakeet QNN 或 CPU 兜底。
- **首次加载**：无 context 缓存时生成约 617 MB `encoder.bin`/`decoder.bin`/`joiner.bin`（约 12–28 秒，UI 提示约 30 秒），之后加载约 1.7–2.4 秒；模型 596 MB + 缓存合计约 1.2 GB 内部存储；热态识别约 250ms/10s（RTF ≈ 0.025–0.039），较 CPU（RTF ≈ 0.13–0.15）快约 3.5–4.3×。
- **HyTrans 保持原方案**：QNN 行隐藏/不启用（`qnnSupported=false`，原因「仅 VoxTrans 支持 QNN 加速」），翻译 Hexagon NPU/KleidiAI CPU 与 CPU Parakeet 行为不变；**SenseVoice QNN、RapidOCRLite Vulkan 按确认暂不落地**。
- **打包/资源/许可**：voxnexus jniLibs 18→23 个 `.so`（新增 QNN v75 运行库 5 个约 86 MiB；`libsherpa-onnx-jni.so` 替换为 QNN 预编译版；`libonnxruntime.so` 不变），VoxTrans APK 约 50→135 MiB；HyTrans 仍为 30 个 `.so`/约 91 MB。新增 `resources/models/parakeet_qnn/`（596 MiB）、`resources/licenses/qnn/{NOTICE.txt,LICENSE.pdf}`、`scripts/fetch-parakeet-qnn-model.sh`；`resources/SHA256SUMS` 更新为 34 项；同步 README/ARCHITECTURE/NATIVE_LIBS/FINAL_REPORT/THIRD_PARTY_NOTICES/benchmark 报告。
- **真机验收（骁龙 8 Gen 3，SM8650Q / Android 16）**：VoxTrans 通过系统文档选择器实际导入 4 个 QNN 文件（内部哈希与资源一致，UI 显示已就绪/首次加载约 30 秒）；QNN 加载/识别输出与 CPU 一致、`backend:"qnn"`；替换 JNI 后 SenseVoice CPU 正常；删除 QNN 模型后回退 CPU `backend:"cpu"` 正确；HyTrans QNN 行保持隐藏且 Hexagon 翻译正常（0.44s / 35.3 tok/s）；VoxTrans 翻译 0.65s；`hymt ui|translate`、`vox ui|translate` 冒烟均通过。
- 产物：`dist/HyTrans-1.9.4-debug.apk`（SHA-256 `888e5463173cdfa03b405a6e35a370a78e05e53daa16b05f1b4f420ec7a8fb2f`，94,396,474 字节）、`dist/VoxTrans-1.4.0-debug.apk`（SHA-256 `3f1376877aa358ac392470635983ccf028ac53d45f252323279c82f70d455008`，141,286,955 字节），均通过 16KB 对齐校验并安装到骁龙验证机。

## HyTrans v1.9.3 (versionCode 24) / VoxTrans v1.3.3 (versionCode 14)
- **软件工程与维护加固（全部落地）**：
  - 版本单源：`version.properties`（Gradle/构建/校验脚本统一读取）；移除 HTML/JS 硬编码版本，由 `getDeviceInfo().versionName` 注入；新增 `scripts/bump-version.sh`。
  - 测试与 CI：新增 JUnit 单测 `AsrRoutingTest`/`OcrDocxWriterTest`/`AppLoggerTest`（双 flavor 均通过）；新增 `scripts/ci.sh`、`.github/workflows/ci.yml`；新增 `scripts/smoke/run.js` 自动 adb forward + DevTools URL 冒烟。
  - 模块拆分：`AsrRouting`、`OcrDocxWriter`、`AppLogger`；前端 OCR 迁移至 `ocr.js`；一次性后台任务统一使用 `hytrans-io` 线程池。
  - 路由配置单一来源：`assets/asr_routes.txt` + Bridge `getAsrRoutingConfig()`，Java/JS 共用。
  - 边界与完整性：历史记录增加单条/总量限制与配额降级；OCR/SenseVoice/Parakeet 下载/导入增加 SHA-256 校验；相机临时照片启动清理 24h 残留；全局 `[hidden]` 约束；`files/crash.log` 崩溃日志纳入诊断。
  - 安全与发布：仅本机回环允许明文（`network_security_config.xml`），WebView 关闭 content/file-from-file；release 启用 R8 + 资源压缩 + `proguard-rules.pro`，支持环境变量注入正式签名。
  - 构建对齐与可复现：`build-and-sign.ps1` 补齐 JS 检查/SHA-256/`VERIFY_DOCS`；`build-ppocr-jni.sh` 固定 RapidOCRLite 提交 `3ee105a`。
- 验证：`./gradlew test assembleHymtDebug assembleVoxnexusDebug`、`assembleHymtRelease`（R8）、`node scripts/smoke/run.js hymt ui|translate`、`vox ui`、`verify-release.sh` 全部通过；骁龙真机安装并回归翻译/OCR 模型就绪/版本显示。天玑设备本次未连接。
- 产物：`dist/HyTrans-1.9.3-debug.apk`（SHA-256 `bc5f9bb8762555365a3abe760f83a26fa748c9775250c9a03ec6b5593245a2f4`）、`dist/VoxTrans-1.3.3-debug.apk`（SHA-256 `3ffe5c9b589b05e3c5cd5e030cd535288c9b1a2990dbcc9ace6bb6a992add97d`），均通过 16KB 对齐校验并安装到骁龙验证机。

## HyTrans v1.9.2 (versionCode 23) / VoxTrans v1.3.2 (versionCode 13)
- **OCR 支持直接拍照**：OCR 页新增「拍照」按钮 `#btnOcrCamera`；原生通过 MediaStore 创建临时照片（`Pictures/HyTrans/OCR_yyyyMMdd_HHmmss.jpg`）并调用 `ACTION_IMAGE_CAPTURE`，无需新增 CAMERA 权限；识别完成后自动删除临时照片，取消/启动失败同样清理并复位进度状态。
- **修复未选图时界面异常**：`.ocr-preview-wrap` 的 `display:flex` 覆盖了 `hidden` 属性导致初始显示破图占位框，新增 `.ocr-preview-wrap[hidden]{display:none}`；选择区补充拍照按钮与提示文案，空识别结果隐藏原文/译文卡并提示重试。
- 同步更新架构文档、README、FINAL_REPORT 与冒烟脚本（新增 `ocrCam` 检查）。
- 真机验收（骁龙 8 Gen 3，HyTrans/VoxTrans）：初始页预览框 `display:none` 无破图；点击拍照调起 ZUI 相机、确认返回后完成 OCR（约 0.3s）并显示预览、临时照片清理无残留；取消拍照状态复位；空结果隐藏卡片；两个版本 UI 冒烟通过。天玑设备本次未连接。
- 产物：`dist/HyTrans-1.9.2-debug.apk`（SHA-256 `e57195db0c9f2d2f1e45b0bd62606274aa475173c00c5ea74b0da308c879789d`）、`dist/VoxTrans-1.3.2-debug.apk`（SHA-256 `7db7f2df4d834d9a11ca85b7d435d229f2d6c039f2d74abd5e85f821c9402338`），均通过 16KB 对齐校验并安装到骁龙验证机。

## HyTrans v1.9.1 (versionCode 22) / VoxTrans v1.3.1 (versionCode 12)
- **OCR 模式保留 ASR 模型**：根据实测性能反馈，切换到 OCR 页时不再自动调用 `releaseAsrEngines()` 卸载 SenseVoice/Parakeet，已加载的 ASR 引擎保留在内存中，避免来回切换页面后语音识别需要重新加载；`releaseAsrEngines()` 仍保留为手动 Bridge 接口，离开 OCR 页仍会卸载 OCR 引擎，翻译模型保持加载。
- 同步更新文档中的模式隔离说明与版本号。
- 产物：`dist/HyTrans-1.9.1-debug.apk`（SHA-256 `718d84a33da6e748bdfae3a656fc672b43a175acac304fe7c5f629ace4ba01ec`）、`dist/VoxTrans-1.3.1-debug.apk`（SHA-256 `e8d7035272954285d8043652a6517cc0c39e152f4604063ecd2e9de572fd6e26`），均通过 16KB 对齐校验并安装到骁龙验证机。

## HyTrans v1.9.0 (versionCode 21) / VoxTrans v1.3.0 (versionCode 11)
- **新增 OCR 图片翻译模式（PP-OCRv6 small）**：底部导航新增「OCR」页（源/目标语言、选择图片、预览、可编辑识别文本、自动流式翻译、复制/朗读、保存 **TXT / MD / DOCX**）；历史记录新增 `OCR · 文件名` 标签；输出区接入「回到底部」。
- **OCR 引擎与模型**：接入 RapidOCRLite v5.0.0a18（纯 C++20，Apache-2.0，`libppocr_jni.so` 约 1.7 MB，源码 `third_party/ppocr_jni/`、重编脚本 `scripts/build-ppocr-jni.sh`）；支持 PP-OCRv6 small det/rec/dict（约 31 MB）与可选 PP-OCRv4 mobile cls；图片自动按 EXIF 旋转并缩放至最长边 1600，CPU 2–4 线程。设置页新增「OCR 模型」卡：`下载 OCR 模型`（ModelScope，约 30 MB）与 `导入模型文件`（多选），带进度/速度/ETA 与错误提示。
- **模式隔离**：切换到 OCR 页时停止录音并卸载 SenseVoice/Parakeet ASR 引擎，仅保留翻译模型 + OCR 模型；离开 OCR 页卸载 OCR 引擎；取消图片/文件选择正确复位忙碌状态；识别中离开/重入有防护。
- **DOCX 导出**：`exportOcrDocx` 生成最小有效 OOXML ZIP（`[Content_Types].xml`、`_rels/.rels`、`word/document.xml`，含标题/原文/译文段落，XML 转义），可在 Word/WPS 打开。
- **资源/文档**：新增 `resources/models/ppocr/` 4 个模型、`resources/licenses/rapidocrlite/LICENSE` 与 `NOTICE`，`resources/SHA256SUMS` 更新为 27 项；同步更新 README、ARCHITECTURE、NATIVE_LIBS、FINAL_REPORT、THIRD_PARTY_NOTICES。
- **真机验收（骁龙 8 Gen 3，HyTrans/VoxTrans）**：1000×560 中英混排 6 行图片识别准确率 100%、约 0.5s；自动翻译 HyTrans 1.18s（37.4 tok/s）/ VoxTrans 1.0s；TXT/MD/DOCX 均保存并校验通过（DOCX `unzip -t` 与 XML 段落正确）；编辑原文重译、历史写入、OCR 加载/卸载状态切换验证通过。天玑设备本次未连接。
- 产物：`dist/HyTrans-1.9.0-debug.apk`（SHA-256 `fb811beffb04b3f234ad16d595b7b3c3f075da9d38c26aebba5734ac749e0bc6`）、`dist/VoxTrans-1.3.0-debug.apk`（SHA-256 `b949ca82d5a1b4ef3a0552dc17702fdca401432eea4174b0034f35a02e17cb0d`），均通过 16KB 对齐校验并安装到骁龙验证机。

# 版本变更记录

## HyTrans v1.8.5 (versionCode 20) / VoxTrans v1.2.5 (versionCode 10)
- **设置页整合**：推理引擎、加速后端、生成参数合并为一张「推理引擎」卡片（`#accelSection` / `#genSection`，VoxTrans 仍隐藏加速与生成参数）。
- **下载/导入体验**：ASR 模型下载/导入进行中时按钮禁用并显示「处理中…」；进度文案增加平均速度与剩余时间估算；下载失败提示可改用本地导入（Parakeet 提示导入 GGUF）。
- **对讲引擎可见性**：每侧语言旁显示生效的识别引擎（SenseVoice / Parakeet / 不可用）；当前语言无可用引擎时麦克风禁用并带原因提示。
- **输出滚动**：译文/文档输出区新增「回到底部 ↓」按钮，用户上滑后可直接恢复自动跟随。
- **性能与诊断**：设置页停留时每 3 秒刷新应用内存；关于卡新增「第三方许可」弹窗和「复制诊断信息」（`getDiagnostics()`：版本/设备/内存/引擎/模型/ASR/日志尾部）；`voxnexus.log` 超过 2MB 自动轮转。
- **模型管理细节**：模型列表当前模型显示「当前使用」/「当前使用 · 已加载」；删除当前模型后提示自动选中的新模型（未加载）；导入同名模型提示「模型已更新」。
- **可访问性/动效**：补充图标按钮 `aria-label`、禁用按钮透明度、`prefers-reduced-motion` 关闭非必要动画；关于页作者信息保持「略懂的大龙猫」。
- 产物：`dist/HyTrans-1.8.5-debug.apk`（SHA-256 `05c928d4d2ab96687e615e9bd61a8460910389e77253f1e56bfeacba3fc70488`）、`dist/VoxTrans-1.2.5-debug.apk`（SHA-256 `2fbfd276578121fe12c66bcdf750acad8aa2f470e1b48f62643162ffffcf74dd`），均通过 16KB 对齐校验并安装到骁龙验证机。

## HyTrans v1.8.4 (versionCode 19) / VoxTrans v1.2.4 (versionCode 9)
- **作者信息：略懂的大龙猫**：关于页新增作者行（`作者：略懂的大龙猫`），`getDeviceInfo` 增加 `author`；README/FINAL_REPORT/CHANGELOG 同步署名。
- **软件工程三项落地**：
  1. **Git 版本管理**：初始化仓库并创建定版标签 `v1.8.4`；`.gitignore` 排除模型、APK、构建缓存与临时文件，源码/脚本/文档/许可证纳入跟踪；提交统一使用作者“略懂的大龙猫”。
  2. **自动化验收与发布校验**：
     - `scripts/build-and-sign.sh` 增加 `node --check` JS 语法检查、构建后输出两个 APK 的 SHA-256、可选 `VERIFY_DOCS=1` 联动校验；
     - 新增 `scripts/verify-release.sh`：校验两个 APK 存在、16KB 对齐、SHA-256 与 `docs/FINAL_REPORT.md` / `docs/CHANGELOG.md` 记录一致、README 版本一致；
     - 新增 CDP 真机冒烟脚本 `scripts/smoke/check_ui.js`（品牌/版本/作者/统一 ASR 卡片/路由/性能区）与 `scripts/smoke/check_translate.js`（翻译输出与 enginePerf/aboutMem）。
  3. **模块拆分**：新增 `ModelStore.java`（模型目录、模型列表、GGUF 校验、ASR/Parakeet 就绪判断）与 `AsrController.java`（路由语言支持表、动态线程、引擎加载、分段流式 worker/取消），`MainActivity` 通过监听器与二者协作；MainActivity 行数由 2446 降至约 2100 行。
- 产物：`dist/HyTrans-1.8.4-debug.apk`（SHA-256 `4b57014d52f68976e110c3ad04f4e073d85aee0dda2ba21773bf09529437b51f`）、`dist/VoxTrans-1.2.4-debug.apk`（SHA-256 `f5f36ba59bee83ba4a36dac7bec9f95c60f7cec6dea79c7f144cbdb0533ba9cf`），均通过 16KB 对齐校验并安装到骁龙验证机。

## HyTrans v1.8.3 (versionCode 18) / VoxTrans v1.2.3 (versionCode 8)
- **模型性能小细节展示（不新增页面）**：
  - 推理引擎卡新增 `#enginePerf`：`加载 X.XXs · 上次翻译 X.XXs · XX.X tok/s`（VoxTrans 无 tok/s 时显示输出字数）；模型切换/重新加载后自动重置并重新计时。
  - 语音识别卡新增 `#asrPerf`：`上次识别：Parakeet/SenseVoice · 线程数 · 耗时`，整句显示 `耗时/RTF/音频时长`，流式显示 `分段实时 · 停止后等待/音频时长`；`asrResult` 新增 `streamed/threads` 字段。
  - 语音模型徽章在首次使用后由「已就绪」变为「已加载」，反映引擎是否常驻内存。
  - 关于卡新增 `#aboutMem`：`应用内存 X MB · 系统可用 X GB`，通过新增 Bridge `getRuntimeInfo()`（`Debug.MemoryInfo` PSS + 可用内存）在启动和进入设置页时刷新。
- 产物：`dist/HyTrans-1.8.3-debug.apk`（SHA-256 `36bfaeeb0e3ba1af909d8e452fb851b97be7422a635ccea7d0506f5a4bc055dd`）、`dist/VoxTrans-1.2.3-debug.apk`（SHA-256 `dbaa504c64992ae8a6a9a968b7a92e8e60ddf708912fc0557c57bd95bc922f2c`），均通过 16KB 对齐校验并安装到两台验证机。

## HyTrans v1.8.2 (versionCode 17) / VoxTrans v1.2.2 (versionCode 7)
- **使用逻辑与模型生命周期审核修复**：
  - **语言级 ASR 路由**：`resolveAsrEngine/resolveAsrRoute` 按语言支持表精确匹配，不再把法语/德语等 Parakeet 专属语言在缺少 Parakeet 模型时静默回退到不支持的 SenseVoice；不支持的语言（如阿拉伯语）明确提示「当前语言暂不支持离线语音识别」，手动选错引擎时提示改用其他引擎或切换源语言。
  - **Parakeet 模型完整性**：`parakeetReady()` 除体积 ≥400MB 外增加 GGUF 魔数校验（读取文件头），损坏/错文件不再显示「已就绪」。
  - **翻译模型导入校验**：导入 GGUF 后校验 GGUF 魔数且大小 ≥1MB，避免错误文件覆盖同名已有模型。
  - **删除模型竞态**：`isServerUsing()` 同时识别 `loading/ready` 状态，加载中删除也会停止引擎；`stopServerInternal()` 清空 `activeModelPath`；删除当前模型后 UI 立即刷新引擎状态。
  - **ASR 模型导入/下载并发保护**：录音/识别中或另一模型下载/导入中拒绝新的 ASR 导入/下载并提示；SenseVoice 导入失败清理 `.part` 文件。
  - **语音防重入提示**：`asrBusy` 时通过 `asrError` 事件提示，不再只弹原生 toast 导致浮层停在请求状态。
- 产物：`dist/HyTrans-1.8.2-debug.apk`（SHA-256 `e43b822658df30ee06f1aae2c9ae7acb876850707a83e9461e4582156a86d848`）、`dist/VoxTrans-1.2.2-debug.apk`（SHA-256 `1d34fb018bd3da5f0c3bf7251a904951f0705378c3be3709395163e12b328cae`），均通过 16KB 对齐校验并安装到两台验证机。

## HyTrans v1.8.1 (versionCode 16) / VoxTrans v1.2.1 (versionCode 6)
- **SenseVoice-Small 长语音流式优化**：将 Parakeet 的分段边录边识别框架推广到两个 ASR 引擎——SenseVoice 也会在录音期间按 ≥5s+0.6s 静音或最长 10s 分段识别，语音浮层/对讲面板实时显示 `asrPartial` 预览；停止后仅补算尾段。短语音（<5s）仍保持原来的单段整句识别。片段合并按字符类型智能处理：中文/日文/韩文相邻不加空格，拉丁文本加空格。
- **细节审核修复**：录满 60s 原生主动停止录音（不依赖 WebView 计时器）；`beginRecording` 异常时取消 worker 并释放 AudioRecord；`startVoiceInputOnMain` 增加 `asrBusy` 防重入；worker 取消后不再发射 partial 事件；SenseVoice 中文/日文/韩文分片拼接更自然。
- 产物：`dist/HyTrans-1.8.1-debug.apk`（SHA-256 `061985cefb738e51c9c689f91fee3efab9006bab716f3b904f510f619b387ecd`）、`dist/VoxTrans-1.2.1-debug.apk`（SHA-256 `3f941de9cf413c99b2f21535065c33374dc3e634690e26ca2bf158817a261726`），均通过 16KB 对齐校验并安装到两台验证机。

## HyTrans v1.8.0 (versionCode 15) / VoxTrans v1.2.0 (versionCode 5)
- **Parakeet ARMv8.2 优化重编**：用 `-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+i8mm+fp16` 重新编译 `libparakeet_jni.so`（DOTPROD/MATMUL_INT8/FP16 检测全部成功），并保留 `libparakeet_jni_base.so`（ARMv8-A 基线）；`ParakeetEngine` 读取 `/proc/cpuinfo` 的 `asimddp/i8mm/asimdhp/fphp` 自动选择优化版或基线版。真机热态：骁龙 4 线程德 448ms / 英 476ms / 西 754ms / 法约 0.62–0.75s（RTF ≈ 0.12–0.17，初版 0.16–0.22）；天玑 6 线程德 430ms / 英 513ms / 西 769ms / 法 645ms（RTF ≈ 0.13–0.16，初版 0.21–0.23），整体提速约 15–35%。
- **动态线程**：`parakeetThreads()` 不再写死 4：≥8 核时高通平台（`Build.HARDWARE` 含 qcom 或 `SOC_MANUFACTURER` 为 QTI/Qualcomm）取 4（实测骁龙 6/8 线程反而更慢），其他 ≥8 核平台（如天玑）取 6（实测 6 线程比 4 线程快约 20–30%，8 线程无进一步收益）；6 核取 4；其余取 2–4。
- **长语音分段流式体验**：Parakeet 录音时按“累计 ≥5s 且停顿 ≥0.6s 或最长 10s”切块，后台 worker 边录边识别（`asrPartial` 事件）；普通语音浮层新增实时转写预览 `#voicePartial`，对讲面板实时显示已识别文本；停止后仅补算尾部（≥0.1s）并合并输出，显著减少长语音停止后的等待；取消/过短录音会终止并丢弃 worker 结果。
- 构建脚本升级：`scripts/build-parakeet-jni.sh` 同时编译优化版与基线版；APK 因新增基线库增大约 3.3 MB。
- 产物：`dist/HyTrans-1.8.0-debug.apk`（SHA-256 `75ff4aba7096be85d98c7bfd16bbd52a775b7ba331e79ae14a59e2b78dc83413`）、`dist/VoxTrans-1.2.0-debug.apk`（SHA-256 `aa6867872cf4280c0e7155bda5659abddf6e809e6b1e95139bfbd9f69c4f6ac5`），均通过 16KB 对齐校验并安装到两台验证机。

## HyTrans v1.7.2 (versionCode 14) / VoxTrans v1.1.2 (versionCode 4)
- **双引擎生命周期优化**：识别时不再卸载另一个 ASR 引擎；两个引擎按需懒加载并保留，修复中欧混合对讲（如中↔法）时每轮反复重载 SenseVoice/Parakeet 导致的额外 0.5–2s 延迟；仅在退出或重新导入/下载模型时释放。
- **状态提示细化**：语音识别卡片头部徽章改为显示「自动 · SenseVoice / 自动 · Parakeet」等实际生效结果；语音识别完成 toast 增加引擎名（`Parakeet · 0.8s` / `SenseVoice · 0.3s`）；无可用模型或语言不被所选引擎支持时给出明确提示。
- **失败清理**：SenseVoice/Parakeet 下载或导入失败时清理 `.part` 临时文件，避免残留数百 MB 半成品；Parakeet `.gguf` 仍校验大小与 GGUF 魔数。
- 产物：`dist/HyTrans-1.7.2-debug.apk`（SHA-256 `6e781d32a0bbd9374ee424bc464ffa0c839782abe135a756346c06b026db66f4`）、`dist/VoxTrans-1.1.2-debug.apk`（SHA-256 `b6262556320ea73ee421eeb971bfcb81c38158c4acff30e3af34b4aee326245d`），均通过 16KB 对齐校验并安装到两台验证机。

## HyTrans v1.7.1 (versionCode 13) / VoxTrans v1.1.1 (versionCode 3)
- **双语音识别 UI 合并优化**：原「语音识别模型」与「外语语音识别」两张卡片合并为一张「语音识别」卡片：
  - 顶部引擎选择 chips（自动 / SenseVoice / Parakeet 欧洲）+ `#asrRouteBadge` 模式与就绪状态；下方一行精简规则提示；
  - SenseVoice-Small 与 Parakeet TDT 0.6B v3 各自一行：模型名、就绪徽章、体积/语种元信息、下载/导入紧凑按钮；
  - 按当前源语言解析出的生效引擎自动高亮对应模型行（如源语言法语 + 自动 → 高亮 Parakeet；中文/英语 → 高亮 SenseVoice）；
  - 未安装的引擎 chip 禁用并给出原因；设置仍指向未安装引擎时自动回退「自动」；两个下载/导入进度区统一放进卡片。
- 产物：`dist/HyTrans-1.7.1-debug.apk`（SHA-256 `7ea7e90dce1d24328c2c2c894638ab2db7ca62737d3fb158217f875c24402f8b`）、`dist/VoxTrans-1.1.1-debug.apk`（SHA-256 `bd2e12a0012ce1561e63aedd80fb7223ba7d5d9e5e3981a8abf8857b50d949b7`），均通过 16KB 对齐校验并安装到两台验证机。

## HyTrans v1.7.0 (versionCode 12) / VoxTrans v1.1.0 (versionCode 2)
- **新增可选外语语音识别引擎 Parakeet TDT 0.6B v3 Q4_K_M**（两个版本共用，模型 485,425,504 字节 ≈ 463 MB，CC-BY-4.0，25 种欧洲语言）：
  - 新增 `third_party/parakeet_jni/`（JNI 包装 + CMake）与 `scripts/build-parakeet-jni.sh`，基于 transcribe.cpp v0.6.0 + NDK r29 静态编译单个 `libparakeet_jni.so`（约 3.2 MB，ELF 16KB 对齐），已放入 `hymt` 与 `voxnexus` 两个 flavor 的 `jniLibs/arm64-v8a/`。
  - 新增 `ParakeetEngine.kt`（init/recognize/reset，串行调用）；音频直接使用现有 16kHz 单声道 float PCM，无需重采样/临时 WAV。
  - 语音识别引擎路由：默认「自动」——中/英/日/韩/粤走 SenseVoice-Small，其他 Parakeet 支持的欧洲语言（法/德/西/意/葡/俄/乌/荷/波兰/北欧等）走 Parakeet；支持手动选择「自动 / SenseVoice / Parakeet」，Parakeet 不支持中文/日/韩会自动回退 SenseVoice；切换引擎时释放另一个 ASR 模型节省内存。
  - 设置页新增「外语语音识别」卡片：支持下载（hf-mirror，带进度）或导入 `.gguf`（校验大小 ≥400MB 与 GGUF 魔数），模型存放于 `files/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf`；未安装时 Parakeet 选项禁用。
  - 新增 Bridge：`setAsrEngine/setAsrLang/getParakeetStatus/importParakeetModel/downloadParakeetModel`；事件：`parakeetProgress/parakeetReady/parakeetError`；`asrResult` 增加 `engine` 字段。
  - 真机实测（CPU 4 线程）：骁龙 8 Gen 3 加载 0.16–0.33s，2.75–5.33s 德/英/西/法音频识别 0.46–0.87s（RTF ≈ 0.16–0.22），RSS ≈1.13 GB；天玑 9400+ 加载 0.26–0.67s，识别 0.64–1.12s（RTF ≈ 0.21–0.23），RSS ≈1.15 GB；德/英/法转写正确，西语样本 1 处多词（Q4 轻微退化）。
  - 资源：`resources/models/parakeet/` 新增 Q4_K_M 模型、LICENSE、NOTICE；`resources/SHA256SUMS` 21 个文件全部校验通过。
- **注意**：Qwen3-ASR 0.6B 仍保持放弃（不接入）。Parakeet 是可选外语/欧洲语言模型，不替代 SenseVoice 的中文/日/韩/粤能力。
- 产物：`dist/HyTrans-1.7.0-debug.apk`（SHA-256 `e4082bf548634d891085d90ba0a4a680580286cc1217beaa63ce82dc7b168941`）、`dist/VoxTrans-1.1.0-debug.apk`（SHA-256 `2f0291b4e08a5c4fa37e1fb4a23a83c104c849d1242f7ca60b0ebf388852ce21`），均通过 16KB 对齐校验。

## HyTrans v1.6.4 (versionCode 11) / VoxTrans v1.0.0 (versionCode 1)
- **双版本打包**：新增 Gradle product flavor（`hymt` / `voxnexus`），一套代码产出两个可并存安装的 App：
  - `HyTrans 离线翻译`（`com.hytrans.app`，v1.6.4）：原有 Hy-MT3 引擎、最优模式（骁龙 Hexagon NPU / 天玑 CPU）、术语表、翻译风格等全部功能。
  - `VoxTrans 离线翻译`（`com.hytrans.vox`，v1.0.0）：备选版本，内置 VoxNexus-MT 0.6B（T5Gemma2 编码器-解码器，Q4_0 QAT，33 种语言）与官方 v0.1.3 arm64 引擎；独立名称/图标/包名/模型目录，可与 HyTrans 同时安装。
- **VoxNexus 集成**：原生常驻 CLI worker 池（按语言对缓存进程，stdin/stdout 逐行协议），JS 层自动按行/句切分超长文本并通过 `Android.voxTranslate` 调用；隐藏术语表、翻译风格、加速后端与生成参数等 VoxNexus 不支持或无关的 UI；语言列表限定为 33 种（`zh-CN→zh-Hans`、`zh-TW→zh-Hant`、`tl→fil`）。
- **构建脚本**：`build-and-sign.{sh,ps1}` 同时构建、16KB 对齐并签名两个包：`dist/HyTrans-1.6.4-debug.apk`、`dist/VoxTrans-1.0.0-debug.apk`。
- 新增 `resources/models/VoxNexus-MT-0.6B-Q4_0.gguf` 与 `resources/licenses/voxnexus-mt/`（VoxNexus MT Community License 1.0 + Gemma Terms + 引擎 MIT）。

- **定版验收与文档**：新增 `docs/FINAL_REPORT.md` 汇总定版方案与真机数据；`README.md`、`docs/ARCHITECTURE.md`、`docs/NATIVE_LIBS.md`、`docs/NPU_QNN.md`、`resources/README.md`、`THIRD_PARTY_NOTICES.md`、`resources/SHA256SUMS` 全部按双版本/最终资源更新。
  - 翻译实测（App 内端到端）：VoxTrans 在骁龙快约 2.6–4.0×、天玑快约 3.6–4.9×；HyTrans 骁龙 Hexagon NPU 36 tok/s、天玑 KleidiAI CPU 21–22 tok/s。
  - 语音识别评估：实测 SenseVoice-Small 比 Qwen3-ASR 0.6B（llama.cpp Q8/Q4）快约 10–18×（RTF 0.02–0.03 vs 0.20–0.57），且 Qwen3-ASR 模型 699–985 MB、无官方 Q4/第三方 Q4 不兼容 llama.cpp，**决定不接入 Qwen3-ASR**，继续使用 SenseVoice-Small。
  - 部署修复：VoxTrans 天玑首次部署时若 `files/models` 由 adb shell 预创建会导致 App 列举不到模型；改为先启动 App 创建目录再推送后恢复，已同步写入文档注意事项。
  - 最终 APK 校验：`HyTrans-1.6.4-debug.apk`（SHA-256 `7d0d003a…48c27`）、`VoxTrans-1.0.0-debug.apk`（SHA-256 `0ba28fe9…87c8`），均通过 16 KB 对齐校验并已安装到两台验证机。

## v1.6.3 (versionCode 10)
- **最优模式（自动）**：加速后端新增「最优模式」并设为默认（旧设置自动迁移）——骁龙自动选 Hexagon NPU，天玑/其他自动选 CPU；仍可手动切换 CPU 通用 / Hexagon NPU，失败自动回退 CPU。
- **参数全自动**：移除 CPU 线程、上下文长度、Temperature/Top-p/Top-k/重复惩罚/最大输出 Tokens 的手动输入；由 `EngineCapabilities.tuned` 按 SoC 下发最优值（线程 4 / 上下文 2048 / 生成参数 0.7·0.6·20·1.05·2048），设置页只读展示。`streamChat` 直接使用自动参数。

## v1.6.2 (versionCode 9)
- UI 精简：移除对本翻译工具无意义的说明文字（加速后端实测长文、文档/术语页说明、语音提示与厂商目录说明、引擎/生成参数副标题等）；关于页只保留标题与版本。
- 关于页版本号改为从原生 `versionName` 动态读取，修复长期显示 `v1.0.0` 的不一致问题；版本号统一为 **1.6.2（versionCode 9）**。

## v1.6.1 (versionCode 8)
- **修复天玑 CPU 性能回退**：官方 Snapdragon 包的通用 `libggml-cpu.so` 不含 KleidiAI/armv9.2 优化；用 b13368 源码 + NDK r29 + KleidiAI v1.32.0 编译全套 Android CPU 变体（armv8.0/8.2/8.6/9.0/9.2 共 7 个，去调试段），`libggml.so` 在运行时按 CPU 特性自动打分选择最佳变体，官方 `libggml-cpu.so` 保留兜底。
  - 天玑 9400+（MT6991）：prefill 52 → **97 t/s**，decode 15.3 → **21.9 t/s**（旧 Termux 版 86/23.5）。
  - 骁龙 8 Gen 3（SM8650）：自动选兼容变体，prefill **120 t/s** / decode **28.3 t/s**，无 SIGILL；Hexagon NPU 不受影响。

## v1.6.0 (versionCode 7)
- **骁龙 Hexagon NPU 硬件加速（真机验证）**：
  - 接入 llama.cpp 官方 Snapdragon 原生包（b13368，CPU + Hexagon HTP 后端，`libggml-htp-v73/v75/v79/v81/v85.so` 覆盖骁龙 8 Gen 2 ~ 8 Elite Gen 5）；新增 `HexagonBackend` 与设置页「Hexagon NPU」开关，支持自动回退 CPU；
  - 实测（Lenovo TB710FU / SM8650 / Hy-MT3-1.8B Q4_K_M）：NPU prefill 1083.6 t/s / decode 36.3 t/s（CPU 115.8 / 28.3）；App 内端到端译文正确，0.6s · 37 tok/s；
  - 去除官方库调试段（约 220 MB 调试信息），并去掉未采用的 OpenCL 依赖链接；APK 约 70 MB（较 1.5.0 减少约 22 MB）；
  - Manifest 增加 `libcdsprpc.so`/`libadsprpc.so` 的 `uses-native-library`；Hexagon 模式 `LD_LIBRARY_PATH` 追加 `/vendor/lib64`。
- **移除无效加速方案**：删除 Vulkan GPU 开关与 `libggml-vulkan.so`（天玑实测更慢）、删除旧骁龙 NPU 占位骨架；Adreno OpenCL 因 Q4_K_M 输出乱码且 decode 更慢未采用；天玑保持调优 CPU（无更快且通用的开放 GPU/NPU 后端）。
- 修复 Android 17（天玑）下系统 `liblog.so` 与厂商 `libc++.so` 冲突导致的引擎启动失败。

## v1.5.0 (versionCode 6)
- **加速后端调优（真机实测）**：
  - 修复 CPU 模式仍会被分派到 Vulkan 的问题：CPU 启动参数加 `--device none`（天玑 9400+ 实测 CPU 86–89 prefill / 23–24 decode t/s；骁龙 8 Gen 3 101–162 / 30–31 t/s）；
  - 天玑 Vulkan 模式加 `-ub 64`（Mali prefill 约 2.7 倍）；但 CPU 仍更快，Vulkan 保持实验开关；
  - 骁龙平台停用 Vulkan 开关（当前内置 `libggml-vulkan.so` 在 Adreno 750 驱动上创建计算管线失败）；
  - 骁龙 NPU 仍未集成：GenieX 官方 Android 仅验证 SM8750/SM8850，且需 Q4_0 GGUF / 按芯片编译的 QAIRT 包，本机（SM8650）使用 CPU 通用。
- **界面滚动修复**：
  - 译文/文档/对讲流式输出改为各自容器内部滚动，不再强制滚动整页；用户上滑后暂停自动跟随，回到底部自动恢复；移除 `main` 的全局平滑滚动。

## v1.0.0 (versionCode 1)
- 首个可运行版本：纯原生 Android（Java + WebView 本地页面），无 AndroidX。
- 功能：文本翻译（Hy-MT3-1.8B Q4_K_M GGUF，llama.cpp `llama-server` 本机回环）、流式输出、78 种目标语言、6 种风格、术语表、历史记录、模型导入与管理、推理参数设置。
- 文档翻译：txt / md / docx 提取与分段翻译、进度/停止/复制/导出/分享。
- 系统能力：复制、分享、TTS 朗读、剪贴板、深色模式、分享文本接收（`ACTION_SEND` / `ACTION_PROCESS_TEXT`）。

## v1.1.0 (versionCode 2)
- 新增 **语音输入**：集成 sherpa-onnx 2.0.2 + SenseVoice-Small int8 ONNX（中/英/日/韩/粤，自动语种与标点），录音 60 秒上限；识别完成后填入输入框并按开关自动翻译。
- 设置新增「语音识别模型」：支持在线下载（约 229 MB）与本地多选导入（`model.int8.onnx` + `tokens.txt`）；模型存放于 App 外部私有目录 `files/asr/`。
- 新增「语音输入」浮层面板（麦克风按钮、计时、错误提示）。

## v1.2.0 (versionCode 3)
- **修复朗读不可用**：补齐 `AndroidManifest.xml` 的 `<queries>` TTS_SERVICE 声明（Android 11+ 必需），TTS 初始化成功并记录日志；增加错误提示、长文本分段（按句切块）、语言不支持时回退默认语音并提示、`UtteranceProgressListener` 日志、语音媒体音频属性。
- **修复 Android 16「库未 16 KB 对齐」弹窗**：移除 `libandroid-spawn.so`（`libllama-server-impl.so` 改为依赖 `libc.so`）；`.so` 不压缩打包（`noCompress += ["so"]`）并保留 `extractNativeLibs=true`；构建后执行 `zipalign -P 16` + `apksigner` 重签。APK 约 29 MB → 63 MB。
- 界面：「翻译风格」chips 改为单行横向滚动，避免「自定义」单独换行。
- 实测：TTS `init status=0 ready=true`、`onStart/onDone` 正常；系统对齐弹窗消失；引擎加载、翻译、语音均正常。

## v1.3.0 (versionCode 4)
- 新增 **对讲模式（面对面翻译）**：
  - 底部导航新增「对讲」入口；上下分屏，上半屏旋转 180° 给对方阅读，下半屏自己使用；
  - 双方独立语言下拉（默认：我=简体中文 / 对方=英语），选择相同语言自动交换，「交换语言」按钮，自动保存；
  - 双方各自麦克风按钮：点击开始，原生 VAD 在停顿约 1.1 秒后自动结束（RMS 阈值 450，单句最长 20 秒），也可手动结束/取消；
  - 复用 SenseVoice 识别（自动语种），识别后流式翻译成对方语言：说话人面板显示识别原文 + 小字译文，对方面板大字显示译文 + 小字原文；
  - 自动 TTS 朗读译文（可开关），各面板可重读；每轮记录写入历史并标记「对讲」；清空/切换页面自动中断并复位；处理期间保持屏幕常亮。
- 原生新增 Bridge：`startIntercomInput(side)`、`stopIntercomInput()`、`cancelIntercomInput()`；ASR 事件在 `mode=intercom` 时附带 `side`；普通语音通道保持不变。
- 工程整理：加入 Gradle Wrapper（国内镜像）、`scripts/build-and-sign.{sh,ps1}`、`docs/`、`dist/` 预构建 APK、`keystore/debug.keystore`。

## v1.4.0 (versionCode 5)
- **加速后端开关（设置 → 加速后端）**：
  - 新增 `EngineCapabilities`：检测 SoC 厂商/型号、GPU 家族、Vulkan、骁龙 NPU 能力，并通过 Bridge `getEngineCapabilities()` 上报；
  - 打包 `libggml-vulkan.so`（Termux `llama-cpp-backend-vulkan 1.1.1-4`，26 MB，PT_LOAD `p_align=0x4000`）；`startServer` 支持 `optionsJson={backend}`：`vulkan` 时使用 `-ngl 99 --device Vulkan0`，设置 `GGML_BACKEND_PATH=nativeLibraryDir`，`-ngl 0` 仍为 CPU；
  - 设置页新增「加速后端」卡：CPU 通用 / Vulkan GPU / 骁龙 NPU；不可用项禁用并显示原因；
  - 自动回退：GPU 启动失败、或运行中引擎进程退出时上报 error，前端自动切回 CPU 并重启引擎（toast 提示原因）；运行期原生新增进程退出监控；
  - 默认 `engineBackend="cpu"`（通用回退），用户可手动切换 Vulkan 试验。
- **骁龙 NPU 分支代码骨架**：`SnapdragonNpuEngine`（`isRuntimePackaged/isReady/unavailableReason/start/stop/statusJson`）、`startServer` 的 `qnn` 错误分支、UI 禁用态与自动回退；接入文档 `docs/NPU_QNN.md`。未打包 GenieX/QAIRT 运行时与 NPU 模型，功能尚未可用。
- jniLibs：20 个 `.so`；APK 体积相应增加约 26 MB。
- 文档：新增 `docs/NPU_QNN.md`；README/ARCHITECTURE/NATIVE_LIBS 同步更新。

## 后续计划
- 骁龙 NPU 真机联调（GenieX/QAIRT、Hy-MT3 NPU 模型转换、质量与性能评估）。
- 天玑 Vulkan GPU 性能/稳定性实测与默认策略（CPU 保持回退；必要时增加 `--no-mmap`/KV 量化等参数选项）。
- 天玑 NPU（MediaTek NeuroPilot 白名单）后续评估。
- 对讲增强（按住说话、连续对话）与更多离线 TTS 语种（视需求）。
