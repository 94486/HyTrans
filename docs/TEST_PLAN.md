# HyTrans / VoxTrans 完整测试方案（Test Plan）

> 适用版本：HyTrans **1.10.0**（versionCode 41） / VoxTrans **1.5.0**（versionCode 31）
> 更新日期：2026-12-25　｜　作者：**略懂的大龙猫**
> 相关文档：[FINAL_REPORT.md](FINAL_REPORT.md)、[ENGINE_SELECTION.md](ENGINE_SELECTION.md)、[RUNTIME_TEST_MATRIX.md](RUNTIME_TEST_MATRIX.md)、[ARCHITECTURE.md](ARCHITECTURE.md)

本文以实际踩坑案例（对讲语言组合、模型包导入、QNN/HTP 冲突、跨 App 场景、自带模型与手动模型迁移、单 App 稳定性等）为基础，形成从构建、自动化冒烟、真机功能、故障注入、性能/稳定性到发布签收的完整测试方案。

---

## 1. 测试目标与质量门禁

### 1.1 测试目标
1. **正确性**：文本/文档/OCR/语音/对讲翻译结果与目标语言一致，语言对不受主界面全局设置干扰。
2. **可用性**：轻量 APK + 对应 FullPack 一次导入即可使用；进度、错误提示、状态刷新清晰。
3. **稳定性**：单 App 独立运行不依赖对端 App；长期使用无明显崩溃/ANR/内存泄漏；GPU/NPU 异常能回退。
4. **兼容性**：骁龙（Hexagon/HTP v75）与天玑（CPU KleidiAI）均通过；Android 10–17 能力探测安全。
5. **可交付性**：APK 16 KB 对齐、签名一致、哈希/文档/模型包索引一致、许可证与诊断材料齐全。

### 1.2 发布阻断标准（Blocker）
出现以下任一情况不得发布：
- P0/P1 级缺陷未关闭（含翻译成错误目标语言、无法启动、模型导入破坏旧模型、HTP 冲突崩溃等）；
- `scripts/ci.sh`、`scripts/verify-release.sh` 任一失败；
- 骁龙或天玑至少一台设备 `ui` / `translate` / `intercom` 冒烟失败；
- APK 仍包含 `assets/bundled/`、模型包索引不是 2 个 FullPack、或文档哈希与产物不一致；
- 关键语言对（zh↔en、zh↔fr/de/es）或用户报告过的回归场景未复测通过。

---

## 2. 测试环境与设备矩阵

| 设备 | SoC / 平台 | 系统/内存 | 预期后端 | 用途 |
|---|---|---|---|---|
| Lenovo TB710FU | SM8650Q（骁龙 8 Gen 3，HTP v75） | Android 16 / 7.6 GB | HyTrans：Hexagon NPU + CPU ASR/OCR；VoxTrans：CPU 翻译 + QNN/CPU Parakeet | 主验收机：NPU/QNN/HTP 冲突/模型包 |
| REDMI K80 Ultra | MT6991（天玑 9400+） | Android 17 | 全 CPU（KleidiAI）；QNN 不支持需跳过 | 跨平台/CPU 路由/QNN 跳过 |
| 其他骁龙（非 v75） | 例如 v79/v81 | 待补 | QNN 隐藏，CPU 兜底 | 后续兼容性回归 |
| 模拟/低端设备 | 4–6 GB 内存、Android 10–12 | 待补 | CPU | 低内存/旧系统回归 |

测试资源：
- APK：`dist/HyTrans-<ver>-debug.apk`、`dist/VoxTrans-<ver>-debug.apk`（哈希核对 `docs/FINAL_REPORT.md`）。
- 模型包：`resources/packs/HyTrans-FullPack-1.0.0.zip`、`VoxTrans-FullPack-1.0.0.zip`。
- 固定测试文本/音频：模型包 `test_wavs`（0/2/1.wav）、固定英/中/法语句子、OCR 1000×560 六行混排测试图。
- 测试前清理：`adb -s <serial> shell pm clear <pkg>`（或保留旧数据测试升级）并在 `设置→模型` 重新导入 FullPack。

---

## 3. 测试分层与现有自动化资产

| 层级 | 内容 | 工具/脚本 | 何时跑 |
|---|---|---|---|
| L0 静态/构建 | JS 语法、JVM 单测、lint、双 flavor 构建、16 KB 对齐、APK 不含内置模型、pack 索引/校验 | `scripts/ci.sh`、`scripts/verify-release.sh`、`sha256sum -c`、`unzip -t` | 每次提交/发布前 |
| L1 真机 CDP 冒烟 | 启动/UI 元素/版本作者、主翻译、对讲英语→中文、预热与线程预算探针 | `node scripts/smoke/run.js <hymt\|vox> ui\|translate\|intercom\|runtime` | 每台真机每次发布前 |
| L2 功能测试 | 模型包/文本/文档/语音/对讲/OCR/设置/故障注入（见第 4 节） | 手工 + CDP 辅助 | 版本验收/改动关联模块回归 |
| L3 专项/性能/稳定性 | RTF/tok/s、加载耗时、内存、连续对话、温升、故障恢复 | 手工/日志/CDP 查询 | 大版本或引擎/模型改动后 |
| L4 兼容/边界 | 不同 OEM 文件选择器、权限、语言列表、无网络、TTS 缺失 | 真机矩阵 | 发布前抽样 |

常用真机命令：
```bash
export PATH="$ANDROID_HOME/platform-tools:$PATH"
adb devices -l
node scripts/smoke/run.js hymt ui
node scripts/smoke/run.js hymt translate
node scripts/smoke/run.js hymt intercom
node scripts/smoke/run.js hymt runtime
node scripts/smoke/run.js vox ui
node scripts/smoke/run.js vox translate
node scripts/smoke/run.js vox intercom
node scripts/smoke/run.js vox runtime
```
> `runtime` 会先 force-stop 冷启动应用，验证 `getDiagnostics()` 新字段、ASR/OCR 预热结果（`lastPrewarm`：`result=ok` 或 `result=skip-mem avail=... required=...`）、OCR 离开释放，以及 `translationBusy` 上报后的 `cpuTranslationOverlap`（Hexagon 后端为 false，CPU/Vox 为 true）。
> 两台设备同时连接时给 `adb`/`node scripts/smoke/run.js` 设置 `ANDROID_SERIAL=<serial>`，避免命令落到错误的设备。

---

## 4. 功能测试用例

> 用例编号：**F-** 功能、**M-** 模型包、**A-** 语音/对讲、**O-** OCR、**E-** 异常/冲突、**P-** 性能/稳定性。
> 每条需记录：设备、版本、预置条件、结果、证据（截图/日志/CDP JSON）。

### 4.1 安装与基础界面（F）
| ID | 场景/步骤 | 预期结果 |
|---|---|---|
| F-01 | 全新/清数据安装 HyTrans，启动 | 无崩溃；品牌/标题/关于作者「略懂的大龙猫」；版本号与 `version.properties` 一致；APK 无内置模型，模型页为空并提示导入模型包 |
| F-02 | 全新/清数据安装 VoxTrans，启动 | 品牌 VoxTrans、33 语言、隐藏术语/风格/加速/生成参数；模型页提示导入 VoxTrans-FullPack |
| F-03 | 文本翻译 zh↔en（两 App） | 结果正确；流式输出；停止按钮可用；历史新增记录 |
| F-04 | 长文本/超长句 | 分段/流式正常；超长提示建议文档模式；无卡死 |
| F-05 | 文档翻译 txt/md/docx + 导出 | 分块翻译、进度更新、停止/继续有效；导出文件可打开 |
| F-06 | 术语表/翻译风格（HyTrans） | 只在 HyTrans 可见；提示词生效 |
| F-07 | 离线飞行模式 | 除用户主动下载外所有功能正常；本机回环不受影响 |
| F-08 | 历史记录 | 重启后保留；超量/超长裁剪与配额降级不崩溃 |

### 4.2 模型包与模型管理（M）
| ID | 场景/步骤 | 预期结果 |
|---|---|---|
| M-01 | HyTrans 设置→导入模型包→选 `HyTrans-FullPack-1.0.0.zip` | 校验/进度正常；`modelPackImported`；模型列表出现 Hy-MT3/Parakeet；ASR/OCR 就绪；自动启动翻译模型；翻译正常 |
| M-02 | VoxTrans 导入 `VoxTrans-FullPack-1.0.0.zip`（骁龙 HTP v75） | 同 M-01；QNN 4 文件进入内部 `files/parakeet_qnn/`；`skipped=0` |
| M-03 | VoxTrans 导入 VoxTrans-FullPack（天玑/非 v75） | `skipped=4`；内部 QNN 目录为空；模型/SenseVoice/OCR/Parakeet CPU 就绪；翻译 0.75s 级正常 |
| M-04 | 在 HyTrans 误选 VoxTrans-FullPack（反之亦然） | 提示模型包不适用于当前 App；不修改任何现有模型 |
| M-05 | 选择非 zip/损坏 zip/缺 `manifest.json`/错误 schema | 明确错误；不产生 `.packpart` 残留；原模型保持不变 |
| M-06 | 篡改 zip 内某文件/大小不符/SHA 不匹配 | 导入失败并指出文件校验失败；不覆盖旧模型 |
| M-07 | 导入过程中取消选择器 | 提示「已取消导入模型包」；进度隐藏；状态不变 |
| M-08 | 可用空间不足（阈值附近） | 导入前报所需/可用 MB；不开始复制；无半成品 |
| M-09 | 导入中杀 App/断电重启 | 残留 `.packpart` 不污染旧模型；重试可成功 |
| M-10 | 已有可用模型时重复导入 | 旧文件被校验后原子替换；旧 QNN context 清理；重新加载正常 |
| M-11 | 单独导入 GGUF / ASR / OCR / QNN（备用入口） | 各入口仍工作；错误提示/校验/进度正常 |
| M-12 | 删除模型后再导入/切换 | 当前模型删除后自动选中逻辑正确；可重新导入恢复 |
| M-13 | `getDiagnostics()` | 包含版本/设备/内存/引擎/模型/ASR/QNN/OCR 状态与日志尾部，无异常堆栈泄露 |

### 4.3 语音输入与对讲（A）
| ID | 场景/步骤 | 预期结果 |
|---|---|---|
| A-01 | SenseVoice 中文/英文/日韩粤语音输入 | 识别正确；RTF 约 0.02–0.03；结果进入翻译 |
| A-02 | 长语音（>10s） | 录音中 `asrPartial` 实时更新；停止后合并；取消无残留事件 |
| A-03 | 未装模型/无麦克风权限 | 明确提示并跳转/复位；不崩溃 |
| A-04 | 对讲 A 中文 ↔ B 英文（B 英语→A 中文回归） | 强制把主界面 target 设为英文后，B 英语仍翻译成 A 中文；状态「已翻译 → 简体中文」；`run.js <hymt|vox> intercom` 通过 |
| A-05 | 对讲 A 中文 ↔ B 法语/德语/西语（双方方向） | B 侧自动路由 Parakeet；B 欧洲语言→A 中文、A 中文→B 欧洲语言译文正确（见 T28/T29） |
| A-06 | 对讲 A 中文 ↔ B 英语/中文↔欧洲语混合切换 | 连续多轮 A/B 对话；每轮目标语言正确，不被上轮/主界面目标污染 |
| A-07 | 对讲双方选择相同语言 | 自动交换或阻止；提示明确 |
| A-08 | 对讲 VoxTrans 选择不支持语种（如 sv/da/fi/el/hu/ro） | 无法选择或提示当前 App 不支持；需用 HyTrans；不出现错误调用 |
| A-09 | 对讲中断/切换页面/切语言 | 立即取消当前录音/翻译/TTS；状态复位；无残留回调 |
| A-10 | 对讲 VAD 自动结束/20s 上限 | 停顿约 1.1s 自动结束；20s 自动停止；不截断/卡死 |
| A-11 | 对讲自动朗读开关 | 开：目标语言 TTS 尝试朗读；关：只显示文字；系统无该语种语音不崩溃 |
| A-12 | Parakeet 欧洲语言（法/德/西/意/葡/俄等）输入 | 自动走 CPU Parakeet 或 QNN（骁龙 VoxTrans）；QNN 不可用回退 CPU |
| A-13 | Parakeet QNN 首次/二次加载 | 首次 context 生成约 12–28s 提示；之后 1.7–2.4s；RTF 约 0.025–0.039；文本与 CPU 一致 |
| A-14 | QNN 缺 CPU 兜底模型 / QNN 失败 / 缺 tokens.txt | UI 显示「已就绪·无兜底」/ 自动回退 CPU 并提示；不崩溃 |
| A-15 | QNN 导入取消/非法文件/空间不足/删除 | 状态不变/报错不覆盖旧模型/删除清空内部目录并回退 CPU |
| A-16 | TTS 朗读：zh-CN/en-US/en-GB；zh-TW/yue 回退；无语音包语言；骁龙联想云端 TTS（离线/联网） | 可用语言正常朗读；同语系回退静默成功；无语音包语言静默回退默认语音；不误报“不支持”；`getDiagnostics()` 含 ttsReady/ttsEngine/ttsLocale |

### 4.4 OCR 模式（O）
| ID | 场景/步骤 | 预期结果 |
|---|---|---|
| O-01 | 相册选图 → 自动识别 → 翻译 | 预览/原文/译文显示；可编辑原文重译；历史写入 OCR |
| O-02 | 拍照 → 返回 App | 识别成功；临时 MediaStore 照片清理无残留；取消/启动失败清理并复位 |
| O-03 | 未选图初始界面 | 预览区隐藏无破图占位；选择区正常 |
| O-04 | 空识别结果 | 隐藏原文/译文卡并提示重试 |
| O-05 | 导出 TXT/MD/DOCX | 文件内容完整；DOCX 可 `unzip -t`/Word 打开 |
| O-06 | OCR 语言选择/目标切换 | 与源/目标语言目标一致（不因全局 target 改变而翻错） |
| O-07 | 进入/离开 OCR 页 | 进入保留已加载 ASR；离开卸载 OCR 引擎并复位状态 |

### 4.5 异常、冲突与恢复（E）
| ID | 场景/步骤 | 预期结果 |
|---|---|---|
| E-01 | HyTrans QNN 入口检查 | HyTrans 不显示 QNN、`qnnSupported=false`；CPU Parakeet 正常 |
| E-02 | HyTrans Hexagon 翻译运行中 → VoxTrans 加载 QNN | 双向广播互斥：VoxTrans 先请求停止 HyTrans Hexagon；HyTrans 启动 Hexagon 前请求释放 Vox QNN；不崩溃 |
| E-03 | HyTrans `loading`（Hexagon 启动中）收停止广播 | server 保持 `stopped`；无 `libllama_server.so` 残留；可用内存回升 |
| E-04 | 单 App 模式（仅装 HyTrans 或仅装 VoxTrans） | 跳过跨 App 广播/等待；启动/识别无额外延迟；全功能正常 |
| E-05 | 用户装错模型包/错误模型文件 | 明确拒绝理由；不破坏已有模型；引导导入正确 FullPack |
| E-06 | 强杀 App/重启/切换网络/低存储 | 重启后状态一致；无 ANR；模型包可重试；不丢历史（localStorage 正常） |
| E-07 | 引擎进程异常退出/模型文件被删 | UI 状态转错误并允许重试/回退 CPU；不无限加载 |
| E-08 | 系统 TTS 缺失/失败 | 提示并继续文本结果，不崩溃 |
| E-09 | 版本升级（保留数据） | 旧设置/历史兼容迁移；模型包文件校验后可用 |

### 4.6 性能与稳定性（P）
| ID | 指标/场景 | 验收参考 |
|---|---|---|
| P-01 | HyTrans 翻译（骁龙 Hexagon / 天玑 KleidiAI） | 骁龙 0.3–0.5s / ~35 tok/s；天玑 ~0.5s / ~20–28 tok/s；无回退到错误后端 |
| P-02 | VoxTrans 翻译（骁龙/天玑 CPU） | 短句约 0.13–1.0s；无卡顿 |
| P-03 | 模型包导入耗时与内存 | 2.11 GB / 1.74 GB 导入成功，进度/速度正常；不 OOM；校验 SHA 通过 |
| P-04 | 连续语音/对讲 10–20 轮 | 无状态错乱/延迟累积；ASR 缓存保留；内存可接受 |
| P-05 | 长时间/重复翻译循环 10–30 分钟 | 无崩溃/ANR；温度/降频可接受；日志无异常 |
| P-06 | 冷/热启动 | HyTrans 模型加载约 2–5s；VoxTrans 立即；不反复重建 QNN context |
| P-07 | 低内存/后台切换 | 切后台/锁屏/回前台状态正确；必要时可重新加载引擎；不崩溃 |

---

## 5. 故障注入检查清单

1. **模型/文件故障**：缺 tokens、错 ELF、截断文件、错误 SHA、非本 App 包、重复文件、manifest 缺字段、zip bomb/路径穿越（`../`）、只导入部分文件。
2. **存储故障**：空间不足、复制中断、旧 `.part` 残留、清除数据后重装。
3. **硬件/资源故障**：关闭 NPU/无 QNN 库、HTP 被占用、CPU 线程超卖、低内存、模型加载中崩溃。
4. **权限/系统故障**：拒绝麦克风/存储、无相机 App、无 TTS 引擎、无网络（下载入口）、切换深色/旋转/字体缩放。
5. **App 间冲突**：两个 App 同时安装/仅安装一个/旧版无广播接收器、HyTrans Hexagon 与 VoxTrans QNN 互斥。
6. **输入边界**：超长文本、空文本、单字符、标点混合、emoji、特殊符号、多行/混合语言。

---

## 6. 回归策略与本次教训

- **每个已修复缺陷必须补一个自动化或固定手工回归用例**：本次对讲英文→中文回归源于 `translateText` 忽略 `tgtCode` 且缺少“对讲语言与主界面目标不同”的用例；现已加入 `scripts/smoke/check_intercom.js` + `run.js <hymt|vox> intercom`，CI 之外每次真机发布前强制跑。
- **语言对回测原则**：同时测试 `主界面 target 与对讲目标一致/不一致` 两种状态；至少覆盖中↔英、中↔法/德/西各一个欧洲语种；不能只测默认设置。
- **模型相关改动后必测**：FullPack 导入成功/错误 App/损坏/取消/低空间/QNN 跳过；单文件备用入口不回归。
- **引擎/硬件改动后必测**：HyTrans Hexagon/CPU 切换；VoxTrans QNN 首次/热加载/CPU 回退；跨 App HTP 互斥（含 loading 阶段）与单 App 独立性。
- **缺陷复盘归档**：在 `docs/CHANGELOG.md` 与本文件“本次教训”记录根因，避免同类问题重复出现。

---

## 7. 发布验收清单（签收表）

发布前逐项确认并记录到 `docs/FINAL_REPORT.md` / `docs/CHANGELOG.md`：
- [ ] `version.properties` 已升级；文档/关于页/产物文件名一致
- [ ] `node --check` 全部 JS 脚本通过
- [ ] `scripts/ci.sh` 通过（含 JVM 单测、双 flavor 构建）
- [ ] `scripts/build-and-sign.sh` 通过；APK 16 KB 对齐
- [ ] `scripts/verify-release.sh` 通过（哈希、文档、无内置 assets、仅两个 FullPack）
- [ ] 模型包 `sha256sum -c` 与 `unzip -t` 通过；包名/版本与 App 匹配
- [ ] 骁龙：全新/升级安装 → FullPack 导入 → `ui` / `translate` / `intercom` 冒烟通过（A-04/A-05/E-02）
- [ ] 天玑：安装 → VoxTrans-FullPack 导入（`skipped=4`）→ CPU 翻译/QNN 隐藏 → `ui` / `translate` / `intercom` 通过
- [ ] OCR 相册/拍照/导出 TXT/MD/DOCX 回归
- [ ] 模型包版本/哈希写入 `docs/FINAL_REPORT.md`、`docs/CHANGELOG.md`、`resources/packs/SHA256SUMS`
- [ ] 提交作者 `略懂的大龙猫`，打版本 tag，APK 推送设备 `/sdcard/Download/`

---

## 8. 测试记录与缺陷模板

### 8.1 用例执行记录
| 字段 | 示例 |
|---|---|
| 用例 ID | A-04 |
| 设备/系统 | Lenovo TB710FU / Android 16 |
| 版本 | HyTrans 1.9.11 / VoxTrans 1.4.7 |
| 预置条件 | FullPack 已导入；对讲 A=zh-CN，B=en；主界面 target=en |
| 步骤/输入 | 模拟 B 英语 ASR 结果 `Hello, how are you today?` |
| 实际结果 | A 侧输出「嗨，你今天怎么样？」 |
| 结论 | PASS；附件：CDP JSON/截图 |

### 8.2 缺陷报告
- 标题：`[模块][版本] 现象`
- 环境/设备/版本/模型包版本
- 复现步骤、实际/期望结果
- 影响范围与严重级别（P0 阻断发布 / P1 核心功能不可用 / P2 有明显体验问题 / P3 细节优化）
- 根因（修复后补）、修复版本、回归用例 ID、复测结果

---

## 9. 现有文档与自动化对应关系

| 测试内容 | 现有入口 |
|---|---|
| 构建/单测/lint | `scripts/ci.sh`、`app/src/test/java/com/hytrans/app/*Test.java` |
| APK/文档/包索引校验 | `scripts/verify-release.sh` |
| UI/翻译/对讲冒烟 | `scripts/smoke/run.js <hymt|vox> ui|translate|intercom`、`scripts/smoke/check_*.js` |
| 故障/冲突实测数据 | `docs/RUNTIME_TEST_MATRIX.md` |
| 选型/重评估条件 | `docs/ENGINE_SELECTION.md` |
| 实现/事件/目录结构 | `docs/ARCHITECTURE.md` |
| 版本历史与已知问题 | `docs/CHANGELOG.md`、`docs/FINAL_REPORT.md` |


## 局域网翻译服务（新增）

- **JVM 单测**：`ServerPromptTest`、`ServerLanguagesTest`、`VoxTextChunkerTest`、`GatewayCoreTest`（本机忙门控/排队超时/抢占/超时取消/队列上限/批量）、`MiniHttpServerTest`（JSON、请求体解析与 413、SSE、错误）。
- **真机冒烟**：`node scripts/smoke/run.js hymt server` / `vox server`：检查设置页卡片与地址/示例渲染；开启服务后校验 `/health`、`/v1/models` 免鉴权 200（78/33 种语言）与 `/models/{id}`、非流式与流式翻译、非法语言 400、超长 413、Vox style 400 与 chat 501、HyTrans chat 200、WebUI 静态页（无登录/鉴权）；HOME 切后台后仍可访问且前台服务存在；停止服务后端口拒绝连接；`run.js` 自动授予通知权限并做 `adb forward`。
- **息屏**：开启服务后按电源键息屏，3s/7s 后 `/health` 仍返回 200（Android 17 真机已验证）。
- **已真机验证（2026-12-25，骁龙 Lenovo TB710FU 与天玑 REDMI K80 Ultra / 25060RK16C）**：真实局域网访问（Wi-Fi 与 USB 共享地址均 200 且翻译成功）；同机双开 HyTrans 8080 与 VoxTrans 8081 并存、分别停止互不影响；服务改为免鉴权直连后两台设备 `hymt/vox server` 冒烟 4 组全部通过（`hymt server` 23/23、`vox server` 24/24：WebUI 无登录页直接可用、`/v1/models` 与 `/v1/translate` 无凭据 200、流式/chat/后台保持/停止拒连）；`hymt|vox translate` 本机翻译冒烟回归通过。
- **待手动补测**：本机翻译与 LAN 并发抢占真机场景（单测已覆盖逻辑）、端口占用与修改、空闲自动停止（30 分钟计时）、跨 App HTP 互斥时 LAN 返回 503。
