# 运行场景实测矩阵与故障/冲突规避

> 采集日期：2026-12-17
> 对应版本：HyTrans **1.9.13**（versionCode 34） / VoxTrans **1.4.9**（versionCode 24）
> 相关文档：[ENGINE_SELECTION.md](ENGINE_SELECTION.md)、[FINAL_REPORT.md](FINAL_REPORT.md)、[ARCHITECTURE.md](ARCHITECTURE.md)、[experiments/PARAKET_QNN_BENCH.md](experiments/PARAKET_QNN_BENCH.md)

本文把散落在各处的实测数据统一成“场景 → 预期 → 实测 → 状态 → 规避措施”的运行矩阵，覆盖正常路径、降级、故障与冲突，便于后续回归对比和提前规避用户错误设置。

---

## 1. 测试设备与口径

| 项目 | 骁龙验证机 | 天玑验证机 |
|---|---|---|
| 设备 | Lenovo TB710FU（HA28X1GF） | REDMI K80 Ultra（USOV5TNZ8XUW6DJR） |
| SoC | SM8650Q（骁龙 8 Gen 3）/ QTI / Adreno / Hexagon HTP v75 | MT6991（天玑 9400+） |
| 系统 / 内存 | Android 16（SDK 36）/ 7.6 GB（MemTotal 7,762,528 kB） | Android 17 |
| 本轮状态 | 已连接，完成安装与实机采集 | **本次未连接**；仅引用历史实测，标为待复测 |
| 说明 | 空闲系统可用内存约 3.2–3.9 GB；HyTrans Hexagon 就绪时系统可用内存约 1.4–2.0 GB | 无可用通用 NPU 路径，翻译/ASR/OCR 走 CPU |

口径：同一设备同一输入，区分冷/热加载；性能数据取历史基准与本次回归；故障场景只做可安全恢复的操作，不主动重复已知会杀进程的 HTP 冲突实验。

---

## 2. 正常路径实测汇总

| ID | 场景 | 设备/版本 | 实测结果 | 状态/来源 |
|---|---|---|---|---|
| T01 | HyTrans 翻译，Hexagon HTP0 | 骁龙 / 1.9.5 | prefill 1083.6 t/s、decode 36.3 t/s；App 端到端 0.34–0.44s、34.4–36.5 tok/s | 已测（历史 + 本次回归） |
| T02 | HyTrans 翻译，CPU KleidiAI | 天玑 / 1.9.x | prefill 78–97 t/s、decode 20–22 t/s；App 21–22 tok/s | 历史待天玑复测 |
| T03 | HyTrans 翻译，CPU 通用 | 骁龙 | prefill 115.8 / decode 28.3 t/s | 历史 |
| T04 | VoxTrans 翻译（VoxNexus 0.6B CPU） | 骁龙 / 1.4.1 | 46 字句端到端 0.65–0.82s；内部分码 180–195 tok/s；比 HyTrans 快 2.6–4.0× | 已测（本次回归 0.82s） |
| T05 | VoxTrans 翻译 | 天玑 / 1.x | 内部分码 107–111 tok/s；比 HyTrans 快 3.6–4.9× | 历史待天玑复测 |
| T06 | SenseVoice-Small CPU | 骁龙 | RTF 0.02–0.03；4s 中文约 0.09–0.10s，17s 约 0.35–0.38s | 历史 |
| T07 | SenseVoice-Small CPU | 天玑 | 4s 中文 0.119s；17s 0.42–0.45s | 历史待天玑复测 |
| T08 | Parakeet CPU JNI（ARMv8.2 + 动态线程） | 骁龙 / 天玑 | 骁龙 4 线程 RTF ≈ 0.12–0.17；天玑 6 线程 RTF ≈ 0.13–0.16；加载 0.26–0.67s | 历史 |
| T09 | Parakeet QNN（HTP v75） | 骁龙 / 1.4.x | 0.wav 6.625s≈256ms RTF 0.0386；2.wav 7.435s≈252ms RTF 0.034；10s 窗口约 250ms（RTF 0.0255）；相对 CPU 提升 3.5–4.3×，文本一致 | 已测（PARAKET_QNN_BENCH + 集成验证） |
| T10 | Parakeet QNN 加载 | 骁龙 | 首次生成 context 约 12–28s（历史基准 27.8s，集成验证 12.05s）；缓存后 1.7–2.4s；CPU 加载约 0.37–0.49s | 已测 |
| T11 | OCR（PP-OCRv6 small） | 骁龙 / 两版本 | 1000×560 中英混排 6 行，置信度 100%，识别约 0.5s；首次含加载约 1–3s；自动翻译 HyTrans 1.18s / Vox 1.0s | 历史 |
| T12 | 模型状态全就绪（骁龙） | 两版本 | HyTrans：Hy-MT3 1,348,432,160 B、Huihui 1,133,081,760 B、SenseVoice 239,233,841 B、Parakeet CPU 485,425,504 B、OCR 31,824,456 B；Vox：VoxNexus 362,850,848 B、SenseVoice、Parakeet CPU、Parakeet QNN 624,308,803 B、OCR 31,824,456 B | 已测（本次采集） |
| T13 | QNN 模型已导入、CPU 翻译共存 | 骁龙 / 1.4.1 | Vox 翻译正常（0.65–0.82s）；QNN 文件在内部目录就绪（context 未生成）；未出现 HTP/CPU 冲突 | 已测（本次采集；未同时执行 QNN 推理） |
| T14 | VoxTrans QNN 模型导入 | 骁龙 / 1.4.x | 系统文档选择器分 4 次导入 4 文件成功，内部 4 文件 SHA-256 与 `resources/models/parakeet_qnn/` 一致；`qnnReady=true`、`qnnSize=624,308,803`、`qnnContextReady=false`；UI 显示「已就绪」 | 已测（前次 + 本次） |
| T15 | HyTrans 后台 Hexagon 占用 | 骁龙 / 1.9.5（1.9.6 仍适用） | HyTrans Hexagon 就绪后切到 VoxTrans 前台：HyTrans 进程与 `libllama_server.so` 子进程仍存活（PID 31917），HyTrans server 仍 `ready/backend=hexagon`，系统可用内存约 1.9 GB；手动 `stopServer()` 后可用内存回到约 3.2–3.7 GB | 已测（本次采集，见 F12） |

| T16 | VoxTrans 首次启动释放内置模型（模拟缺失） | 骁龙 / 1.4.2 | 移走 VoxNexus/SenseVoice/OCR det 后启动：自动重新释放，3 文件 SHA-256 与 `resources/models/` 一致；模型列表 `bundled=true`、引擎 `ready`、ASR/OCR 就绪，翻译 0.71s | 已测（本次） |
| T17 | HyTrans 首次启动释放内置模型 + 手动 HY-MT3 | 骁龙 / 1.9.6 | 移走 SenseVoice/OCR det 后启动：自动释放且 SHA-256 一致，ASR/OCR 就绪；手动 HY-MT3 模型仍列出并加载，Hexagon 翻译 0.40s / 35.9 tok/s | 已测（本次） |
| T18 | 跨 App HTP 互斥广播 | 骁龙 / 1.9.6+1.4.2 | 向 HyTrans 发 `STOP_ENGINE` 后 server 立即 `stopped`，系统可用内存约 3.57 GB；向 VoxTrans 发 `RELEASE_QNN` 无异常、状态保持 | 已测（本次 shell/系统广播） |
| T19 | loading 阶段停止广播竞态修复 | 骁龙 / 1.9.7 | 调用 `startServer(hexagon)` 后立即发 `STOP_ENGINE`：等待 3s 后 server=`stopped`、无 `libllama_server.so` 子进程、可用内存约 3.7 GB | 已测（本次修复回归） |
| T20 | 单 App 稳定性收敛（v1.9.8/1.4.4） | 骁龙 | 对端未安装时跳过广播/等待；`BundledModels` 释放前检查可用空间（+32 MB 余量）并在不足时返回错误；`getDiagnostics()` 输出 `bundledSynced/bundledError`；模型空列表显示释放失败原因；两版本冒烟通过 | 已实现 + 回归（未安装对端跳过广播为代码路径，未实际卸载对端验证） |
| T21 | 模型包导入 VoxTrans-FullPack（骁龙） | VoxTrans 1.4.5 | 系统文档选择器选中 `/sdcard/Download/HyTrans-Packs/VoxTrans-FullPack-1.0.0.zip`：`modelPackImported`、`skipped=0`；VoxNexus/Parakeet CPU SHA-256 一致；QNN 4 文件写入内部 `files/parakeet_qnn/`；模型/ASR/OCR 就绪、翻译 0.52–0.86s | 已测（本次） |
| T22 | 模型包导入 HyTrans-FullPack（骁龙） | HyTrans 1.9.9 | 选中 `HyTrans-FullPack-1.0.0.zip`：`modelPackImported`、`skipped=0`；Hy-MT3/Parakeet CPU SHA-256 一致；模型/ASR/OCR 就绪；Hexagon 翻译 0.29s / 37.9 tok/s | 已测（本次） |
| T23 | 轻量 APK 校验与模型包格式校验 | 两版本 | APK 不含 `assets/bundled/`（HyTrans 94,416,954 B / VoxTrans 141,307,435 B）；`resources/packs/index.json` 仅含两个 FullPack；zip `sha256sum -c` 与 `unzip -t` 通过 | 已测（本次） |
| T24 | 天玑 VoxTrans-FullPack 导入与 QNN 跳过 | 天玑 1.4.5 | 通过文件选择器确认导入 VoxTrans-FullPack：`modelPackImported`、`skipped=4`；内部 `files/parakeet_qnn/` 为空；`qnnSupported=false`、`qnnReason=非骁龙设备，使用 CPU 兜底`、QNN 行 hidden；模型/ASR/OCR 就绪，CPU 翻译 0.75s；`vox ui\|translate` 通过 | 已测（本次天玑） |
| T25 | 天玑 HyTrans-FullPack 导入与 CPU 翻译 | 天玑 1.9.9 | 导入 HyTrans-FullPack：`modelPackImported`、`skipped=0`；模型/ASR/OCR 就绪；Hexagon 不可用（`caps.hexagon.available=false`）回退 KleidiAI CPU，翻译 0.53s / 27.4 tok/s；`hymt ui\|translate` 通过 | 已测（本次天玑） |
| T26 | 对讲英语→中文（HyTrans，全局目标设为英文） | 骁龙 1.9.11 | 模拟 B 侧英语 ASR：`settings.target=en`、`icLangA=zh-CN`、`icLangB=en`；A 侧输出「嗨，你今天怎么样？」，B 侧状态「已翻译 → 简体中文」；`run.js hymt intercom` 通过 | 已测（本次；修复前会按全局英文目标不翻译） |
| T27 | 对讲英语→中文（VoxTrans，全局目标设为英文） | 骁龙 1.4.7 | 模拟 B 侧英语 ASR：A 侧输出「你好,你今天过得怎么样?」；`run.js vox intercom` 通过 | 已测（本次） |
| T28 | 对讲中文↔法语（HyTrans） | 骁龙 1.9.11 | `icLangA=zh-CN / icLangB=fr`：B 侧法语路由 `parakeet`；B 法语「Bonjour, où est la gare ?」→ A「你好，火车站在哪儿？」；A 中文「你好，火车站怎么走？」→ B「Bonjour, comment aller à la gare ?」 | 已测（本次） |
| T29 | 对讲中文↔法语（VoxTrans） | 骁龙 1.4.7 | `icLangA=zh-CN / icLangB=fr`：B 侧路由 `parakeet` 且显示 `Parakeet QNN`；B 法语→A「您好,车站在哪儿?」；A 中文→B「Bonjour, comment se rendre à la gare ?」 | 已测（本次） |
| T30 | TTS 语言判定与同语系回退（天玑） | 天玑 1.9.13/1.4.9 | 小米默认离线引擎 `com.xiaomi.mibrain.speech`：`zh-CN`/`en-US`/`en-GB` 直接成功；`zh-TW`/`zh-HK`/`yue` 静默回退 `zh-CN` 正常朗读；`fr/de/es/ja/ko` 静默回退默认中文；不再弹“未安装语音包/缺少数据”提示；诊断含 ttsReady/ttsEngine/ttsLocale | 已测（本次天玑） |
| T31 | 骁龙联想 TTS 云端行为与引擎回退 | 骁龙 1.9.13/1.4.9 | 默认 `com.lenovo.menu_assistant.hd`：离线日志 `network is not available` 后立即 onDone（无音频）；联网后云端合成正常 onStart/onDone；App 在 `setLanguage` 不可用时自动枚举其他 TTS 引擎并尝试切换，语言回退不再弹离线/未安装提示，全部不可用才提示「无法朗读：当前没有可用的系统语音引擎」 | 已测（本次骁龙联网/离线模拟） |

补充说明：
- QNN 存储与包体：模型 595 MiB（约 596 MB）+ 首次 context 约 617 MB（encoder.bin 约 588 MB + decoder.bin 23 MB + joiner.bin 6.2 MB）≈ 1.2 GB 内部存储；v1.9.9 / 1.4.5 轻量 APK 约 90 / 135 MiB（不含模型），模型经 FullPack 导入（HyTrans 2.11 GB / VoxTrans 1.74 GB）。
- 内存：Vox idle PSS 约 252–271 MB；HyTrans idle PSS 约 247–282 MB（不含独立 `libllama_server.so` 进程 RSS 约 425 MB）；HyTrans Hexagon 就绪时系统可用内存约 1.37–1.98 GB。

---

## 3. 降级、故障与冲突矩阵

| ID | 场景/配置 | 预期行为 | 实测/代码结果 | 状态 | 规避/后续 |
|---|---|---|---|---|---|
| F01 | HyTrans 查看 QNN 入口 | 不显示 QNN（仅 VoxTrans 支持） | `qnnSupported=false`、`qnnReason="仅 VoxTrans 支持 QNN 加速"`、QNN 行 `hidden=true`；CPU Parakeet 正常 | 已测（本次 1.9.5） | 结构上避免 HyTrans 使用 QNN |
| F02 | 天玑 / 非 HTP v75 设备使用 QNN | 隐藏 QNN 行，明确走 CPU；不崩溃 | 天玑真机实测：`qnnSupported=false`、`qnnReason="非骁龙设备，使用 CPU 兜底"`、QNN 行 hidden；导入 VoxTrans-FullPack 时 QNN 4 文件 `skipped=4` 且内部 `files/parakeet_qnn/` 为空；CPU Parakeet/SenseVoice/OCR/翻译正常 | **已测（天玑 REDMI K80 Ultra / MT6991 / Android 17）** | 后续可复测其他非骁龙平台 |
| F03 | VoxTrans QNN 模型缺文件（如删除 tokens.txt） | `qnnReady=false`，`ready=true`（CPU 兜底），UI 未就绪并提示导入 4 文件 | 实测 `qnnReady=false`、`cpuReady=true`、`qnnBadge=未就绪`、`engDetail` 显示 CPU 可导入 QNN | 已测（本次） | 校验四文件齐全才启用 QNN |
| F04 | QNN 已就绪但 CPU 兜底模型缺失 | 明确警告“无兜底”，不能宣称 CPU 兜底 | **修复前旧 UI 仍显示“CPU 兜底”且 QNN 徽章仅“已就绪”**；1.4.1 修复后：`qnnBadge=已就绪·无兜底`、`qnnDetail=...未装 CPU 兜底模型 · 勿与 HyTrans Hexagon 同用`、`engDetail=Parakeet（骁龙 QNN NPU，未装 CPU 兜底模型）` | 已测（本次修复前后对比） | 建议用户同时保留 Parakeet CPU GGUF；不强制阻止单独用 QNN |
| F05 | QNN 导入时用户取消文件选择 | 状态不变，提示已取消，进度区隐藏 | 实测事件 `parakeetError {"error":"已取消选择"}`；模型状态保持不变；`parakeetProgressWrap.hidden=true` | 已测（本次） | 现有 `onActivityResult` 分支已覆盖 |
| F06 | 导入非 QNN/伪造 `.so` 文件 | 校验失败报错，不覆盖已有模型 | 代码先写 `.part`，写完后校验 ELF 魔数/最小长度，通过后才删除旧目标并改名；失败删除临时文件 | **代码路径已确认；UI 选择器自动化实测未完成，待补测** | 保留现有 ELF 校验；后续用真实 UI 回归 |
| F07 | 内部存储不足时导入 QNN | 提前报错，不产生半成品/不浪费复制 | 1.4.1 新增导入前预检：按所选文件大小 +（context 未生成 ? 650 MB : 16 MB 余量）检查 `parakeetQnnDir.getUsableSpace()`，不足直接 `parakeetError` 并提示清理空间 | **已实现；尚未做低存储压测** | 后续用受控小分区/填充文件验证阈值 |
| F08 | 只导入 4 个文件中的部分文件 | 保存已选文件但 `qnnReady=false` 并报不完整；全部导入后才启用 | 历史实测：分步导入前 3 个时 `qnnReady=false`，第 4 个导入后 `qnnReady=true` 且清除旧 context；代码对未选中目标文件直接报错 | 已测（分步导入历史 + 本次取消测试） | UI 提示多选 4 个文件 |
| F09 | 删除 QNN 模型 | 清空内部 QNN 目录与 context，重置引擎，回到 CPU 路径 | 历史实测桥接 `deleteParakeetQnnModel()` 后内部目录清空、`qnnReady=false`、`cpuReady=true`、`backend=""`；UI 为二次确认删除；本次未重复删除（避免重复导入 596 MB） | 已测（历史）；UI 删除待补一次回归 | 保留二次确认与删除后重置 |
| F10 | QNN 加载或识别失败 | 不崩溃，自动回退 CPU 一次并提示 | 历史实测：移除 `libencoder.so` 模拟 QNN 不可用 → `backend=cpu`、加载 488 ms、识别 1073 ms、文本正确；`ParakeetQnnEngine` 异常时 `reset` + `parakeetQnnFailed` 一次性回落 | 已测（历史） | 失败提示「已切换 CPU 兜底」；无 CPU 模型时返回明确错误 |
| F11 | QNN 版 sherpa JNI 下运行 SenseVoice CPU | SenseVoice 仍正常 | 历史实测：替换 QNN JNI 后 SenseVoice `loadMs=1448`、`ms=154`、中文文本正确 | 已测（历史） | 两引擎共用同一 2.0.2 JNI API |
| F12 | **跨 App HTP 冲突：HyTrans Hexagon 翻译运行中，再在 VoxTrans 启动 Parakeet QNN** | 不应同时占用 HTP；需自动互斥 | 历史基准：8 GB SM8650 上 HyTrans `llama-server -ngl 99 --device HTP0` 与 QNN Parakeet 并发导致应用/系统异常；此前确认 HyTrans Hexagon 切后台仍占用 HTP（可用约 1.9 GB） | **已修复（1.9.6/1.4.2，1.9.7 修复 loading 竞态）**：VoxTrans 加载 QNN 前发送 `STOP_ENGINE` 广播并等 350 ms；HyTrans 启动 Hexagon 前发送 `RELEASE_QNN` 广播并等 350 ms；广播处理递增 `serverGen`，启动线程创建进程前检查 gen 并退出；实测 loading 阶段广播后 server 保持 stopped、无子进程、可用内存约 3.57–3.7 GB | 保留 QNN 详情/Toast 提示；尚未通过真实“语音识别触发 QNN 加载”做端到端并发测试 |
| F13 | HyTrans 同 App 同时用 Hexagon 翻译 + QNN ASR | 不允许出现 | HyTrans 不显示/不启用 QNN（F01），且 APK 不打包 QNN 库/模型 | 设计保证 + 已测 QNN 行隐藏 | 维持仅 VoxTrans QNN |
| F14 | QNN 重导入模型后旧 context 残留 | 清除旧 `encoder.bin/decoder.bin/joiner.bin`，避免模型与缓存不匹配 | 代码在四文件齐全且 `qnnReady` 后调用 `deleteParakeetQnnContext` 并 `resetParakeet()`；导入过程中先写 `.part` 再原子替换 | 代码路径已确认，未单独做模型替换实测 | 若未来升级 QNN 模型版本，务必实测旧 context 清理与 CPU/QNN 回退 |
| F15 | 仅装 QNN、不装 CPU 兜底时的 ASR 路由 | 有 QNN 时仍应可选 Parakeet；失败时给出无兜底错误 | `parakeetAvailable()` 在 QNN 就绪时返回 true；`qnn + !cpuReady` 状态已实测（F04）；未实际触发“QNN 失败且无 CPU”的识别测试 | 部分实测（状态/UI 已测，失败场景待测） | 已在 UI 明确标注“无兜底”；文档建议同时装 CPU 模型 |
| F17 | 内置 VoxNexus 模型删除 | 内置模型不可删除 | 1.4.2 模型列表对 `bundled=true` 隐藏删除按钮并显示「内置」；`deleteModel()` 拒绝；实测调用后模型仍在、列表不变 | 已测（本次） | 防止误删导致开箱不可用 |
| F18 | （历史）首次启动释放内置模型失败（存储不足/中断） | 给出错误提示，不破坏已有模型；手动导入仍可用 | 1.4.4/1.9.8 新增释放前空间预检（缺失资产总大小 + 32 MB 余量），不足时跳过复制并通过 `bundledModelsReady.error` + 模型空列表显示「内置模型释放失败…」；`.part` 临时文件避免半成品 | 已实现；低存储压测待补 | 用户清理空间后重启或手动导入；`getDiagnostics()` 可查看 `bundledError` |
| F16 | 低内存 / 8 GB 设备同时保留大模型 | 不崩溃；失败可回退 | HyTrans Hexagon 就绪时系统可用内存约 1.4–2.0 GB；停止后约 3.2–3.7 GB；QNN 自身模型+context 约 1.2 GB；因此 8 GB 上不建议 Hexagon + QNN 并发 | 已测内存占用 | 限制 VoxTrans QNN；HyTrans 保持 CPU Parakeet |

---

## 4. 已实现的防误设置/防冲突措施（v1.9.9 / v1.4.5）

- **单 App 独立稳定（v1.9.8 / 1.4.4，延续至 1.9.9/1.4.5）**：未安装对端 App 时跳过跨 App 广播与 350 ms 等待。
1. **离线模型包导入（v1.9.9 / v1.4.5）**
   - APK 不内置模型；仅 `HyTrans-FullPack-1.0.0.zip` 与 `VoxTrans-FullPack-1.0.0.zip` 两个 FullPack；设置页「导入模型包」一次安装全部模型（manifest/变体/设备约束/路径安全/空间/逐文件 SHA-256 校验，`.packpart` 原子替换）。
   - QNN 文件通过 `deviceConstraints` 条件安装；不支持设备自动跳过；导入后清理旧 context、重置 ASR/OCR/引擎并自动启动翻译模型；单文件导入保留作为备用。
2. **跨 App HTP 双向互斥（v1.9.6 / v1.4.2，v1.9.7 修复 loading 竞态）**
   - VoxTrans 加载 QNN 前发送 `com.hytrans.app.action.STOP_ENGINE` 请求停止 HyTrans Hexagon 引擎并等待 350 ms；HyTrans 启动 Hexagon 前发送 `com.hytrans.vox.action.RELEASE_QNN` 请求释放 VoxTrans QNN 并等待 350 ms。
   - 两个 App 动态注册导出广播接收器；HyTrans 收到停止请求时先递增 `serverGen`，启动线程创建进程前校验 gen；实测停止后可用内存回到约 3.57–3.7 GB、loading 阶段不会残留子进程。
3. **QNN 仅 VoxTrans + HTP v75 可见**
   - `ModelStore.parakeetQnnSupportReason()` 检查 flavor、Qualcomm、`SM8650/SM8635/SM7675` 与 5 个 QNN 库；HyTrans 行隐藏，天玑/其他平台不显示。
4. **QNN 详情与状态明确**
   - 就绪时详情追加 `勿与 HyTrans Hexagon 同用`；未生成 context 显示「首次加载约 30 秒」；已生成显示「NPU 缓存已生成」。
   - CPU 兜底缺失时徽章改为 `已就绪·无兜底`，详情与引擎说明均提示 `未装 CPU 兜底模型`。
   - 首次 QNN 加载 Toast 提示已请求停止 HyTrans Hexagon 翻译。
5. **QNN 导入前置校验**
   - 已有：文件名归位、ELF 魔数/最小体积、临时 `.part` 原子替换、四文件完整校验、旧 context 清理、导入取消/处理中互斥。
   - 新增：内部存储空间预检（按文件大小 + 650 MB/16 MB 缓存余量），不足时不开始复制并给出 MB 级提示。
6. **诊断信息可追踪**
   - `getDiagnostics()` 新增 `parakeetQnnSupported/qnnReady/qnnContextReady/qnnSize/parakeetBackend` 以及 `ocrReady/ocrLoaded/ocrSize`，便于用户反馈时直接判断硬件/模型/回退状态。
7. **回退路径**
   - QNN 加载/识别异常自动一次回退 CPU Parakeet；无 CPU 模型时返回明确错误；SenseVoice/QNN 共用 JNI 已回归。
8. **文档与操作提示**
   - README / FINAL_REPORT / NATIVE_LIBS / ENGINE_SELECTION / 本矩阵均记录内置模型、QNN 内部存储、首次缓存空间、HTP 互斥与回退规则。

### 尚待决策的进一步防护
- **旧版本 App 兼容性**：双向互斥广播仅在新版 HyTrans 1.9.6 / VoxTrans 1.4.2 及以后生效；如果只升级一个 App，旧版没有接收器，仍依赖 UI/Toast 提示用户手动停止。
- **HyTrans 退后台是否自动释放 Hexagon 引擎**：目前不做（避免影响用户正常切应用/文档翻译），跨 App 场景改由 VoxTrans 加载 QNN 前的广播停止。
- **QNN 无 CPU 兜底时是否禁用 QNN**：当前选择“允许使用但明确警告”，避免强制要求额外 463 MB 模型；若实际反馈误用较多，再考虑首次加载前确认或要求先装 CPU 模型。

---

## 5. 采集缺口与后续计划

| 优先级 | 缺口 | 建议采集方式 |
|---|---|---|
| P0 | 内置模型首次安装（清除数据/新装）真实端到端回归 | 本次通过移走文件模拟首次启动；后续可在备用机执行 `adb shell pm clear` 后计时释放与首启 UI 体验；检查无残留 `.part` |
| P0 | loading 阶段广播验证已通过（T19）；后续补真实语音触发 QNN 端到端并发 |
| P0 | QNN 加载触发跨 App 自动停 HyTrans 的端到端验证 | 需真实语音/测试音频触发 `loadParakeetEngine`，确认广播 + 350 ms 等待后 QNN 启动稳定、不崩溃 |
| 已完成 | 天玑真机复测（QNN 行隐藏、CPU 路由、模型包跳过、翻译/ASR 性能） | 见 T24/T25：VoxTrans 0.75s；HyTrans 0.53s / 27.4 tok/s；QNN skipped=4 |
| P0 | QNN 模型加载后的真实进程内存峰值/RSS（当前仅记录模型文件与 context 体积） | 需要可重复触发的识别入口/测试音频注入，不改用户数据的前提下采集 `dumpsys meminfo` |
| P1 | QNN ASR 与 Vox CPU 翻译并发吞吐 | 分段流水线实验：QNN 识别第 N 段，同时 Vox 翻译第 N-1 段，记录端到端与 CPU/内存 |
| P1 | 低存储导入 QNN 预检阈值实测 | 在测试机填充内部存储至阈值附近，验证错误提示与无半成品 |
| P1 | 无效文件导入 UI 实测、删除按钮 UI 实测 | 通过 SAF 选择伪造 `.so` 与真实点击删除，记录事件与文件哈希 |
| P1 | QNN 失败且无 CPU 兜底场景 | 临时移走 CPU GGUF + 破坏/移走 QNN 文件后触发识别，确认错误文案与不崩溃 |
| P2 | 12/16 GB 骁龙 HyTrans Hexagon + QNN 共存 | 仅在确认安全设备上压测；未通过前保持互斥策略 |
| P2 | HTP v79/v81（8 Elite/8 Elite Gen 5）QNN 兼容性 | 需要对应真机与对应 Stub/Skel 库再评估 |
| P2 | 功耗/发热与持续降频 | 连续 5–10 分钟语音/翻译循环，记录电量、温度、帧率/RTF 变化 |

---

## 6. 复现与更新约定

- 正常路径：`node scripts/smoke/run.js hymt ui|translate`、`node scripts/smoke/run.js vox ui|translate`；状态通过 `Android.getDeviceInfo/getRuntimeInfo/getServerStatus/getParakeetStatus/getAsrStatus/getOcrStatus/getEngineCapabilities/getDiagnostics` 采集。
- 故障验证应可恢复：改名前先确认原文件存在，验证后立即恢复并核对大小/SHA-256；已知会杀进程的 HTP 冲突不要在主力设备上反复复现。
- 每次新增场景或修复防误设置后，在本矩阵补充一行（日期、版本、设备、结果、证据），并同步 `ENGINE_SELECTION.md` 的决策/重评估条件与 `docs/CHANGELOG.md`。
