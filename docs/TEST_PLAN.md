# HyTrans / VoxTrans 完整测试方案（Test Plan）

> 适用版本：HyTrans **1.12.9**（versionCode 65） / VoxTrans **1.7.9**（versionCode 55）
> 更新日期：2026-12-26　｜　作者：**略懂的大龙猫**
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
| F-03 | 文本翻译 zh↔en（两 App） | 结果正确；流式输出；停止按钮可用；输出卡可切换「仅译文 / 原文对照」，关闭 App 重开不保留历史（旧 `hytrans.history.v1` 自动清除） |
| F-04 | 长文本/超长句 | 分段/流式正常；超长提示建议文档模式；无卡死 |
| F-05 | 文档翻译 txt/md/docx + 导出 | 分块翻译、进度更新、停止/继续有效；DOCX 仅译文/双语对照导出保留样式/表格/页眉页脚；长文档切后台继续翻译（通知显示段落进度）；导出文件可打开 |
| F-06 | 术语表/翻译风格（HyTrans） | 只在 HyTrans 可见；提示词生效 |
| F-07 | 离线飞行模式 | 除用户主动下载外所有功能正常；本机回环不受影响 |
| F-08 | 对照视图与清理旧历史 | 输入/清空同步清空对照区；旧历史 `localStorage` 键被清理且无历史入口 |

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
| O-08 | 悬浮翻译开关与底色选择（未就绪/首次开启/拒绝授权） | 悬浮翻译子页显示「悬浮翻译」卡片与「译文底色」浅色/深色 chips（默认浅色）；模型或 OCR 未就绪时提示；开启依次请求通知→悬浮窗→录屏授权，拒绝/取消后开关复位并显示错误；点击浅色/深色 chips 选中态立即切换，运行中已有译文同步换底色且不重新 OCR/翻译，App 重启后保持上次选择 |
| O-09 | 悬浮翻译单击/重译、小圆角统一底色与 P1–P6 自适应排版 | 悬浮球可拖动吸边；切到其他应用单击悬浮球，悬浮球短暂隐藏后出现骨架并逐块替换为原位译文（不遮挡触摸）；整屏所有译文块与骨架共用同一底色（浅色暖纸底或深色底，不再逐块深浅不一）且为 **5dp 小圆角面板**（圆角边缘平滑无硬边、无原文残留、无描边、常规字重、对齐跟随原文），文档段落按宽松行距合并、短末行与首行缩进处分段；字号按整屏加权基准协调，优先在原位核心区完整显示（可向上下左右空白扩展但不覆盖其他原文块/控件、面板互不重叠），短译文不拉伸、贴原文对齐；长译文在 5.5sp 以上用真实字宽二分最大可容纳字号；密集小框先在上下左右空白出现邻近气泡，仍放不下时省略号收尾且不再缩到极小字号截断；再次单击抓取当前屏幕重新翻译，新画面无文字/失败时清除上一屏旧译文 |
| O-10 | 悬浮翻译双击/长按设置与全文/停止/旋转 | 双击隐藏/显示译文并提示；无译文双击提示先单击翻译；**长按**悬浮球弹出原生圆角设置面板（半透明遮罩 +「浅色底 / 深色底」，当前项高亮 ✓；存在截断时显示「查看完整译文（N 处）」按钮，点击进入可滚动、文字可选中复制的全文对话框），点选底色后立即全局应用并提示，点击空白或返回键关闭，抓屏/旋转/销毁时全文框自动关闭，移动超过拖动阈值不会误触长按；旋转屏幕/分辨率变化清空旧译文并提示重新点击；关闭开关或通知栏「停止」后悬浮球、译文、通知消失，OCR 引擎恢复可释放 |
| O-11 | 悬浮翻译异常与密集降级提示 | 无文字页面提示且球状态 EMPTY；翻译失败清空译文并提示；翻译进行中再次单击会取消旧任务再重抓；存在未完整显示译文时完成提示显示「N 处未完整显示，长按悬浮球查看全文」，悬浮翻译子页状态文案同步显示并随全文面板/重译更新；VoxTrans 使用 33 语言且风格/术语表不生效 |
| O-12 | 悬浮翻译 RTL 与优先级碰撞 | 目标语言切到阿拉伯语/希伯来语/波斯语/乌尔都语翻译英文页面：译文按 RTL 段落方向渲染、标点/数字按双向算法排布、单行默认右对齐（原文贴左屏边且右侧大段留白除外）、居中标题仍居中；切回中文/英文恢复 LTR 左对齐；含居中标题/按钮/小标签的混合页面中高优先级标题、按钮先出现并占用空间，后续译文避让不重叠、不覆盖未翻译原文，界面无面板闪烁 |
| O-13 | 龙猫 H/V 图标（绿/蓝底色）与青绿 UI 回归 | 桌面图标底色 **HyTrans 绿色 / VoxTrans 蓝色**，前景均为龙猫气泡 + 字幕 H/V（HyTrans 薄荷青气泡 + 深绿描边，VoxTrans 银蓝气泡 + 深蓝描边）；顶栏品牌图、关于卡品牌行、favicon 与各自图标一致（VoxTrans 为 V 标记）；冷启动页为对应 flavor 的绿/蓝渐变 + 居中图标，状态栏/导航栏 `#0F172A`；通知栏常驻图标为单色龙猫 H/V（非系统通用图标）；浅/深色主题下顶栏青绿渐变、主按钮/选中态/开关/进度条为青绿（浅色 `#0F766E/#14B8A6`、深色 `#2DD4BF/#5EEAD4`），界面无靛蓝/银蓝主题残留；悬浮按钮为青绿圆角方形「译」按钮（内描边 + 高光，BUSY 外圈旋转弧，DONE/EMPTY/ERROR 右下角弹出 ✓/–/! 角标并在约 0.9 s 后回到 IDLE） |
| O-14 | UI 细节打磨（图标安全区 / 分段控件 / 首页引导条 / 悬浮按钮角标避让） | 桌面图标在圆形遮罩下前景与右下角 H/V 角标均不被裁切，48px 下仍能凭形状区分 HyTrans（圆角方形 H）与 VoxTrans（圆形 V）；浅色界面主按钮白字与弱文字在背景上清晰（对比度 ≥4.5:1）；HyTrans 为墨玉青（主色 #0B6B59 + 辅色 #16A085 + 暖纸底 #F4F6F2）、VoxTrans 为雾海蓝（低饱和钢蓝主色 #1E5F94 + 雾蓝辅色 #5C9BC8 + 中性雾瓷冷灰底 #F3F5F7，实心蓝只用于主操作/选中项与关键强调，避免大面积高饱和蓝疲劳），顶栏/副标题/关于卡/按钮/选中态/分段控件/开关全部跟随各自品牌色且与对应图标底色协调（浅/深色关键文字对比度均 ≥4.5:1，深色主题分别为深林绿底与中性深灰蓝底）；外观主题与悬浮译文底色为统一样式的分段控件，选中态一目了然；首页未导入模型包/模型未加载/引擎异常时出现引导条，点击滚动到设置页离线模型包卡或引擎卡，引擎就绪或加载中时隐藏；悬浮按钮出现 ✓/–/! 角标时「译」字微缩左移不重叠，IDLE/BUSY 恢复居中大号 |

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

- **JVM 单测**：新增 `LanGatewayTest`（`inferTargetLanguage`、`inferSourceLanguage`、`extractVoxUserPayload`、`LanConfig.keyMatches/normalizeBearer/maskKey`）；原有 `ServerPromptTest`、`ServerLanguagesTest`、`VoxTextChunkerTest`、`GatewayCoreTest`、`MiniHttpServerTest` 保持通过。
- **真机冒烟**：`node scripts/smoke/run.js hymt server` / `vox server`：检查设置页卡片与地址/示例渲染、`#lanApiKeyToggle/#lanKeyBox`；开启服务后校验 `/health`（含 `authRequired=false`）、`/openapi.json`、`/v1/models` 与 `/models/{id}`、非流式与流式翻译、非法语言 400（统一错误 `{code,type,message,retryable}`）、超长 413、Vox style 400、双版本 chat/completions 200（Vox 校验目标语言响应头 `x-translation-target` 与 system 包装推断 `en/zh-CN`）、WebUI 静态页（含可选鉴权/状态胶囊元素）；HOME 切后台、停止服务后拒连保持原断言；`run.js` 自动授予通知权限并做 `adb forward`。**2026-12-28 已在 Lenovo TB710FU（SM8650Q / Android 17）真机通过：`hymt server` 24/24、`vox server` 27/27**；同期附加真机测试验证双版本 API Key 全链路（生成/401/Bearer/X-API-Key/重新生成/关闭/设置页同步，20/20 通过）。
- **息屏**：开启服务后按电源键息屏，3s/7s 后 `/health` 仍返回 200（Android 17 真机已验证）。
- **已真机验证（2026-12-25，骁龙 Lenovo TB710FU 与天玑 REDMI K80 Ultra / 25060RK16C）**：真实局域网访问（Wi-Fi 与 USB 共享地址均 200 且翻译成功）；同机双开 HyTrans 8080 与 VoxTrans 8081 并存、分别停止互不影响；服务改为免鉴权直连后两台设备 `hymt/vox server` 冒烟 4 组全部通过（`hymt server` 23/23、`vox server` 24/24：WebUI 无登录页直接可用、`/v1/models` 与 `/v1/translate` 无凭据 200、流式/chat/后台保持/停止拒连）；`hymt|vox translate` 本机翻译冒烟回归通过。
- **待手动补测**：本机翻译与 LAN 并发抢占真机场景（单测已覆盖逻辑）、端口占用与修改、空闲自动停止（30 分钟计时）、跨 App HTP 互斥时 LAN 返回 503。

## 悬浮翻译（v1.11.0 / v1.6.0 新增；v1.11.2 / v1.6.2 文档式原位覆盖优化；v1.11.6 / v1.6.6 统一底色 + 深/浅色可选 + 长按设置 + 字号版式协调；v1.11.7 / v1.6.7 小圆角底色 + RTL 与语言敏感排版 + 优先级碰撞管理 + 密集降级附近气泡/可展开全文）

- **JVM 单测**：`FloatingTranslateLogicTest`（PrecompMath 往返/边界、ColorAdapt 亮/暗底/墨色/中灰/统一浅色板与深色板（固定底板、安全色域、对比度 ≥4.5）、OcrBlockGrouper CJK 无空格/西文空格与连字符断词/分段分栏/低置信过滤/行数上限/宽松行距合并/短句末行分段/首行缩进分段、OverlayLayout 槽位包含源框且在视口内/上下块间距/对齐推断含单行左对齐与居中标题、OverlayText 禁则/均衡折行/括号/不可断串）与 `FloatingTypography`（按权重中位数、整屏基准字号范围、单块目标 0.85~1.25 倍协调，`PREFERRED_MIN_SP=5.5` / `EMERGENCY_MIN_SP=4.5`）；新增 `AdaptiveLayoutTest` 15 项（`FloatingScript` RTL 语言代码与地区后缀、首个强方向字符判定、RTL 逗号/分号/问号/句号/千分号行首禁则；`priority`/`priorityOrder` 标题/按钮/正文/小标签与阅读顺序、空输入；`coreRegion` 无阻碍页边距、四向障碍 gap 避让、紧贴原块宽度不缩小；`anchorRegions` TOP/FULL/UP 顺序与去重；`nearbyRegions` 上下左右空白、避障、最大距离、无效输入；`alignForRtl` 单行右对齐/贴左保留/多行不变/居中不变/非 RTL 不变/空 src 安全）；双 flavor 各 96 项。`scripts/smoke/check_ui.js` 校验悬浮翻译卡片、`#floatBgChips` 底色 chips、`onFloatBgSelect`/`setFloatingTranslateBgTheme` 等函数存在；无头 Chrome 模拟 Android 桥校验浅/深色点击调用与选中态同步、三段切换与设置页顺序。
- **手工/真机用例**：见第 4.4 节 O-08 ~ O-12 与 `docs/ARCHITECTURE.md` 第 14 节第 10 项。**2026-12-28 已在 Lenovo TB710FU 真机验证 v1.12.0 悬浮翻译新排版主链路**：MediaProjection 单应用共享 VoxTrans 首页，OCR 20 块，`layoutMetrics` 为 `total=20, complete=20, truncated=0, nearby=0, readable=20, readableRate=1.0, minFontSp=9.5, avgFontSp=17.99, avgShrinkRatio=0.972, avgShiftPx=84.9`；切换页面后内容变化监测自动清除旧译文（`stale overlay cleared diff=0.2005`，状态 `hasTranslation=false/count=0`）。小圆角浅/深底色切换、RTL 目标语言、VoxTrans 悬浮翻译与更多应用场景仍待补测。

## 程序图标与 UI 协调（v1.11.8 / v1.6.8）

- **自动化检查**：`node --check`（`app.js`/`scripts/smoke/check_ui.js`）；`scripts/smoke/check_ui.js` 新增 `brandLogo`/`aboutLogo`/`aboutBrand`/`favicon` 断言；无头 Chrome 模拟 Android 桥（412×915）分别加载 HyTrans/VoxTrans，校验 `brand-mark-h/v.svg` 与关于卡/favicon 切换、图片加载成功、`--primary:#4F53D8`、无旧青绿主色，并截图检查浅色首页/设置顶部/关于卡、深色首页/关于卡；JVM 单测双 flavor 各 96 项、`lintHymtDebug lintVoxnexusDebug` 通过；APK 内确认两 SVG、通知栏 H/V `ic_stat_notify`、`launch_background` 已打包。
- **手工/真机用例**：见第 4.4 节 O-13 与 `docs/ARCHITECTURE.md` 第 14 节第 11 项。当前（2026-12-26）无 ADB 设备连接，真机冷启动、通知栏图标与深浅色 UI 待连接后补测。

## 悬浮按钮重设计、青绿配色回归与绿/蓝图标（v1.11.9 / v1.6.9）

- **自动化检查**：`node --check`（`app.js`/`ocr.js`/`scripts/smoke/check_ui.js`）；无头 Chrome 模拟 Android 桥（412×915）分别加载 HyTrans/VoxTrans：浅色 `--primary:#0F766E`、`--bg:#F1F5F8`、`theme-color:#0B172A`、顶栏 `rgb(17,94,89) → rgb(11,23,42)`、主按钮 `rgb(15,118,110) → rgb(13,148,136)`，深色 `--primary:#2DD4BF`、`--bg:#0B1220`；品牌图/关于卡/favicon 各自加载成功、无控制台错误；无头预览悬浮按钮 5 种状态（IDLE/BUSY/DONE/EMPTY/ERROR）在浅/深底均清晰可辨；JVM 单测双 flavor 各 96 项、`lintHymtDebug lintVoxnexusDebug` 通过；APK 内 `app.css` 含 `#0F766E` 且无 `#4F53D8`，`brand-mark-h.svg`/`brand-mark-v.svg` 分别为绿色底 `#1C6E5F` / 蓝色底 `#1E4FB8`，`aapt2 dump xmltree` 确认两 APK 的 `ic_launcher_background` 渐变（HH `#1C6E5F→#0E3A34→#071F1C`；Vox `#1E4FB8→#10295A→#07142B`）已按 flavor 区分。
- **手工/真机用例**：见第 4.4 节 O-13 与 `docs/ARCHITECTURE.md` 第 14 节第 11 项。当前（2026-12-26）无 ADB 设备连接，真机桌面图标底色、冷启动页与悬浮按钮状态反馈待连接后补测。
## UI 细节打磨与图标安全区（v1.11.10 / v1.6.10）

- **自动化检查**：`node --check`（`app.js` / `ocr.js` / `scripts/smoke/check_ui.js`）；无头 Chrome（模拟 Android 桥，双版本）校验：浅色 `--muted:#5B6B80`、主按钮渐变终点 `rgb(12,127,119)`（`#0C7F77`，白字对比度 4.86:1）、VoxTrans 顶栏径向蓝光 `rgb(30,58,138)` 与副标题 `rgb(191,219,254)`、Vox 关于卡蓝色品牌块、`.seg` / `.seg wide` 分段控件生效且译文底色选中同步、首页引导条在未导入（「尚未导入离线模型包 / 去导入 →」）/未加载（「模型尚未加载 / 加载本地模型后可开始翻译 / 去加载 →」）/异常（「推理引擎异常 / 去查看 →」）时显示并点击切到设置页滚动到对应卡片、引擎就绪与加载中隐藏且顶栏胶囊显示「本地引擎就绪」、360dp 窄屏无横向溢出且底部 6 个 dock 标签无截断、无 JS 错误；无头预览图确认新图标（前景 0.94 缩放 + HH 圆角方形 H / Vox 圆形 V 角标）在圆形遮罩与 48px 下不被裁切、悬浮按钮角标出现时「译」字微缩让位；JVM 单测双 flavor 各 96 项、`lintHymtDebug lintVoxnexusDebug` 通过；`scripts/build-and-sign.ps1` 通过；APK 内校验 `version.properties` 版本 1.11.10(52) / 1.6.10(42)、`app.css` 含 `#0C7F77`/`#5B6B80`/`.seg`/`.model-guide` 且两 APK 的 `ic_launcher_foreground.xml`/`ic_launcher_monochrome.xml` 为 0.94 缩放与对应 H/V 角标几何，`aapt2 dump badging` 版本正确，16 KB zipalign 与 apksigner 校验通过。
- **手工/真机用例**：见第 4.4 节 O-14 与 `docs/ARCHITECTURE.md` 第 14 节第 11 项。当前（2026-12-26）无 ADB 设备连接，真机桌面圆形/圆角遮罩图标、冷启动、首页引导条点击滚动与悬浮按钮角标让位待连接后补测。
## 程序界面配色全统一青绿（v1.11.11 / v1.6.11）

- **自动化检查**：无头 Chrome 模拟 Android 桥双版本校验 `UI CHECK OK`（VoxTrans 顶栏 `rgb(17,94,89)`、副标题 `rgb(167,243,208)`、关于卡品牌块含 `15,118,110`/`20,184,166` 且与 HyTrans 计算样式完全一致；深色 Vox 顶栏 `rgb(17,94,89)`、关于卡品牌块含 `45,212,191`；v1.11.10 的对比度、分段控件、引导条、360dp 无溢出等校验项保持通过）；`node --check`、`scripts/build-and-sign.ps1`、`verify-release.sh` 通过；APK 内 `app.css` 不再含 `#1E3A8A`/`#BFDBFE`/`30, 79, 184`/`74, 155, 255` 蓝色品牌面规则，`aapt2 dump badging` 确认 1.11.11(53) / 1.6.11(43)；JVM 单测双 flavor 各 96 项、`lintHymtDebug lintVoxnexusDebug` 通过。
- **手工/真机用例**：见第 4.4 节 O-14 与 `docs/ARCHITECTURE.md` 第 14 节第 11 项。当前（2026-12-26）无 ADB 设备连接，真机 VoxTrans 青绿顶栏/关于卡效果待连接后补测。

## VoxTrans 雾海蓝细节优化（v1.11.13 / v1.6.13）

> 适用版本：HyTrans **1.12.9**（versionCode 65） / VoxTrans **1.7.9**（versionCode 55）

- **目标**：HyTrans 墨玉青保持不变；VoxTrans 解决大面积高饱和钴蓝的视觉疲劳，并细化配色层次。
- **配色调整（仅 VoxTrans）**：
  - 浅色：页面底 `#F2F5FB → #F3F5F7`（中性雾瓷冷灰）、`--bg-soft #E4EBF8 → #E7ECF1`、`--card-2 #F5F8FE → #F7F9FB`、`--line #D9E3F3 → #DCE3EA`、`--muted #4E5F7E → #536479`、`--text #0E1A33 → #14202E`、`--switch-off #C6D4EA → #C7D0DA`、阴影改中性冷灰蓝 `rgba(18,36,56,.09/.06)`。
  - 强调色：`--primary #1F55D8 → #1E5F94`（低饱和钢蓝）、`--primary-2 #3E8BFF → #5C9BC8`（雾蓝）、`--primary-soft #E3ECFF → #E1EDF6`、`--primary-ink #16358F → #134263`、主按钮渐变 `#2A63E8→#1642B4` 改为 `#2C74A8→#1A4E7A`、顶栏径向 `#1E55CC→#0A2352→#071A3B` 改为 `#20527A→#102A42→#0A1C2C`、副标题 `#B9D4FF → #B6D6EB`、`--brand-bg #0A2352 → #0C2438`。
  - 深色：`--bg #061020 → #0A1118`、`--bg-soft #0A172C → #111A24`、`--card #0C1B33 → #141E29`、`--card-2 #122746 → #1A2735`、`--text #E8F1FF → #E8EEF4`、`--muted #8EA6CC → #93A5B7`、`--line #1C3358 → #253444`、`--primary #77ACFF → #6FB4E4`、`--primary-2 #A5C8FF → #9CCBEA`、`--primary-soft #0F2B58 → #12324A`、`--primary-ink #C2DBFF → #BFE0F5`、`--on-primary-solid #041226 → #06202F`、顶栏 `#1B4CC0→#081B42→#061430` 改为 `#1D4C72→#0F2639→#0A1A28`、`--switch-off #2A4166 → #2B3C4E`、`--nav-bg #0C1B33 → #141E29`。
  - 细节收敛：`.variant-voxnexus` 主按钮/芯片/分段/麦克风蓝色投影降一档；`.pack-import-card` 渐变改为 `rgba(var(--primary-2-rgb), .12)`；下拉箭头色 `#4E5F7E → #536479`。
  - 原生层：`src/voxnexus/res/values/colors.xml` 全量更新（`brand_topbar #0C2438`、`brand_accent #1E5F94`、`brand_bg_light #F3F5F7`、`brand_bg_dark #0A1118`、`brand_ball_* #B7D9F0/#5C9BC8/#1E5F94`、`brand_panel #F40F2335`、`brand_panel_option #173041`、`brand_panel_selected #1E5F94`、`brand_panel_accent #B7D9F0`、`brand_panel_divider #22405A`）；`app.js applyTheme()` 的 Vox `theme-color #0C2438`、WebView 底色 `#F3F5F7`/`#0A1118`。
- **验证**：对比度脚本核算全量 ≥4.5:1（浅色 muted/bg 5.54、白字/gradStart 5.04、白字/gradEnd 8.70、primary/soft 5.66、ink/soft 8.88、副标题/顶栏 5.42；深色 on-primary/primary 7.43、primary/card 7.47、muted/card 6.66、ink/soft 9.61）；无头 Chrome 校验 `UI CHECK OK`（HH 断言不变，Vox 新值断言全部通过，360dp 无溢出、无 JS 错误）；`voxnexus-light/dark/home/about/float/360` 与 `brand_v11113.png` 目检；`test`（双 flavor 各 96 项）、`lintHymtDebug`、`lintVoxnexusDebug`、`scripts/build-and-sign.ps1`、`scripts/verify-release.sh` 通过。
- **真机验收点**：VoxTrans 浅/深色首页与设置页整体观感克制、不再满屏高饱和蓝；状态栏/导航栏与顶栏同色；长按悬浮球设置面板与悬浮按钮为雾海蓝渐变；HyTrans 与 v1.11.12 视觉一致。

## v1.12.0 / v1.7.0 功能升级回归

- **JVM 自动化**：`test` 双 flavor 各 115 项全过——新增 `LanGatewayTest` 5 项（目标语言/源语言推断、防 `this/thanks` 误判、payload 提取、API Key 匹配/Bearer/掩码）、`DocxRewriterTest` 4 项（仅译文保样式/表格/页眉/加粗、双语去重编号、回退生成、未匹配保留原文）、`FloatingLayoutRegressionTest`（文档/表单/表格/列表 golden、类型字号下限、四向归属几何、指标 JSON 与门禁正反例、滚动检测/掩码）；`AdaptiveLayoutTest` 同步新字号断言。
- **无头 UI 自动化**：`ui_v11113_check.js`（更新为 1.12.0(56)/1.7.0(46)）双版本 `UI CHECK OK`：底部 5 个导航项、无 `#tab-history/#historyList` 与历史函数残留、`hytrans.history.v1` 已清理、`#outViewChips` 两选项与对照视图对齐渲染、`#docExportModeChips` 两选项 + `#btnDocExportDocx`、`#lanApiKeyToggle` + `#lanKeyBox`；原有双品牌色/布局/360dp 无溢出断言全部保持；截图输出至 `audit4\`。
- **JS 语法**：`node --check`（`app.js`、`ocr.js`、`serverweb/app.js`、`scripts/smoke/check_server.js`）通过。
- **真机验证结果（2026-12-28，Lenovo TB710FU / SM8650Q / Android 17）**：
  1. 已通过：双版本 APK 推送安装并核对 1.12.0(56) / 1.7.0(46)；`ui`/`translate`/`intercom`/`runtime`/`server` 冒烟双版本全部通过（Detail 见 `FINAL_REPORT.md` 与 `CHANGELOG.md` 同日条目）；附加 CDP/HTTP 验证：对照视图真实翻译、文档两段翻译、API Key 全链路 20/20。
  2. 已通过（悬浮翻译，HyTrans）：OCR 20 块，排版指标 `complete=20, truncated=0, nearby=0, readable=20, minFontSp=9.5, avgFontSp=17.99, avgShiftPx=84.9`；单应用录屏下切换页面后旧译文自动清除（`diff=0.2005`）。
  3. 待真机补测：DOCX 仅译文/双语对照导出（Word/WPS 打开核对样式/表格/页眉页脚/列表）与 20MB 大文件切后台通知进度；悬浮翻译深浅底色切换、RTL 目标语言与 VoxTrans 悬浮翻译；真实局域网跨设备访问 WebUI 移动端/自动重试与 429 压测；旧历史清理后升级安装不崩溃、设置保留。

## v1.12.1 / v1.7.1 悬浮翻译同级字号统一回归

- **JVM 自动化**：`test` 双 flavor 各 118 项通过——新增 `AdaptiveLayoutTest.typography_levelsShareSizeAndKeepHierarchy`（Kind→三级层级映射；基准 9.5~22sp 全范围标题>正文>辅助、上下限与边界值）、`AdaptiveLayoutTest.typography_peerConsensusAndFitFloorKeepSameLevelClose`（93% 轻微受限保持统一目标、25 分位触发整级共识、78% 绝对下限、无效输入维持、90% 收缩下限）；新增 `FloatingLayoutRegressionTest.metrics_peerSpreadPenalizesMixedSizesWithinSameLevel`（同级字号相近 `peerSpread<=0.12` 通过并写入 JSON；同级 18 vs 11.5 混排被门禁拦截）；更新 `FloatingTranslateLogicTest` 三级统一字号换算断言。
- **无头/静态检查**：`node --check`（app.js/ocr.js/serverweb/app.js/check_server.js）；`lintHymtDebug lintVoxnexusDebug`；无头 Chrome 双版本 `UI CHECK OK`（版本断言同步 1.12.1/1.7.1）。
- **真机验收点**：悬浮翻译整屏截图，检查同级标题/正文/按钮/标签视觉字号是否成组；`layoutMetrics` 中 `peerSpread ≤ 0.12`、`minFontSp` 不再出现同级单独掉到 9.5sp 的极端值（截断/附近气泡处会有省略号或角标标记）；同时确认完整率/截断率/附近率仍满足回归门禁。

## v1.12.2 / v1.7.2 保底字号截断判定回归

- 场景：覆盖区高度连同级收缩下限一行都容纳不下、保底字号（7.5sp~下限）可放下但低于同级收缩下限。
- 预期：`fitWithFallbackFloor` 的保底路径始终 `truncated=true`，不计入 `complete` / `peerSpread`；优先经 Pass 2 迁至附近气泡（保持同级完整字号 + 同号归属标记），无空间时省略号截断预览并长按看全文；正常字号路径不变。
- 真机（骁龙验证机，HyTrans 1.12.2，24 块）：`total=24, complete=24, truncated=0, nearby=3, readable=24, minFontSp=16.89, avgFontSp=19.87, avgTargetSp=20.06, avgShrinkRatio=0.990, peerSpread=0.100, avgShiftPx=114.0`，门禁全部通过；对照 1.12.1 同屏（23 块：`minFontSp=8.77, avgFontSp=19.47, peerSpread=0.553`），同级字号离散度 0.553 → 0.100。
- 自动化：`test` 双 flavor 各 118 项、`lintHymtDebug lintVoxnexusDebug`、`node --check`、无头 UI `UI CHECK OK`（版本断言 1.12.2/58、1.7.2/48）、`scripts/build-and-sign.ps1`、`scripts/verify-release.sh` 通过；天玑验证机 安装 VoxTrans 1.7.2(48) 成功，未测试。

## v1.12.3~v1.12.7 / v1.6.3~v1.7.7 原位覆盖重构与 OCR 去噪回归

- **静态/单测**：双 flavor 单测各 122 项通过（新增同基线碎片合并、SSID+频段徽标小框合并、图标噪声过滤、全部位移反例 `inPlaceRate=0` 门禁拦截；三级字号比例 `<1.30`）；`node --check` 通过；`scripts/build-and-sign.ps1` 通过。
- **真机（骁龙验证机，HyTrans 1.12.6；1.12.7 仅移除调试日志）**：
  - 系统设置页 29 块：`complete=29, truncated=0, nearby=0, inPlace=29, readable=29, completeRate=1.000, inPlaceRate=1.000, readableRate=1.000, minFontSp=18.68, avgFontSp=20.24, avgTargetSp=20.38, avgShrinkRatio=0.993, peerSpread=0.037`。
  - HyTrans 主页面 21 块：`complete=21, truncated=0, nearby=0, inPlace=21, inPlaceRate=1.000, peerSpread=0.046`。
  - 截图检查：无附近气泡、无归属角标/连线，状态栏与 WiFi/信息图标单字噪声不再生成面板，SSID 与频段徽标合并为整行面板，短标签 `Bluetooth`/`Wallpaper and Theme Style` 不再整词硬拆。
- **交付**：`HyTrans-1.12.7(63)` 已安装骁龙；`VoxTrans-1.7.7(53)` 已推送天玑安装，按要求不测试。
## v1.12.8 / v1.7.8 OCR 图标噪声、频段徽标与覆盖边界收口回归

- **静态/单测**：双 flavor 单测通过（新增 `grouper_mergesWideBandBadge` 覆盖徽标间距接近 0.9×行高的小框合并；扩展 `grouper_filtersIconNoise` 断言高置信单字母 `C`/`P` 被过滤且真实单字不被误伤）；`scripts/build-and-sign.ps1` 通过。
- **真机（天玑验证机，VoxTrans 1.7.8/54，系统设置首页）**：22 块，`complete=22, truncated=0, nearby=0, inPlace=22, readable=22, completeRate=1.000, inPlaceRate=1.000, readableRate=1.000, minFontSp=16.13, avgFontSp=17.82, avgTargetSp=17.86, avgShrinkRatio=0.997, peerSpread=0.037`；截图检查译文面板干净、无残影/位移气泡；残留头像图标误识为 `NU` 的小面板。
- **真机（骁龙验证机，HyTrans 1.12.8/64，系统设置页）**：26 块，`complete=26, truncated=0, nearby=0, inPlace=26, readable=26, inPlaceRate=1.000, readableRate=1.000, peerSpread=0.015, minFontSp=18.71`；WLAN 列表部分 SSID 行仍存在面板残影/边界显示问题，列为已知残留。
- **交付**：`HyTrans-1.12.8(64)`、`VoxTrans-1.7.8(54)` 已安装到对应设备并核对版本。

## v1.12.9 / v1.7.9 悬浮翻译 P0 全部与 P1-5/6/8 回归

- **静态/单测**：双 flavor 单测 132 项通过（新增 `coreRegion_boundedByColumnIgnoresOtherColumnObstacle`、`grouper_dropsLowConfidenceSingleHanIconBesideStrongText`、`needsTranslation_skipsLatinOnlyForEnglishTarget`）；`scripts/build-and-sign.ps1` 通过。
- **真机（骁龙验证机，HyTrans 1.12.9/65，横屏 3200×2000，系统 WLAN 设置页）**：`total=15, complete=15, truncated=0, nearby=0, inPlace=15, readable=15, completeRate=1.000, truncationRate=0.000, inPlaceRate=1.000, readableRate=1.000, minFontSp=18.71, avgFontSp=20.13, avgTargetSp=20.23, avgShrinkRatio=0.995, peerSpread=0.013, containerOverflow=0, sourceOverlap=0, midWordBreak=0, opaqueRate=1.000, ocrMs=1722, translateMs=3833, layoutMs=62, totalMs=5617`。
- **截图与交互检查**：同级字号相近（`View/Enabled/Closed` 与正文同级）、面板不透明无原文重影、SSID/型号行保持原始像素不臆改；触摸穿透正常（WLAN 列表在悬浮译文下可响应变化）。
- **交付**：`HyTrans-1.12.9(65)` 已安装骁龙验证；`VoxTrans-1.7.9(55)` 已推送天玑安装并核对版本（按要求不测试）。