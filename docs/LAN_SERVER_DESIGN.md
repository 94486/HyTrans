# 局域网翻译服务（LAN Server）落地设计

> 状态：已实现并真机验证（2026-12-25）
> 适用版本：HyTrans **1.12.9**（versionCode 65） / VoxTrans **1.7.9**（versionCode 55）
> 关联任务：任务 1–6（共享逻辑 → EngineHost → 前台服务 → 网关 → UI/WebUI → 测试发布）
> 落地版本：HyTrans **1.11.0**（versionCode 42） / VoxTrans **1.6.0**（versionCode 32）
>
> **实现状态（2026-12-25）**：核心能力已落地——共享逻辑与单测、`EngineHost`、前台服务、网关（队列/抢占/取消/SSE/限额/chat 透传）、设置页卡片与 WebUI；JVM 单测（双 flavor）、Android 17 真机冒烟（`hymt`/`vox` 各 24/25 项全过，含 HOME 后台访问与息屏 7 秒后访问）、真实局域网（Wi-Fi 与 USB 共享网段）API 访问、同机双开 8080/8081 隔离、免鉴权直连（WebUI 与 API 无需密码/密钥）已真机验证；本机翻译回归冒烟双版本通过。**v1 实现差异：设置页暂未提供离线二维码（保留地址、示例命令的一键复制）；其余按本设计实现。** 版本号已 bump 为 HyTrans 1.10.0 / VoxTrans 1.5.0。

## 0. 一页结论

在 App 内提供一个「局域网翻译服务」开关，打开后在**同一个开关、同一个端口**同时提供：

- **WebUI**：`http://<设备局域网IP>:<端口>/`
- **API**：`http://<设备局域网IP>:<端口>/v1/translate`（`GET /health`、`GET /v1/models`，HyTrans 额外可选 `POST /v1/chat/completions`）

约束与默认值：

| 项目 | 结论 |
|---|---|
| 运行方式 | 前台服务常驻，App 切后台/息屏继续服务；通知栏含「停止服务」 |
| 双 App 关系 | HyTrans、VoxTrans 完全独立：独立 APK/进程/数据/服务/端口；任一设备只装一个即可用，互不依赖 |
| 默认端口 | HyTrans `8080`，VoxTrans `8081`；占用时明确报错并可改端口 |
| 鉴权 | 免鉴权直连：仅在同一 Wi-Fi/热点局域网内可用，依赖服务开关（默认关闭）与首次开启风险确认；不设密码/Token/配对码，便于 WebUI 与 API 直接访问 |
| 引擎 | HyTrans：本机 `llama-server`（loopback 动态端口，保持现状）；VoxTrans：`libvoxnexus_cli.so` worker 池，经 `EngineHost` 调用 |
| 并发策略 | 局域网请求单队列、串行执行；本机翻译优先；有界队列 + 超时 + 断连取消；不启用 llama-server 多 slot |
| 冷启动 | App 冷启动后服务默认不自动恢复，必须用户再次手动开启 |
| 默认空闲停止 | 空闲 30 分钟自动停（可关） |
| 无新增原生库/Java 三方依赖 | 网关为纯 Java 自研最小 HTTP 子集；二维码库如引入需登记许可证 |

---

## 1. 目标、非目标

### 1.1 目标

1. 同一局域网或本机热点的其他设备（电脑/手机/平板）可以用浏览器打开 WebUI 翻译，或用 API 调用。
2. 双版本统一体验与 API 形状；按版本能力差异在接口和界面中如实体现。
3. App 息屏/切后台后仍可服务，且本机 App 的翻译体验不被局域网请求明显阻塞。
4. 安全默认关闭、开启前风险确认、有限流与超时，不暴露到公网。

### 1.2 非目标（v1）

- 远程文档/OCR/语音接口（Phase 2，接口先预留能力声明）。
- HTTPS/TLS、账号体系、多用户配额。
- 公网穿透、DDNS、mDNS/NSD 自动发现（可后续加）。
- 跨设备共享模型或跨 App 协作：**两个 App 不互相发现、不共享配置/端口/数据**。
- mDNS 等零配置发现不在 v1。

---

## 2. 总体架构

```
┌──────────────────────────── App 进程（每个 flavor 独立）────────────────────────────┐
│                                                                                    │
│  MainActivity / WebView（设置页地址卡）                                             │
│      │  Bridge: getLanServerStatus / setLanServerEnabled ...  │
│      │  event: lanServerStatus（后台线程 post 到主线程，不阻塞）                    │
│      ▼                                                                             │
│  LanServerService（ForegroundService, specialUse）                                 │
│    ├─ LanConfig（SharedPreferences: port / idleStopMin）                  │
│    ├─ NetworkMonitor（NetworkInterface 枚举 + ConnectivityManager 回调）            │
│    ├─ 通知（状态、停止动作）、PARTIAL_WAKE_LOCK、WifiLock                            │
│    ├─ EngineHost（App 内单实例，Activity 与 Service 共用）                          │
│    │    ├─ [hymt] llama-server 进程管理（127.0.0.1:动态端口，保持现有参数）          │
│    │    └─ [voxnexus] vox worker 池（每 src->tgt 一个进程，串行，带读超时）          │
│    └─ LanGateway（0.0.0.0:port）                                                    │
│         ├─ MiniHttpServer：accept 循环 + 有界连接线程池 + HTTP/1.1 子集解析        │
│         ├─ Auth / 路由 / 限额 / 静态 WebUI 资源                                     │
│         ├─ JobQueue：有界 FIFO + 本机忙碌门控                                       │
│         ├─ Dispatcher：唯一执行线程；超时/取消/本机抢占                             │
│         └─ Upstream 适配：HyTransBackend（HTTP→llama-server）/ VoxBackend（EngineHost）│
│                                                                                    │
│  assets/serverweb/  → 由 LanGateway 从 APK 资源读取并返回（不依赖 window.Android）   │
└────────────────────────────────────────────────────────────────────────────────────┘
```

关键设计原则：

1. **引擎所有权从 Activity 迁出**：`EngineHost` 成为进程内唯一引擎管理者；Activity 已销毁时前台服务仍持有引擎。
2. **模型执行与网络 I/O 解耦**：HTTP 连接线程只负责读写 socket，生成任务在 Dispatcher 上跑；慢客户端不会占住模型槽位。
3. **纯 Java 核心可测**：HTTP 解析、队列/抢占、限额、Prompt/分片逻辑均不依赖 Android API，可在 JVM 单测中验证。
4. **每 App 独立**：所有类、资源、配置按当前 flavor 单独打包运行；不读取、不查询、不依赖另一个 App。

---

## 3. 文件改动清单

### 3.1 新增（主源码，双 flavor 共用代码、各自运行）

| 文件 | 职责 |
|---|---|
| `.../ServerLanguages.java` | 语言表（HyTrans 78 / Vox 33，按常量/变体判定）、代码校验、显示名、Vox 代码映射（`zh-CN→zh-Hans` 等）；JVM 单测校验与 `app.js` 一致 |
| `.../ServerPrompt.java` | 服务端 Prompt 构建，语义对齐 `app.js buildPrompt`（目标语言显示名、术语表 ≤40 条、风格 general/legal/business/casual/academic/自定义） |
| `.../VoxTextChunker.java` | 移植 `splitVoxLine`（120 字切分、标点回退、二分重试策略）与拼接/空格规则（CJK/韩/日不加空格） |
| `.../EngineHost.java` | 引擎生命周期与 Vox worker 池（从 MainActivity 迁出）；状态机、事件监听、翻译忙碌来源合并（local/lan）；Vox 读超时与卡死重建 |
| `.../LanConfig.java` | 读写 `SharedPreferences("lan_server")`；变体默认端口、端口/空闲停止设置校验 |
| `.../NetworkAddresses.java` | 枚举非回环 IPv4 私网地址、接口类型标签（Wi‑Fi/热点/USB/其他）、排序；无地址判断 |
| `.../MiniHttpServer.java` | 纯 Java HTTP/1.1 最小子集：解析请求行/头/Content-Length body、写响应、SSE 流式、连接线程池、超时、慢客户端看门狗 |
| `.../LanGateway.java` | 组装路由、静态资源、Glue：调用 `EngineHost`/llama-server，处理取消与状态 |
| `.../GatewayCore.java`（或并入 LanGateway 的纯 Java 部分） | 纯逻辑：JobQueue、Dispatcher、优先级门控、抢占、限额、SSE 事件分发；依赖 `TranslationBackend` 接口，便于 JVM 单测 |
| `.../TranslationBackend.java` | 上游抽象：`start(job, sink)`, `cancel(job)`；实现 `HyTransBackend`（loopback HTTP + SSE 解析）、`VoxBackend`（EngineHost + VoxTextChunker） |
| `.../LanServerService.java` | 前台服务：通知、WakeLock/WifiLock、网络监听、空闲计时、启停流程、状态广播/回调 |
| `app/src/main/assets/serverweb/index.html` `app.js` `style.css` | 独立 WebUI（无 `window.Android` 依赖、无 CDN）；语言列表与能力从 `/v1/models` 获取 |
| `app/src/main/assets/www/vendor/qrcode.min.js`（可选） | 设置页二维码（离线）；MIT 许可，需登记 `THIRD_PARTY_NOTICES.md` |
| `app/src/test/java/com/hytrans/app/ServerPromptTest.java` `ServerLanguagesTest.java` `VoxTextChunkerTest.java` `GatewayCoreTest.java` `MiniHttpServerTest.java` `LanConfigTest.java` | JVM 单测（核心路径 + 故障/阻塞场景） |
| `scripts/smoke/check_server.js` | 真机服务冒烟（经 `adb forward` 访问 API、WebUI、流式、取消、后台保持） |
| `docs/LAN_SERVER_API.md` | 对外 API 文档（含 curl 示例、错误码、限制、版本能力差异） |

### 3.2 修改

| 文件 | 改动 |
|---|---|
| `AndroidManifest.xml` | 增加 `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS`、`ACCESS_NETWORK_STATE`、`ACCESS_WIFI_STATE`；声明 `LanServerService`（`exported=false`，`foregroundServiceType="specialUse"` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`）；保留 `INTERNET` / `WAKE_LOCK` / `RECORD_AUDIO` |
| `MainActivity.java` | 引擎管理改为委托 `EngineHost`；Bridge 新增 4 个 LAN 方法；`onDestroy` 在服务运行时不停止引擎；`setTranslationBusy` 转发到 `EngineHost` 的 local 忙标记；通知权限请求回调；现有 HTP 广播行为保留并补充对 LAN 服务的影响 |
| `assets/www/index.html` / `app.css` / `app.js` | 设置页新增「局域网翻译服务」卡片、地址行、复制/示例/状态渲染、`lanServerStatus` 事件处理、权限请求与首次风险确认 |
| `README.md` / `docs/ARCHITECTURE.md` / `docs/TEST_PLAN.md` / `docs/CHANGELOG.md` / `docs/FINAL_REPORT.md`（如需要） | 能力说明、权限清单、接口章节、测试矩阵、变更记录 |
| `scripts/verify-release.sh` / `scripts/ci.sh` | 视需要加入 `check_server.js` 说明或文档/权限校验；至少保证新文档不破坏 version 头校验 |
| `version.properties` | 建议 `HyTrans 1.10.0 / 41`、`VoxTrans 1.5.0 / 31` |

> `res/xml/network_security_config.xml` **无需修改**：其只限制 App 出站明文；外部设备入站访问不受其约束，App 内 WebView 访问网关时用 `http://127.0.0.1:<port>` 即可（当前已允许）。设置页地址仅展示与复制，不要求 WebView 直接请求局域网 IP。

---

## 4. EngineHost 与生命周期

### 4.1 EngineHost 状态机

```
STOPPED ──start()──▶ LOADING ──健康检查通过──▶ READY
   ▲                    │                       │
   │                    ├─进程退出/超时/错误──▶ ERROR
   └────stop()──────────┴───────────────────────┘
```

- 状态字段沿用现有 `serverStatus`：`status, port, threads, ctx, model, error, alive, backend`。
- 所有启动/停止/等待必须在 `engine-executor` 线程执行；主线程与 Bridge 只读快照。
- `serverGen` 代次逻辑保留，防止旧启动线程污染新状态。
- `EngineHost` 方法：`startServer(...)`（异步）、`stop(reason)`（异步，绝不阻塞调用方）、`statusSnapshot()`、`getPort()`、`addListener/removeListener`（事件回调需线程安全，WebView emit 由 Activity 自行 post 到主线程）。
- 忙碌来源合并：`markBusy(source, boolean)`，`source ∈ {local, lan}`；`isLocalBusy()` 供网关门控；`isAnyBusy()` 供 ASR 线程预算。Activity 的 `Android.setTranslationBusy` → `EngineHost.markBusy("local", ...)` 并触发既有 `AsrController` 预算更新；LAN 任务执行期间 `markBusy("lan", true/false)`。

### 4.2 前台服务流程

**开启（用户在设置页打开开关）**：

1. JS 先 `await ensureEngineReady()`（确保当前模型已加载；未导入模型/启动失败则服务不开启并提示）。
2. Android 13+ 如未授予通知权限，先请求 `POST_NOTIFICATIONS`；无论授权与否都继续（未授权时通知不在抽屉显示，但前台服务仍运行）。
3. `Bridge.setLanServerEnabled(true)` → 启动 `LanServerService`（`startForegroundService`）。Service 在 `onStartCommand` 内**同步** `startForeground(NOTIF_ID, notification)`（满足 5 秒限制），其余工作丢到服务 executor。
4. 绑定端口（`ServerSocket` 0.0.0.0:port，`reuseAddress`，`SO_REUSEADDR` 仅方便重启，不允许多进程共享端口）→ 失败返回 `port_in_use`（设置状态，停止服务，UI 提示改端口）。
5. 获取 `PARTIAL_WAKE_LOCK`（tag `HyTrans:lan`）+ `WifiLock`（`WIFI_MODE_FULL_HIGH_PERF`，持有失败忽略）。
6. 启动网关、注册网络回调、启动空闲计时；发 `lanServerStatus`。

**停止**：

1. 用户点卡片开关或通知「停止服务」→ `stopService` / `ACTION_STOP`。
2. 停止受理新请求（立即返回 503）→ 清空队列 → 取消在途任务（关闭上游连接/标记取消）→ 关闭 ServerSocket 与全部客户端连接 → 释放定时器/网络回调/WakeLock/WifiLock → `stopForeground` → `stopSelf`。
3. **不阻塞主线程**：所有关闭动作在服务 executor 执行；最多等待有界时间，不能等待模型生成完成。

**后台/息屏/划掉界面**：

- `MainActivity.onDestroy`：若服务运行中仅解绑监听、销毁 WebView，**不调用** `EngineHost.stop`；若服务未运行维持现有停止行为。
- 服务 `onTaskRemoved` 不停止（`START_NOT_STICKY`，被系统杀死后不自动重启）。
- 空闲自动停止：默认 30 分钟无 `/v1/*` 认证请求（`/health` 也刷新计时可选，按 `/v1/*` 计）；开关开启时刷新；通知与卡片显示剩余时间（可选），自动停止时发 `lanServerStatus`；设为 0 表示不限。

**异常与互斥**：

- 引擎崩溃/被停止：网关立即对新请求返回 503 `engine_not_ready`，在途任务失败；通知更新为「服务运行中 · 引擎异常」；不自动重启循环；重新打开 App 或重开开关恢复。
- 模型包导入/切换模型：`MainActivity` 走既有流程停止并重启引擎；期间 LAN 请求 503，服务保持开启；重启 READY 后自动恢复。
- 跨 App HTP 互斥（仅同机两 App 同时安装时发生）：HyTrans 收到 `STOP_ENGINE` 停止 Hexagon 或 Vox QNN 抢占时，若 LAN 服务运行则按上述引擎停止处理；**不向对端发起任何 LAN 相关请求，也不要求对端存在**。
- 应用退到后台时 Activity 可能被回收；`Bridge.getLanServerStatus()` 每次从 Service/静态实现读取真实状态，不依赖 JS 缓存。

### 4.3 Vox worker 阻塞修复

现状问题：`vxLock` 包住写 stdin 与 `stdout.readLine()`（无超时），一个卡死 worker 阻塞所有请求；`acquireVoxWorker` 在锁内启动进程。

改造：

- `VxWorker` 增加后台 reader 线程，将 stdout 每行放入 `ArrayBlockingQueue(4)`；调用方在 `vxLock` 内写入请求行后 `poll(pieceTimeoutMs)` 等结果，**超时即抛 `VoxTimeoutException`**。
- 超时/进程退出/空输出：移出 worker 映射并在锁外销毁进程；后续请求可重建。
- 进程启动移出全局调用锁：用 `ConcurrentHashMap<String, Object> createLocks` 按 `src->tgt` 串行创建，避免重复启动；worker 映射/淘汰用短锁。
- 单次分片调用超时默认 20 秒，整体请求由网关总超时（120 秒）控制；本机 `Android.voxTranslate` 也获得同样的有界超时（避免 JS 永久等待）。
- 单 worker 同一时间一个在途调用；保留现有 LRU ≤4 workers 逻辑。
- 本机与 LAN 公平性：网关在每片开始前检查 `isLocalBusy()`，本机忙则等待（带总 deadline）；单片执行很短（≤120 字符），不抢占在途片。

---

## 5. 阻塞与并发设计（核心约束）

### 5.1 线程模型

| 线程/池 | 数量 | 职责与约束 |
|---|---|---|
| 服务主线程 | 1 | 只做 `startForeground`、注册/注销、轻量状态切换；不解析 HTTP、不碰模型 |
| `service-executor` | 1 | 服务启停、端口绑定、通知更新、网络刷新、空闲计时 |
| `accept` 线程 | 1 | `ServerSocket.accept()`；通过信号量/线程池拒绝过载连接（快速关闭或尽量 503） |
| HTTP 连接线程池 | ≤16 | 解析请求、入队、等待结果、写响应；`Connection: close` 不启用 keep-alive |
| Dispatcher（模型执行） | 1 | 唯一执行局域网任务；读取上游流 → 事件队列；本机忙碌时等待条件变量 |
| SSE 每订阅者写线程 | 每连接 1（复用连接线程） | 从有界事件队列（128）取事件写入 socket；不直接调用引擎 |
| 上游读取（HyTrans） | 复用 Dispatcher 或单独 1 线程 | 解析 llama-server SSE；取消时由另一线程关闭连接触发中断 |
| 看门狗线程 | 1 | 每 1 秒检查写停滞（>15s）与空闲自动停止；关闭卡死连接 |

### 5.2 请求处理链路

```
accept → conn thread: 解析(限长/超时) → 校验参数 → 构造 Job → 入队(有界8)
   ├─ 队列满 → 429 busy
   └─ 成功 → 等待结果（条件变量/未来，受请求总超时约束）
Dispatcher: 出队条件 = 服务运行 && 引擎 READY && !localBusy && 未超时
   → 执行（HyTrans 流式 HTTP 上游 / Vox 分片调用）
   → 事件投递到该请求的订阅队列（有界）→ conn thread 写 SSE/聚合响应
   → 客户端断开/超时/本机抢占/服务停止 → cancel → 关闭上游连接/标记取消
```

### 5.3 本机优先与抢占规则

1. `translationBusy(local)=true` 时 Dispatcher **不出队**新任务；等待在队列中的任务受各自等待截止时间约束（入队最长等 15 秒，超时 429 `busy`，带 `Retry-After: 1`）。
2. 局域网任务正在执行且**尚未向前端输出任何内容**（prefill 阶段）时，如本机翻译开始：立即取消该任务（关闭上游连接）并返回 503 `preempted_by_local`，让模型尽快服务本机。
3. 局域网任务**已输出 delta** 后本机翻译开始：
   - 不中断正在输出的内容（避免半截译文/重复）；本机请求最多等待该任务结束，但受该任务 `max_tokens`（≤2048）与生成超时（HyTrans 60s）约束。
   - 超过本机等待阈值（默认 **5 秒**）时，仍可强制取消 LAN 任务并给该 SSE 连接发送 `event: error`（`preempted_by_local`）后关闭；`done` 不发送。
4. 并发只有 1 个局域网任务；不接受多客户端并行生成（`-np` 不启用，避免切分上下文与 NPU 并发不确定）。
5. Vox：分片粒度检查本机忙；在途单片≤20 秒超时、典型 <1 秒；本机等待最坏一片。

### 5.4 超时与限额（默认值）

| 项目 | 默认 | 行为 |
|---|---|---|
| 请求头总大小 / 头读取超时 | 16 KB / 10 s | 超限 431/400 或 408，关闭连接 |
| 请求体大小 / 体读取超时 | 256 KB / 15 s | 413 / 408 |
| 单请求总墙钟 | HyTrans 60 s，Vox 120 s | 504 `timeout`，取消上游 |
| 生成等待进入队列 | 15 s | 429 `busy` |
| 队列长度 | 8 等待 | 满则 429 |
| 连接线程 | 16 | 过载快速关闭/503 |
| SSE 订阅事件队列 | 128 条 | 溢出则断开该客户端并取消任务（如无其他订阅者） |
| 慢客户端写停滞 | 15 s | 看门狗关闭 socket，取消任务 |
| 文本长度 | HyTrans 单条 4000 字符，批量 ≤8 条/合计 8000；Vox 单条 2000，批量 ≤8/合计 4000 | 413 `text_too_long` / `batch_too_large` |
| `max_tokens` | ≤2048（HyTrans） | 超限夹取/400 |
| 术语表 | ≤40 对，每项 src/dst ≤64 字符 | 400 |
| 鉴权 | 无密码 / Token / 配对码（免鉴权直连，仅限可信局域网） | — |
| HTTP 连接 | `Connection: close`；不支持请求 `Transfer-Encoding: chunked`（411）与 keep-alive | 简化实现，降低慢速连接攻击面 |
| 访问日志 | 仅时间/方法/路径/状态码/耗时/字节数/客户端 IP；**不记录正文** | — |

### 5.5 锁顺序与死锁规避

固定顺序：`Service-lifecycle lock` → `Gateway queue lock` → `EngineHost lock`；**持有 queue lock 时不得调用引擎/IO**；引擎回调不反向调用网关；事件推送只做非阻塞入队；JS 事件一律 post 到主线程。

### 5.6 慢客户端与断连取消

- 写 socket 由连接线程执行；看门狗记录每连接 `lastWriteProgressAt`，写阻塞超过 15 秒由看门狗关闭该 socket，解除阻塞。
- 读侧在请求体读取完成后不再读（`Connection: close`），通过写失败/连接重置判断客户端断开；对 SSE，写失败即取消任务。
- 可选：每 15 秒 SSE 注释心跳 `: ping\n\n` 便于及时检测断连（不产生翻译内容）。
- 取消 HyTrans：关闭到 `127.0.0.1:<port>` 的 HTTP 连接并 `disconnect()`；**实现时先真机验证** llama-server 在客户端断开后是否停止生成（记录日志/CPU 占用/耗时）；若上游不停止，则依赖 `max_tokens` 上限 + 60 秒超时 + Dispatcher 不提前出队（队列门控仍生效，最坏等当前生成结束，但不会无限阻塞）。
- 取消 Vox：片间检查取消标记；在途片无法中断，超时/返回后丢弃结果。

---

## 6. HTTP API 规格

### 6.1 通用

- Base URL：`http://<ip>:<port>`；API 基地址展示为 `http://<ip>:<port>/v1`（供用户复制）。
- 请求/响应均 UTF-8 JSON；`Content-Type: application/json`。
- 鉴权：无（免鉴权直连）。为兼容 OpenAI SDK 等会携带占位密钥的客户端，请求中的 `Authorization` / `X-API-Key` 头直接被忽略。
- 错误格式统一：
  ```json
  {"error":{"code":"invalid_request","message":"...","index":0}}
  ```
  `index` 仅批量时可选。
- 建议支持 CORS 预检（`OPTIONS` 返回 204 + 允许头），便于浏览器扩展等客户端；`Access-Control-Allow-Origin` 默认允许 `*`，并允许 `Authorization, Content-Type, X-API-Key` 请求头，便于携带占位密钥的客户端。

### 6.2 接口列表

| 方法 | 路径 | 需鉴权 | 版本 | 说明 |
|---|---|---|---|---|
| GET | `/health` | 否 | 全部 | 返回最小状态：`{"ok":true,"variant":"hymt","version":"1.10.0","ready":true,"localBusy":false,"queue":0}`；服务未运行时连接失败 |
| GET | `/v1/models` | 否 | 全部 | 模型、能力、语言表（WebUI 也用它） |
| POST | `/v1/translate` | 否 | 全部 | 核心翻译接口：文本/数组、流式/非流式 |
| POST | `/v1/chat/completions` | 否 | 仅 HyTrans | OpenAI 兼容透传（可选能力，Vox 返回 501） |
| GET | `/`、`/app.js`、`/style.css` | 否 | 全部 | WebUI 静态资源（白名单路径，禁目录穿越） |

### 6.3 `GET /v1/models`

```json
{
  "object": "list",
  "data": [{"id": "hy-mt3", "object": "model", "owned_by": "hytrans"}],
  "variant": "hymt",
  "capabilities": {
    "sourceAuto": true,
    "style": true,
    "glossary": true,
    "stream": true,
    "batch": true,
    "chatCompletions": true,
    "maxTextChars": 4000,
    "maxBatch": 8,
    "maxTotalChars": 8000
  },
  "languages": [{"code": "zh-CN", "name": "简体中文"}, {"code": "en", "name": "英语"}]
}
```

- VoxTrans：`data[0].id = "voxnexus-mt"`、`owned_by = "voxnexus"`、`variant = "voxnexus"`；`sourceAuto=false`、`style=false`、`glossary=false`、`chatCompletions=false`、`maxTextChars=2000`、`maxTotalChars=4000`；`languages` 仅 33 项。
- 语言 `code` 使用 App 内语言代码（与 `app.js LANGUAGES` 一致），Vox 请求时内部映射 `zh-CN→zh-Hans`、`zh-TW→zh-Hant`、`tl→fil`。

### 6.4 `POST /v1/translate`

请求：

```json
{
  "text": "你好，世界" ,
  "source": "auto",
  "target": "en",
  "style": "general",
  "glossary": [{"src":"术语源","dst":"Term target"}],
  "stream": false
}
```

字段规则：

- `text`：必填。字符串，或字符串数组（批量，按顺序串行执行，失败即中止整批并返回错误含 `index`）。
- `target`：必填，必须属于当前版本语言表（否则 400 `unsupported_language`）。
- `source`：可选，默认 `"auto"`。HyTrans 仅作校验/回显（提示词不依赖源语言，与 App 一致）；Vox 必填且不能为 `"auto"`，必须为 33 语言之一且与 target 不同，否则 400 `unsupported_source`。
- `style`：Vox 不支持，非 `"general"`/缺省时返回 400 `unsupported_parameter`；HyTrans 取 `general`（默认）、`legal`、`business`、`casual`、`academic` 或任意 ≤32 字符自定义风格名（等价 App 的自定义风格文本）。
- `glossary`：Vox 不支持，非空返回 400 `unsupported_parameter`；HyTrans 最多 40 项，每项 `src/dst` 非空、≤64 字符。语义与 App 一致：`src 翻译成 dst` 逐行附在提示词前。
- `stream`：仅允许单字符串（数组 + `stream:true` → 400 `stream_batch_unsupported`）。

非流式响应（200）：

```json
{
  "object": "translation",
  "translation": "Hello, world",
  "model": "hy-mt3",
  "source": "auto",
  "target": "en",
  "elapsedMs": 812,
  "usage": {"promptChars": 5, "outputChars": 12, "promptTokens": 0, "completionTokens": 0}
}
```

- 数组输入：`{"object":"translation.list","translations":["...","..."], "model":..., "elapsedMs": 总计, "items":[{"index":0,"elapsedMs":...},...]}`；`usage` 可选聚合或省略。
- `usage` 中 token 字段若上游返回则填充，Vox 无 token 统计时省略或为 0；`elapsedMs` 毫秒。

流式响应（`stream:true`，200）：

- 响应头：`Content-Type: text/event-stream; charset=utf-8`、`Cache-Control: no-cache`、`Connection: close`、`X-Accel-Buffering: no`。
- 事件（`event:` + `data:` 单行 JSON，`\n\n` 分隔）：
  ```
  event: start
  data: {"model":"hy-mt3","source":"auto","target":"en"}

  event: delta
  data: {"text":"Hello"}

  event: done
  data: {"translation":"Hello, world","elapsedMs":912,"usage":{"promptChars":5,"outputChars":12}}
  ```
- 出错时（若已开始流）：`event: error` + `data: {"error":{"code":"timeout","message":"..."}}`，随后关闭连接；未开始流则返回对应 HTTP 状态码 JSON。

批量与流式顺序：Dispatcher 串行执行；非流式请求等全部完成再返回；每个请求占用一个队列位。

### 6.5 `POST /v1/chat/completions`（仅 HyTrans，可选透传）

- 面向 OpenAI 兼容客户端：校验 `model` 必须为 `hy-mt3`（或省略），转发到本机 `llama-server /v1/chat/completions`。
- 限制：`max_tokens` 夹取 ≤2048；拒绝 `tools/functions/n>1`；`stream` 透传 SSE；请求体 ≤256KB；总超时 60s；不缓存、不记录正文。
- 响应/流式格式与 llama-server 保持一致（`model` 回写 `hy-mt3`）；错误统一走本网关错误格式（或透传上游 JSON，实现时统一为网关格式）。
- VoxTrans 请求该路径返回 501 `unsupported_endpoint`（消息说明 Vox 仅支持 `/v1/translate`）。
- 此接口直接暴露原始对话能力，翻译质量依赖客户端自带提示词；推荐翻译场景使用 `/v1/translate`。

### 6.6 状态码汇总

| HTTP | code | 场景 |
|---|---|---|
| 400 | `invalid_request` / `invalid_json` / `unsupported_language` / `unsupported_source` / `unsupported_parameter` / `stream_batch_unsupported` | 参数与校验错误 |
| 404 | `not_found` | 未知路径 |
| 405 | `method_not_allowed` | 方法不对 |
| 411 | `length_required` | 请求体无 Content-Length 或使用 chunked |
| 413 | `payload_too_large` / `text_too_long` / `batch_too_large` | 大小/长度超限 |
| 429 | `busy` | 队列满 / 排队超时 |
| 501 | `unsupported_endpoint` | Vox 调 chat/completions |
| 502 | `upstream_error` | llama-server/Vox 异常 |
| 503 | `service_unavailable` / `engine_not_ready` / `preempted_by_local` | 服务停止中、引擎未就绪、被本机抢占（可重试） |
| 504 | `timeout` | 生成/上游超时 |

### 6.7 调用示例

```bash
# 非流式
curl -s http://192.168.1.23:8080/v1/translate \
  -H "Content-Type: application/json" \
  -d '{"text":"今天天气很好","target":"en"}'

# 流式
curl -N http://192.168.1.23:8080/v1/translate \
  -H "Content-Type: application/json" \
  -d '{"text":"今天天气很好","target":"en","stream":true}'

# 健康检查
curl -s http://192.168.1.23:8080/health
```

---

## 7. WebUI 与设置页

### 7.1 设置页「局域网翻译服务」卡片（两个版本都显示，位于设置页最上方）

> 设置页顺序：局域网翻译服务 → 外观 → 离线模型包 → 模型 → 语音识别 → OCR 模型 → 推理引擎 → 关于。

```
┌──────────────────────────────────────────────┐
│ 局域网翻译服务                          [ 开 ] │
│ 状态：运行中 · 端口 8080 · 队列 0 · 请求 12     │
│                                              │
│ WebUI  http://192.168.1.23:8080/      [复制]  │
│ API    http://192.168.1.23:8080/v1    [复制]  │
│ 示例   curl ...（可复制）               [复制] │
│ ☑ 空闲 30 分钟自动停止    端口 [8080]          │
│ 提示：仅同一 Wi-Fi/热点的设备可访问；公共网络勿开启 │
└──────────────────────────────────────────────┘
```

- 开关关闭时：仍展示端口输入、空闲自动停选项与说明；地址行隐藏或置灰显示「开启后显示地址」。
- 地址生成（原生 `NetworkAddresses`）：
  - 枚举 `NetworkInterface` 中 `isUp && !isLoopback && !isVirtual` 的 IPv4 私网地址（`192.168/10/172.16–31`）；排除非私网；接口标签：`wlan*`→Wi‑Fi，`ap*`/`swlan*`/`softap*`→热点，`rndis*`/`usb*`→USB 网络共享，其他→接口名。
  - 顺序：Wi‑Fi → 热点 → USB → 其他；多地址全部展示，每条各自带 WebUI/API 地址与复制按钮。
  - 无地址时：开关禁用并提示「请先连接 Wi-Fi 或开启热点」；运行中网络断开：状态改为「等待网络恢复」，保留服务，网络恢复后自动刷新地址。
  - 监听 `ConnectivityManager.NetworkCallback`（`onAvailable/onLost/onCapabilitiesChanged`）+ 定时兜底刷新（可选）；刷新只重算地址，不重启服务（绑定 0.0.0.0）。
- 复制：所有复制按钮调用现有 `Android.copyText` 或 `navigator.clipboard`（WebView 内用 Bridge），复制成功 toast/按钮变为「已复制」。
- 免鉴权：WebUI 直接打开地址即可使用（无需输入密码/配对码），API 直接调用；界面注明「仅同一 Wi-Fi/热点下的设备可访问」与明文传输提示。
- 端口：1024–65535，默认按 flavor（hymt 8080 / voxnexus 8081）；仅服务停止时可改，保存即持久化；开启时占用错误 `port_in_use` 明确提示修改。
- 首次开启确认弹窗：「同一局域网/热点内的设备可访问本机翻译服务；当前为 HTTP 明文传输，请仅在可信网络使用；请勿在公共 Wi-Fi 开启。」确认后开启。
- 权限：开启时若无通知权限，先请求；被拒绝也允许运行并提示「通知权限未开启，请在系统设置中开启以常驻显示」。
- 首次开启前由 JS 调用 `ensureEngineReady()`；失败则提示先加载模型（模型包未导入时引导到顶部导入卡）。
- 回退处理：服务状态通过 `lanServerStatus` 事件实时更新；页面重新进入/恢复时调用 `getLanServerStatus()` 刷新。

### 7.2 Bridge 新增

| 方法 | 说明 |
|---|---|
| `getLanServerStatus()` | 同步返回当前快照 JSON（不阻塞）：`{enabled, running, starting, port, webui, apiBase, addresses:[{iface,label,ip,webui,apiBase}], engineReady, error, stats:{requests,active,queued,clients}, idleStopAt}` |
| `setLanServerEnabled(bool)` | 请求开启/关闭（异步，结果通过 `lanServerStatus` 事件返回；开启前由 JS 保证引擎就绪；内部处理权限/服务启动） |
| `setLanServerPort(int)` | 服务停止时设置端口（校验范围），返回 `{ok,error}` |

事件：`lanServerStatus`（`data` 同 `getLanServerStatus()` 结构），在服务状态、地址、统计（节流：最多 1 次/秒或状态变化时）更新时发出；JS 侧更新卡片。

### 7.3 WebUI（`assets/serverweb/`）

- 纯静态单页，不依赖 `window.Android`、无外部资源；移动端优先、桌面可用。
- 首次打开：直接调用 `/v1/models` 初始化界面，无需登录；失败时提示确认 App 已开启服务且在同一 Wi-Fi/热点。
- 功能：源语言（若 `capabilities.sourceAuto` 有「自动识别」）、目标语言、交换按钮、输入框（显示字符计数与上限）、翻译按钮/Ctrl+Enter、流式输出、停止按钮（AbortController）、复制译文（`navigator.clipboard` 不可用时回退 `execCommand('copy')`，因局域网 HTTP 通常不是 secure context）、清空。
- 版本差异：语言列表与能力完全来自 `/v1/models`，不硬编码两套表；Vox 无风格/术语控件；HyTrans 可展示风格下拉（可选 v1 简化：先不做风格/术语 UI，仅 API 支持，WebUI v1 只做文本翻译）。
- 错误展示：连接失败（未开启服务/不同网络）给明确提示；429/503 显示可重试提示；超时提示。
- 头部展示品牌与模型（来自 `/v1/models`：HyTrans / VoxTrans、模型名、语言数）；不出现另一个 App 的名称。

---

## 8. 持久化与共享数据

### 8.1 `SharedPreferences("lan_server")`（每 App 沙箱独立）

| key | 内容 |
|---|---|
| `port` | int，默认 `hymt=8080` / `voxnexus=8081` |
| `idleStopMin` | int，默认 30；0 表示不自动停 |

- 不保存「自动启动」意图：进程被杀/冷启动后服务不自动开启。
- 不保存任何访问凭据；旧版遗留的 `token` / `pairCode` 键在读取配置时自动清理。

### 8.2 共享逻辑一致性

- `ServerLanguages` 与 `app.js LANGUAGES` / `VOX_SUPPORTED` / `VOX_CODE_MAP`：新增单测/校验脚本（可读取 `app.js` 纯文本或维护镜像测试用例），CI 中校验数量（78/33）与关键映射。
- `ServerPrompt` 对齐 `buildPrompt`：单测覆盖 general / 各内置风格 / 自定义风格 / 术语表（截断 40 条、行格式）/ 目标语言显示名。
- `VoxTextChunker` 对齐 `splitVoxLine` 与拼接规则：单测覆盖 120 字切分、标点回退、无标点硬切、CJK 无空格、拉丁加空格、多行保留换行。
- 后续如需彻底消除双份逻辑，可再把本地路径改为走共享 Java 实现；v1 先保证行为一致并有测试锁定。

---

## 9. 安全设计

- 默认关闭；每次冷启动不自动恢复；首次开启风险确认。
- 仅监听 `0.0.0.0` 且免鉴权：同一局域网内任何能访问本机 IP 的设备都可直接调用服务。因此默认关闭、每次冷启动不自动恢复、首次开启必须风险确认，界面注明仅可信局域网使用、公共 Wi-Fi 勿开启；不提供公网入口。
- 请求体/头/文本/批量/术语表限额；连接池与队列有界；读/写/总超时；慢客户端断连。
- 日志仅元数据；崩溃日志不包含请求正文。
- 明文 HTTP 风险在 UI/文档明示；不提供公网入口；不引导用户配置端口映射/UPnP。
- 不在通知中展示译文；服务关闭后立即释放端口与唤醒锁。
- 静态资源仅允许白名单路径（`/`、`/app.js`、`/style.css`），拒绝 `..`、编码穿越、非 GET/HEAD；响应加 `X-Content-Type-Options: nosniff`、`Content-Security-Policy: default-src 'self'`（按静态页内联样式情况调整，尽量外链文件）。
- 配置只持久化端口与空闲停止时间；WebUI 不保存任何访问凭据。

---

## 10. 测试与验收

### 10.1 JVM 单测（不依赖真机/Android）

- `ServerPromptTest`：与前端 `buildPrompt` 行为逐项对照（含术语、风格、自定义、特殊字符）。
- `ServerLanguagesTest`：数量、代码集合、Vox 映射、显示名、非法语言拒绝。
- `VoxTextChunkerTest`：切分、拼接、超长二分、CJK 空格规则。
- `GatewayCoreTest`（Fake Backend 模拟延迟/流式/取消）：
  - 免鉴权请求成功；错误参数格式；CORS 预检。
  - 队列满 429；排队超时；单并发执行顺序。
  - 本机忙时不出队；执行中本机忙且未输出→抢占 503；已输出→继续/5 秒兜底取消。
  - 客户端断开→取消上游被调用；超时→504；服务停止→503 且无死锁。
  - SSE 事件序列 `start/delta/done`、错误事件、慢客户端队列溢出断开。
  - 限额：body 超限 413、chunked 411、文本/批量/术语表超限。
- `MiniHttpServerTest`（本机 socket）：HTTP 解析、头/体大小、超时、慢读、并发连接上限、响应格式。
- 既有单测（AsrRouting/OcrDocxWriter/…）全通过。

### 10.2 真机自动化冒烟（`scripts/smoke/check_server.js`）

`node scripts/smoke/run.js hymt server` / `vox server`：
1. 确保已加载模型并导入过 FullPack；经 CDP 调用 `Android.setLanServerEnabled(true)`，等待 `lanServerStatus.running`。
2. 检查 `webui`/`apiBase` 格式与地址非空；模拟复制按钮存在且可见（CDP 查询 DOM）。
3. `adb forward tcp:18080 tcp:8080`（或读取 `port` 动态转发），宿主机请求：
   - `/health` 200（免鉴权）；
   - `/v1/models` 200（免鉴权），校验语言数量 78/33 与 capabilities；
   - `/v1/translate` 非流式与流式成功；`/v1/translate` 批量；超限 413；chunked 411；
   - HyTrans `/v1/chat/completions` 200；Vox 返回 501；
   - WebUI `/` 200 且页面含版本；路径穿越 404。
4. 后台保持：按 HOME 键、熄屏（`KEYCODE_POWER`），等待 5 秒后请求仍成功；`dumpsys activity services` 见到前台服务；通知存在。
5. 停止：`Android.setLanServerEnabled(false)` 或通知广播 → 端口断开，再度请求连接失败；唤醒锁释放（`dumpsys power` 不含 tag）。
6. 记录到 `scripts/smoke/` 既有报告格式（若已有约定）。

### 10.3 真机矩阵（两版本各自单独安装验证，另加同机双装验证）

| 场景 | 预期 |
|---|---|
| 只装 HyTrans / 只装 VoxTrans，另一 App 未安装 | 服务开关、API、WebUI 全部正常；无对端查询/等待 |
| Wi‑Fi 局域网访问 / 手机热点访问 | 地址显示正确；电脑浏览器/curl 可达 |
| 息屏 10 分钟后再请求 | 前台服务存活，请求成功；记录机型/系统版本 |
| 后台划掉界面后访问 | 服务与引擎保持，API 正常；重新打开 App 状态一致 |
| 本机翻译与 LAN 请求并发 | LAN 排队/抢占返回可重试错误；本机翻译不被长时间阻塞；SSE 无重复/错乱 |
| 客户端中途断开 | 上游取消（日志/CPU 恢复）；队列继续服务下一请求 |
| 慢客户端/不读响应 | 看门狗 15 秒断开，不阻塞后续请求；本机与队列恢复 |
| Vox worker 卡死（模拟/观察超时） | 单请求 504，worker 被销毁并可重建，后续请求恢复 |
| 大文本/批量/长流 | 正常或明确 413/429/504，不 OOM/不挂死 |
| 网络切换（Wi‑Fi→热点/IP 变化） | 地址列表刷新，无需重启服务；旧地址失效新地址可用 |
| 端口占用（同机双装都开、或端口被占用） | 明确 `port_in_use` 提示并可改端口；默认 8080/8081 互不冲突 |
| 跨 App HTP 互斥触发（同机双装） | 被停引擎方 LAN 返回 503，不崩溃；恢复后服务可用 |
| Android 14/15/16/17 真机（现有 Lenovo Android 16、REDMI Android 17） | 前台服务类型满足，通知/权限流程正常，无 ANR/被杀 |
| 免鉴权直连 | WebUI 无需登录直接可用；`/v1/models` 与 `/v1/translate` 无凭据 200 |
| 空闲自动停止 30 分钟 | 到时停止服务、释放端口/唤醒锁、UI 状态更新 |

### 10.4 构建与发布校验

```bash
./gradlew --no-daemon --console=plain testHymtDebugUnitTest testVoxnexusDebugUnitTest
node --check app/src/main/assets/www/app.js
node --check app/src/main/assets/serverweb/app.js
./scripts/ci.sh
./scripts/build-and-sign.sh
node scripts/smoke/run.js hymt server
node scripts/smoke/run.js vox server
./scripts/verify-release.sh
```

- `scripts/check-doc-versions.sh` 对新文档生效：版本升级后同步所有含「适用版本」头的文档。
- 如引入二维码库，同步更新 `THIRD_PARTY_NOTICES.md`、关于卡片「开源鸣谢」弹窗条目与 `resources/licenses/`（如需）。

---

## 11. 实施顺序与验收标准

| 里程碑 | 内容 | 完成标准 | 粗估 |
|---|---|---|---|
| **M1 共享逻辑** | `ServerLanguages`、`ServerPrompt`、`VoxTextChunker` + 单测 | 单测全过；与 `app.js` 关键行为一致 | 0.5–1 天 |
| **M2 EngineHost** | 抽离引擎管理/Vox 池；Vox 读超时与卡死重建；完整线程/锁改造 | 现有单测、`translate/runtime` 冒烟不回归；Vox 超时可恢复 | 1.5–2 天 |
| **M3 前台服务** | Manifest/权限、`LanServerService`、通知、唤醒/网络锁、`LanConfig`、`NetworkAddresses`、Bridge 4 方法 + 事件 | 真机开关服务、息屏/后台存活、地址正确、端口占用/改端口正确 | 1.5–2 天 |
| **M4 网关** | `MiniHttpServer` + `GatewayCore` + Backend 适配 + 限额/队列/抢占/取消/SSE + 单测 | 单测全过；curl 矩阵通过；本机抢占/断连取消/慢客户端行为符合第 5 节 | 2–3 天 |
| **M5 UI/WebUI** | 设置页卡片、复制/示例、WebUI 页面 | 页面交互完整，地址可复制、二维码可扫；WebUI 独立可用 | 1.5–2 天 |
| **M6 验证发布** | `LAN_SERVER_API.md`、smoke、真机矩阵、文档/版本/README/CHANGELOG | 10.2/10.3 通过；ci/verify 通过；双版本 APK 产出 | 1.5–2 天 |

合计约 **8–12 人日**，与前述评估一致。

### 每阶段风险与预案

- **llama-server 断连不停止生成**：M4 先做真机验证；若无法取消，则依赖 `max_tokens` 上限 + 超时 + 队列门控保证有界；文档明示可能延迟，后续可考虑改用进程内推理接口（不在本期）。
- **Android 14–17 前台服务策略变化**：以真机验证为准；如 `specialUse` 在目标机型受限，先确认系统版本行为再调整类型/权限；备选仅在用户手动打开时使用 `dataSync`（注意 Android 15 的 6 小时限制）。
- **OEM 清后台**：引导电池白名单；服务被系统杀死不自动重启（遵循安全默认），重开 App 可恢复。
- **Vox 吞吐低**：超时/限额保守，队列错误明确；不承诺高并发。
- **端口/实例混淆**：每 App 默认端口不同（8080/8081）、界面显示当前 App 名称与对应地址；测试覆盖同机双装。

---

## 12. 已确认决策与默认约定（无需再确认项）

1. 双版本都做，且完全独立运行/安装。
2. 一个开关同时控制 WebUI + API；地址、示例在设置页显著展示并可复制，默认免密码/密钥直接可用，可开启可选 API Key 访问保护。
3. 前台服务常驻支持切后台/息屏（`specialUse`），冷启动不自动恢复。
4. 默认端口 HyTrans 8080 / VoxTrans 8081，端口占用明确提示可改。
5. 本机翻译优先；局域网串行、有界、可取消；超时/限额按第 5.4 节默认值，后续真机可微调并记录到文档。

---

## 13. v1.12.0 / v1.7.0 增量设计（可选 API Key、Vox chat 包装、统一错误与 SSE、WebUI 重写）

- **可选 API Key**：`LanConfig` 新增 `apiKeyEnabled`（默认 false）与 `apiKey`；首次开启/读取时不足 12 位则用 `SecureRandom` 生成 `ht_` + 28 位字母数字并持久化；`setApiKeyEnabled(true)` 前 `ensureApiKey()`，`regenerateApiKey()` 立即替换旧值；`keyMatches(expected, supplied)` 用 `MessageDigest.isEqual` 常量时间比较并 trim；`normalizeBearer` 大小写不敏感解析 `Bearer <key>`；`maskKey` 仅用于日志/展示。`LanServerService.statusSnapshot` 返回 `apiKeyEnabled/apiKey` 供本机设置页使用，`/health` 与任何 HTTP 响应不包含密钥。
- **鉴权与限流**：`LanGateway.handleV1` 顺序为：静态 WebUI / `/health` / `/openapi.json` 公开 → `/v1/*` 若开启访问保护则校验 `Authorization: Bearer` 或 `X-API-Key`（失败 401 `unauthorized` + `WWW-Authenticate: Bearer realm="HyTrans"`）→ 按来源 IP 固定窗口限流 240 次/分钟（`RateWindow` 在 `ConcurrentHashMap`，>128 键清表；超限 429 `rate_limited` + `Retry-After: 10`）→ 更新 `lastActivityAt`。限流对 `/v1/models` 同样生效；API Key 关闭时完全不要求凭据。
- **OpenAPI 与发现能力**：`GET /openapi.json` 返回 OpenAPI 3.0.3（paths：`/health`、`/v1/models`、`/v1/translate`、`/v1/chat/completions`；securitySchemes：`bearerAuth` 与 `apiKeyAuth`（`X-API-Key`）；`x-error-envelope`、`x-auth-optional` 扩展说明）；`healthJson` 增加 `model`、`authRequired`；`modelsJson.capabilities` 增加 `chatCompletions`（双版本 true）、`chatWrapper`（仅 Vox true）、`styles`（HyTrans 5 种，Vox 空数组）、`maxGlossary`（HyTrans 40，Vox 0）。
- **VoxTrans `/v1/chat/completions` 翻译包装**：
  - 入口：`handleChat` 在 Vox 分支调用 `parseVoxChatTranslate(body)` 生成 `GatewayCore.TranslateRequest(text, source, target, style=general)`，超时沿用 `VOX_TIMEOUT_MS`；执行前写 `X-Translation-Source` / `X-Translation-Target` 响应头，随后复用 `chatStream` / `chatCollect` 输出 OpenAI 兼容结构（`modelId` 不再硬编码 `hy-mt3`）。
  - 语言推断：优先级为显式非标准字段 `target/source` → system/developer 翻译指令（`inferTargetLanguage` 的正则：`translate ... to/into/target language`、中文 `翻译成/译为/目标语言`、`"target":"xx"`）→ 源语言字符集启发（`inferSourceLanguage`：kana→ja、hangul→ko、cyr→ru、arab→ar、hebr→he、thai→th、deva→hi、CJK→zh-CN、latin→en；与 target 相同则 en/zh-CN 互换）；`CHAT_LANG_ALIASES` 覆盖 33 种 Vox 语言代码 + 中英文名（如 simplified chinese→zh-CN、traditional chinese→zh-TW、filipino/tagalog→tl、farsi→fa、cambodian→km、myanmar→my）；`mapLangToken` 不做前缀匹配，避免 `this/thanks` 误判 `hi/th`。
  - 正文提取：`messageContentText` 支持字符串或 content parts 数组；`extractVoxUserPayload` 在 system 已含翻译指令时把 user 整段作为正文，否则依次提取 `Translate "xxx" to ...` 引号内文本、或换行/冒号后的正文；超 `VOX_MAX_TEXT` 返回 413 `text_too_long`；`tools/functions/web_search_options/n>1` 返回 400 `unsupported_parameter`。
- **统一错误与 SSE**：`errorObject(status, code, message)` 生成 `{"code","type","message","retryable"}`；`errorType` 映射 401 authentication_error / 404 not_found_error / 429 rate_limit_error / 503 service_unavailable_error / 504 timeout_error / 其余 4xx invalid_request_error / 其余 server_error；`isRetryable` 对 429/503/504 及 busy/preempted_by_local/engine_not_ready/rate_limited/timeout 为 true；`retryAfterMs`：rate_limited 5000、timeout 1500、其他 1000；`sendErrorWithIndex` 统一 JSON envelope 并为 429/503/504 设 `Retry-After`；`/v1/translate` SSE error 事件附 `retryAfterMs`；`sseErrorJson` 输出 `{"error":{...}}`，Vox chat 流错误后补 `data: [DONE]`。
- **设置页与 WebUI**：`index.html` 在 `#lanBody` 后新增 `.lan-auth`（`#lanApiKeyToggle` 开关、`#lanKeyBox` 密钥展示/复制/重新生成、`#lanKeyHint`）；`app.js renderLanServer` 同步开关/密钥框，复制 WebUI 时若开启保护则拼 `#key=<urlencoded>`；`bindLanEvents` 新增 change/copy/regen 事件（regenerate 走 `lanAskConfirm` 确认）；原生 `MainActivity.setLanApiKeyEnabled/regenerateLanApiKey` 返回 `{ok,enabled,key}` 并 `emitLanServerStatus()`。
- **WebUI 重写（`assets/serverweb/`）**：`index.html` 状态胶囊、可选 API Key 卡片、折叠高级选项（风格/术语表）、可重试提示、输出状态/元信息、API 文档卡（curl 示例复制、`/openapi.json` 链接、错误结构说明）；`style.css` 双版本品牌令牌（`body.vox` 雾海蓝）+ 移动端 560/360px、安全区、≥42px 触控、16px 输入；`app.js` localStorage 保存密钥并消费清理 URL `#key=`、`apiFetch/makeApiError` 解析 `status/code/type/retryable/retryAfterMs/retry-after`、每 4s `/health` 刷新胶囊、按 `/v1/models` capabilities 显示风格/术语表、SSE 逐帧重置 eventName 处理 `start/delta/done/error`、未输出前遇可重试错误最多自动重试 2 次、401 重新要求输入 Key、abort 保留已输出。
- **验证与限制**：新增 `LanGatewayTest` 5 项；`scripts/smoke/check_server.js` 已在 2026-12-28 于 Lenovo TB710FU（SM8650Q / Android 17）双版本真机通过（HyTrans 24/24、VoxTrans 27/27，含 OpenAPI、错误对象、Vox chat 包装与响应头、WebUI 可选鉴权元素、切后台、停止拒连）；附加真机测试验证双版本可选 API Key 全链路（生成/401/错密钥 401/Bearer 200/X-API-Key 200/重新生成旧 401 新 200/关闭后 200、设置页开关与密钥框同步）；全量 `test`（双 flavor 各 115 项）与 `lintHymtDebug lintVoxnexusDebug` 通过；真实局域网跨设备访问 API Key 与浏览器端 WebUI 自动重试/移动端适配仍待补充真机验证。原设计文档第 6 节关于 `chat/completions` 仅 HyTrans 与错误格式的描述以 `LAN_SERVER_API.md` 与本节为准。
