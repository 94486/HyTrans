# 最终方案与真机验收报告（定版）

> 定版日期：2026-12-28　｜　作者：**略懂的大龙猫**
> 结论：主应用 **HyTrans 1.12.9**、备选 **VoxTrans 1.7.9**；语音识别默认 **SenseVoice-Small**（中/英/日/韩/粤），可选 **Parakeet TDT 0.6B v3 Q4_K_M** 外语引擎（25 种欧洲语言，自动路由）；**离线模型包策略（APK 轻量不含模型，每个 App 导入一个 FullPack 一次安装全部模型；HyTrans-FullPack / VoxTrans-FullPack）**；**VoxTrans 1.4.x 新增可选 Parakeet QNN（骁龙 HTP v75，CPU 自动兜底），HyTrans 保持原方案不启用 QNN**；**OCR 图片翻译模式（PP-OCRv6 small，RapidOCRLite CPU）** 结果可保存 TXT/MD/DOCX；**悬浮翻译**持续迭代（1.11.0 新增、1.11.1 修复采样越界、1.11.2 文档式原位覆盖、1.11.4 独立子页、1.11.6 统一底色 + 浅/深色 + 长按设置、1.11.7 小圆角 + RTL/优先级碰撞/附近气泡、1.11.9 悬浮按钮重设计、1.11.10 图标安全区与对比度修正、1.11.12 双品牌独立色、1.11.13 Vox 收敛为低饱和雾海蓝，**1.12.0 落地悬浮翻译六项 + 排版质量回归集：语义分类与可读字号下限、归属连线/角标、两次规划替代逐块贪心、两阶段流水线、滚动失效检测；并移除翻译历史、新增原文/译文对照、增强 txt/md/docx（DOCX 样式/表格/页眉页脚保留、双语/仅译文导出、大文件前台任务）、局域网可选 API Key、VoxTrans `/v1/chat/completions` 翻译包装、统一 SSE/错误码与 WebUI 重写，**1.12.1 起悬浮翻译改为三级统一字号 + 同级字号共识与 90% 收缩下限（标题 1.22× / 正文 1.0× / 辅助 0.86×，同级字号相对差 peerSpread ≤ 0.12），解决同层级文字大小参差；1.12.2 修复保底字号绕过同级收缩下限被计为完整展示的问题，真机 peerSpread 0.553 → 0.100；1.12.3~1.12.7 改为原位优先覆盖（移除附近气泡/角标位移路径），三级字号比例收敛为 1.10/1.00/0.92，真机 inPlaceRate=1.000、nearby=0；1.12.8 补齐单字母图标噪声过滤、频段徽标放宽合并与 OCR 框外扩边界**）；**设置页卡片顺序（1.11.5 起）：局域网翻译服务置顶、外观第二，后接离线模型包/模型/语音识别/OCR 模型/推理引擎/关于**；**双品牌视觉（1.11.12 起）：HyTrans 墨玉青（图标绿底 + 圆角方形 H 角标 + 界面 #0B6B59/#16A085），VoxTrans 雾海蓝（图标蓝底 + 圆形 V 角标 + 界面 #1E5F94/#5C9BC8，1.11.13 起低饱和防蓝疲劳），图标底色—界面主色—原生组件同品牌一致**；Qwen3-ASR 经实测后放弃；SenseVoice QNN、RapidOCRLite Vulkan 暂不落地。

## 1. 定版产物

| 应用 | 包名 | 版本 | 模型 | APK | SHA-256 |
|---|---|---|---|---|---|
| **HyTrans 离线翻译** | `com.hytrans.app` | 1.12.9 (versionCode 65) | 轻量 APK（无模型）；导入 `HyTrans-FullPack-1.0.0.zip`（Hy-MT3 + SenseVoice + OCR + Parakeet CPU） | `dist/HyTrans-1.12.8-debug.apk` | `9e4b8aacbb7f99bd37b70cef801ca54e7b0ab701c0d254eeaa9dad93ec64fccb` |
| **VoxTrans 离线翻译** | `com.hytrans.vox` | 1.7.9 (versionCode 55) | 轻量 APK（含 QNN 运行库，无模型）；导入 `VoxTrans-FullPack-1.0.0.zip`（VoxNexus + SenseVoice + OCR + Parakeet CPU + Parakeet QNN 条件文件） | `dist/VoxTrans-1.7.8-debug.apk` | `a44478f1e8e9878414d147ce021473f993863db785db9700ac99d557c40bafb2` |

- 两个 APK 均已通过 `zipalign -c -P 16 4` 校验，并使用同一 `keystore/debug.keystore` 调试签名，可同时安装在同一台设备。
- 2026-12-26：悬浮翻译版本（HyTrans 1.11.0 / VoxTrans 1.6.0）新增功能，随后 1.11.1 / 1.6.1 修复 `sampleBackground` 采样坐标数组越界（24 容量写 40 点导致 `悬浮翻译失败：length=24; index=24`）；随后 1.11.2 / 1.6.2 将悬浮翻译渲染与段落分组改为文档/阅读式原位覆盖（参考 PlayTranslate），1.11.3 / 1.6.3 换用龙猫气泡 + 右下角字幕 H/V 自适应图标，1.11.4 / 1.6.4 把悬浮翻译入口提升为与「图片 OCR」平级的独立子页（三段切换 + 共享语言卡），1.11.5 / 1.6.5 将设置页「局域网翻译服务」置顶、「外观」放第二，1.11.6 / 1.6.6 悬浮翻译统一底色并支持浅/深色切换、长按悬浮球打开设置、字号按整屏基准协调并适配覆盖区域，1.11.7 / 1.6.7 将悬浮译文底色改为 5dp 小圆角并落地 RTL/语言敏感排版、优先级碰撞管理（实际面板尺寸避让）、密集降级（附近气泡 + 省略号标记可展开全文），1.11.8 / 1.6.8 将启动器龙猫 H/V 图标同步到程序内顶栏/关于卡、冷启动页与通知栏单色图标，并把前端/悬浮层/窗口配色统一到深靛蓝 + 银蓝体系，1.11.9 / 1.6.9 将程序配色回归青绿、悬浮按钮重设计为青绿圆角方形「译」按钮（外圈旋转弧 + 右下角 ✓/–/! 状态角标），并将图标底色改为 HyTrans 绿色 / VoxTrans 蓝色、同步协调前景气泡/描边与冷启动渐变，1.11.10 / 1.6.10 围绕 UI 综合评审落地图标安全区与角标放大（HH 圆角方形 H / Vox 圆形 V）、浅色弱文字与主按钮对比度修正（`--muted:#5B6B80`、主按钮渐变终点 `#0C7F77`）、VoxTrans 蓝色品牌面、外观/译文底色统一 `.seg` 分段控件、首页模型引导条与悬浮按钮角标出现时「译」字微缩让位，1.11.11 / 1.6.11 移除 VoxTrans 蓝色品牌面，两个版本的程序界面配色完全统一为青绿色系；随后 1.11.12 / 1.6.12 升级为双品牌独立色，HyTrans 墨玉青（主色 `#0B6B59`）、VoxTrans 钴蓝（主色 `#1F55D8`），界面配色与图标底色一一对应（详见 4.32）；随后 1.11.13 / 1.6.13 仅细化 VoxTrans 蓝色：高饱和钴蓝收敛为低饱和雾海蓝（浅底转中性雾瓷冷灰 #F3F5F7、深底 #0A1118、主色 #1E5F94、实心蓝只留主操作与选中项，详见 4.33），HyTrans 墨玉青保持不变；`test`（双 flavor 各 96 项）、`lint`、`scripts/build-and-sign.ps1` 通过；真机悬浮翻译交互与新版 UI 待设备连接后按 `docs/ARCHITECTURE.md` 第 14 节第 10、11 项验收。
- 真机验收记录基于上一验收版本 1.9.14 / 1.4.10（骁龙验证机已安装：`com.hytrans.app` 1.9.14、`com.hytrans.vox` 1.4.10；两个 App 均已通过「导入模型包」分别导入对应 FullPack（HyTrans 2.11 GB / VoxTrans 1.74 GB）：逐文件 SHA-256 校验通过，导入后模型/ASR/OCR/引擎就绪并完成翻译冒烟（VoxTrans 0.52–0.86s；HyTrans 0.29s / 37.9 tok/s）；完整模型包已放在设备 `/sdcard/Download/HyTrans-Packs/`。`dist/` 上一版本 APK 已推送到 `/sdcard/Download/`。v1.9.15 / v1.4.11 为标签页合并与模型包入口 UI 调整版本；v1.9.16 / v1.4.12 为 MITNC-1.0 许可证与“开源大模型辅助生成”说明更新版本；两者均通过构建、页面级/发布校验，本次未连接真机复测。
- 天玑验证机（REDMI K80 Ultra / MT6991 / Android 17）已同步安装最终版本与两个 FullPack 并完成验收：VoxTrans 导入 VoxTrans-FullPack 成功且 QNN 4 文件按设备约束自动跳过（`skipped=4`，内部 `files/parakeet_qnn/` 为空），`qnnSupported=false`、QNN 行隐藏、推理走 CPU，翻译冒烟通过（0.75s / 46 字）；HyTrans 导入 HyTrans-FullPack 成功，`engineBinary=true`、Hexagon 不可用回退 KleidiAI CPU，翻译冒烟通过（0.53s / 27.4 tok/s）；两版本 `ui|translate` 通过。
- 验证设备：
  - **骁龙**：Lenovo TB710FU（SM8650Q / 骁龙 8 Gen 3 / Adreno 750 / Hexagon v75 / Android 16）
  - **天玑**：REDMI K80 Ultra（MT6991 / 天玑 9400+ / Android 17）

## 2. 最优方案

> 阶段开发逻辑与核心数据总览见 [DEVELOPMENT_LOGIC.md](DEVELOPMENT_LOGIC.md)；各模型/引擎的选型理由、落选对比、硬件分工、验证规范与后续提升路线见 [ENGINE_SELECTION.md](ENGINE_SELECTION.md)。

### 2.1 主应用 HyTrans 1.12.9（功能完整，保持原方案）
- **翻译模型**：Hy-MT3-1.8B Q4_K_M（1286 MB），78 种目标语言、翻译风格、术语表、历史记录、文档翻译、对讲模式。
- **加速策略（默认「最优模式」自动选择，可手动切换，失败自动回退 CPU）**：
  - 骁龙 8 Gen 3：**Hexagon NPU**（llama.cpp 官方 b13368 Snapdragon 构建，`-ngl 99 --device HTP0`）。实测 prefill 1083.6 t/s、decode 36.3 t/s（CPU 为 115.8 / 28.3）；App 内端到端 35.7–36.5 tok/s。
  - 天玑 9400+：**CPU KleidiAI armv9.2 变体**（llama.cpp b13368 + KleidiAI v1.32.0，7 个 CPU 变体运行时自动打分选择）。实测 prefill 78–97 t/s、decode 20–22 t/s；App 内端到端 21.2–22.4 tok/s。
  - 线程固定 4、上下文 2048、生成参数（Temperature 0.7 / Top-p 0.6 / Top-k 20 / 重复惩罚 1.05 / 最大输出 2048）由 `EngineCapabilities.tuned` 自动下发，设置页只读展示。
  - **已移除/否决**：Vulkan（天玑更慢、骁龙驱动失败）、Adreno OpenCL（输出乱码且更慢）、MediaTek NPU（无通用 GGUF 路径）、Legacy GenieX/QAIRT 骨架。
- **语音识别**：默认 SenseVoice-Small int8（228 MB，中/英/日/韩/粤），sherpa-onnx 2.0.2，4 线程；新增可选 Parakeet TDT 0.6B v3 Q4_K_M（463 MB，25 种欧洲语言），按源语言自动路由（中/英/日/韩/粤用 SenseVoice，其他欧洲语言用 Parakeet）；两个引擎按需懒加载并保留已加载实例，避免混合语言对讲反复重载。
- **OCR 图片翻译（v1.9.0 新增）**：PP-OCRv6 small（det 9.9 MB + rec 21.2 MB + dict 75 KB + 可选 cls 0.6 MB，约 31 MB）通过 RapidOCRLite v5.0.0a18（纯 C++20，无 ONNX Runtime/OpenCV，Apache-2.0）运行在 CPU（2–4 线程）；新增「文档/OCR」页内的图片 OCR 分段（v1.9.15 起与文档页合并）与设置页 OCR 模型卡：相册选图或直接拍照识别（v1.9.2，临时照片识别后自动清理）→可编辑原文→自动流式翻译→可保存 TXT / MD / DOCX（有效 OOXML ZIP，含标题/原文/译文），历史记录标记 `OCR`，支持复制/TTS 朗读；修复未选图时预览区破图占位 bug（`.ocr-preview-wrap[hidden]`）并补充空结果提示；进入 OCR 页不自动卸载 SenseVoice/Parakeet（保留已加载 ASR 模型），离开 OCR 页卸载 OCR 引擎，翻译模型保持加载；`releaseAsrEngines` 保留为手动释放接口。
- **可选模型**：`resources/models/Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf` 作为无限制版候选，可按需导入；默认仍推荐 Hy-MT3。
- **模型包**：APK 不内置模型；导入 `HyTrans-FullPack-1.0.0.zip` 一次安装 Hy-MT3+SenseVoice+OCR+Parakeet CPU；单文件导入/下载仍保留作备用。
- **QNN 策略**：HyTrans 不启用 QNN：设置页 QNN 行保持隐藏（`parakeetQnnSupported=false`，原因「仅 VoxTrans 支持 QNN 加速」），Parakeet 继续使用 CPU transcribe.cpp，翻译继续使用 Hexagon NPU / KleidiAI CPU 原方案。

### 2.2 备选应用 VoxTrans 1.7.9（轻量快速 + 模型包 + 可选 QNN ASR）
- **翻译模型**：VoxNexus-MT-0.6B Q4_0（346 MB，T5Gemma2，33 语言）。
- **引擎**：VoxNexus MT v0.1.3 官方 arm64 引擎，CPU 常驻 CLI worker 池（按语言对缓存，最多 4 个）。
- **UI 差异**：品牌/包名/模型目录独立；隐藏术语表、翻译风格、加速后端、生成参数等不支持的 UI；语言限定 33 种（`zh-CN→zh-Hans`、`zh-TW→zh-Hant`、`tl→fil`）。
- **OCR**：与 HyTrans 相同的 PP-OCRv6 small OCR 页（33 种语言、无自动识别源语言、支持相册选图/拍照、TXT/MD/DOCX 导出，OCR 页保留已加载 ASR 模型）。
- **模型包**：APK 不内置模型；导入 `VoxTrans-FullPack-1.0.0.zip` 一次安装 VoxNexus+SenseVoice+OCR+Parakeet CPU+Parakeet QNN（QNN 按设备约束条件安装，不支持设备自动跳过）。
- **Parakeet QNN（v1.4.x 新增，可选）**：在骁龙 SM8650/SM8635/SM7675（HTP v75）上可导入 sherpa-onnx QNN 模型（`libencoder.so`/`libdecoder.so`/`libjoiner.so`/`tokens.txt`，导入到内部 `files/parakeet_qnn/`），通过 sherpa-onnx 2.0.2 `provider="qnn"` + `htpPerfMode=true` 在 Hexagon NPU 上运行 Parakeet；加载/识别失败或非 HTP v75 平台自动使用 CPU GGUF。VoxTrans 翻译固定 CPU，不与 QNN 争用 HTP。QNN 运行库增加约 86 MiB；轻量 APK（不含模型）约 135 MiB。
- **限制**：不支持术语表/翻译风格，仅 33 种语言；许可为 VoxNexus MT Community License 1.0 + Gemma Terms（商业化需注册并署名，年营收 > 100 万美元需企业许可，详见 `resources/licenses/voxnexus-mt/`）；**开源鸣谢弹窗（设置 → 关于 →「开源鸣谢」，仅 VoxTrans 显示该条目）内展示 “Powered by VoxNexus” 署名及许可名称（许可全文不随 APK 打包；合规映射与分发职责见 `THIRD_PARTY_NOTICES.md`）**；QNN 运行库受 Qualcomm 许可约束（见 `resources/licenses/qnn/`），模型 + context 约 1.2 GB 内部存储。
- 与 HyTrans 功能差异：翻译引擎没有 Hexagon NPU 加速，但 0.6B 模型在 CPU 上已经很快；ASR 在骁龙 HTP v75 上可选 QNN 加速（HyTrans 不启用）。

## 3. 翻译速度实测：HyTrans vs VoxTrans

测试口径：同一组文本通过 WebView 内 `translateText` 调用，含引擎请求/进程 IPC/超长句切分；模型已预热，不含首次加载。时间单位为毫秒。

| 设备 / 文本 | HyTrans（Hy-MT3） | VoxTrans（VoxNexus） | VoxTrans 快 |
|---|---:|---:|---:|
| **骁龙 8 Gen 3**（HyTrans 用 Hexagon NPU） | | | |
| 中→英 15 字 | 330 ms | 127 ms | 2.6× |
| 中→英 22 字 | 496 ms | 124 ms | 4.0× |
| 中→英 67 字 | 1057 ms | 316 ms | 3.3× |
| 英→中 55 字符 | 298 ms | 111 ms | 2.7× |
| 英→中 186 字符 | 738 ms | 259 ms | 2.9× |
| **天玑 9400+**（HyTrans 用 KleidiAI CPU） | | | |
| 中→英 15 字 | 529 ms | 126 ms | 4.2× |
| 中→英 22 字 | 801 ms | 169 ms | 4.7× |
| 中→英 67 字 | 2050 ms | 420 ms | 4.9× |
| 英→中 55 字符 | 561 ms | 143 ms | 3.9× |
| 英→中 186 字符 | 1450 ms | 400 ms | 3.6× |

结论：
- VoxTrans 端到端速度约为 HyTrans 的 **3 倍（骁龙）/ 4.3 倍（天玑）**，模型体积约为 HyTrans 的 27%。
- 两者测试句译文语义均正确；HyTrans 语言/风格/术语表覆盖更完整，VoxTrans 适合作为纯翻译轻量备选。
- 内部分码速度：HyTrans 约 36 tok/s（骁龙 NPU）/ 22 tok/s（天玑 CPU）；VoxNexus 约 180–195 tok/s（骁龙）/ 107–111 tok/s（天玑）。

## 4. 语音识别实测与最终取舍

### 4.1 最终结论：保留 SenseVoice-Small，放弃 Qwen3-ASR
- Qwen3-ASR 0.6B 的两个方案均评估过：
  - **llama.cpp**：官方 `ggml-org/Qwen3-ASR-0.6B-GGUF` 仅提供 Q8_0/BF16 主模型 + Q8 mmproj，无官方 Q4；第三方 Q4 使用自定义 `qwen3-asr` 架构，llama.cpp 不兼容；实测 Q4 为 Q8 二次量化（484 MB + 214 MB mmproj = 699 MB）。Q4 并不比 Q8 更快（瓶颈在音频编码器）。
  - **sherpa-onnx**：官方 `sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25` 约 985 MB（`conv_frontend` 42 MB + `encoder.int8` 174 MB + `decoder.int8` 721 MB + tokenizer），体积比 llama.cpp Q4 大、比 Q8 略小；当前 App 的 sherpa JNI/Kotlin API 已含 Qwen3 配置，但真机验证成本与模型体积/内存开销不划算。
- 真机速度对比（同一批 16 kHz 单声道音频，CPU 4 线程，热态）：

| 设备 / 音频 | SenseVoice-Small | Qwen3-ASR Q8_0 | Qwen3-ASR Q4_K_M |
|---|---:|---:|---:|
| 骁龙：4 s 中文 | 0.09–0.10 s | 1.07 s | 0.97 s（冷启首请求 10.27 s） |
| 骁龙：17 s 中文 | 0.35–0.38 s | 3.79 s | 3.59 s |
| 骁龙：22 s 中文 | 0.51–0.69 s | 4.27 s | 4.59 s |
| 天玑：4 s 中文 | 0.119 s | 2.29 s | 2.23 s |
| 天玑：17 s 中文 | 0.42–0.45 s | 6.63 s | 7.34 s |
| 天玑：22 s 中文 | 0.57–0.59 s | 8.26 s | 9.11 s |
| 天玑：10.5 s 英文 | 0.24 s | — | 4.44 s |

- **速度差**：SenseVoice 比 Qwen3-ASR 快约 **10–18 倍**；RTF 上 SenseVoice ≈ 0.02–0.03，Qwen3-ASR ≈ 0.20–0.57。
- **准确度**：干净中英文样本两者均正确；Qwen3-ASR 的优势是 30 语言 + 22 中文方言、歌词/说唱，但需要接受 699–985 MB 模型、1.4–1.8 GB 运行时 RSS 与数秒级等待；对当前翻译 App 的核心场景（语音输入/对讲）收益不足，因此**放弃接入**。

### 4.2 可选外语引擎：Parakeet TDT 0.6B v3 Q4_K_M（v1.7.0 新增）
- 接入方式：transcribe.cpp v0.6.0 + Android NDK r29 静态编译 `libparakeet_jni.so`（约 3.2 MB，CPU 后端，无 Vulkan/CUDA/Metal/OpenMP），通过 JNI 直接接收 16kHz 单声道 float PCM，无临时 WAV/HTTP/子进程开销；模型为 485,425,504 字节 CC-BY-4.0。
- 实测（骁龙 8 Gen 3，CPU 4 线程，JNI；测试音频来自模型仓库 test_wavs）：
  - 模型加载：0.16–0.33 秒。
  - 德语（2.75s 音频）：601ms/460ms（RTF ≈ 0.17–0.22），文本正确；
  - 英语（3.85s）：628ms/612ms（RTF ≈ 0.16），文本正确；
  - 西班牙语（5.33s）：875ms/850ms（RTF ≈ 0.16），出现 1 处多词（“hacer quién por tu país”）；
  - 法语（4.97s）：824ms/816ms（RTF ≈ 0.16），文本正确。
  - 进程 RSS 约 1.13 GB（含 WebView 与翻译引擎）；相比 SenseVoice 仍较慢（RTF 0.16–0.22 vs 0.02–0.03），但显著快于 Qwen3-ASR（RTF 0.20–0.57，且无法覆盖欧洲多语种）。
- 路由与 UI：设置页「外语语音识别」可下载/导入 Parakeet 模型；引擎 chips 为自动 / SenseVoice / Parakeet（欧洲语言）；自动模式下中文/英语/日韩粤走 SenseVoice，其余 Parakeet 支持的欧洲语言走 Parakeet；Parakeet 不支持的语言自动回退 SenseVoice。
- 天玑 9400+ 实测（初版 CPU 4 线程，JNI）：加载 0.26–0.67s；德语 948/639ms、英语 824/807ms、西语 1117/1098ms、法语 1045/1031ms（热态 RTF ≈ 0.21–0.23），输出与骁龙一致（含西语同 1 处多词）；进程 RSS 约 1.15 GB。
- **v1.8.0 优化后实测**：重新用 ARMv8.2 `dotprod+i8mm+fp16` 编译（ARMv8-A 基线库保留兜底），并按平台动态选线程（骁龙 4 / 天玑 6；实测骁龙 6/8 线程更慢，天玑 6 线程比 4 线程快约 20–30%）。
  - 骁龙 4 线程热态：德 448ms、英 476ms、西 754ms、法约 0.62–0.75s（RTF ≈ 0.12–0.17），比初版快约 15–25%。
  - 天玑 6 线程热态：德 430ms、英 513ms、西 769ms、法 645ms（RTF ≈ 0.13–0.16），比初版快约 30–40%。
- **长语音体验（v1.8.0 起，v1.8.1 扩展到双引擎）**：SenseVoice-Small 与 Parakeet 均在录音期间按 5s+0.6s 静音或最长 10s 硬切分段，后台 worker 边录边识别并通过 `asrPartial` 实时在语音浮层/对讲面板显示已转写内容；停止后只补算尾段并合并（按 CJK/拉丁字符智能拼接空格）。RTF 总量不变但显著降低停止后的等待；SenseVoice 短句仍保持单次整句识别。
- 天玑两台 App 均已同步模型并验证 UI 路由：HyTrans 与 VoxTrans 的 SenseVoice/Parakeet 状态均为「已就绪」，自动路由 zh/en/ja → SenseVoice、fr/de → Parakeet。

### 4.3 OCR 图片翻译实测（v1.9.0，骁龙 8 Gen 3）
- 测试图：1000×560 PNG，6 行中英混排（“OCR Translation Test / Hello world… / 离线翻译功能测试 / 人工智能正在改变世界 / Please translate… / 第二行中文识别内容”）。
- 识别：HyTrans 与 VoxTrans 均输出 6 行，平均置信度 100%，OCR 耗时约 0.5s（首次含引擎加载约 1–3s；最长边 1600 自适应，4 线程以内）。
- 自动翻译：HyTrans（Hexagon NPU）1.18s（37.4 tok/s）；VoxTrans（CPU 0.6B）1.0s（按字统计）；源语言 `auto` 正确识别为中文并译为英文，历史写入 `mode:'ocr'`。
- 模式隔离：v1.9.1 调整后进入 OCR 页不再卸载 ASR（已加载的 SenseVoice/Parakeet 保持 `loaded=true`）；离开 OCR 页后 `getOcrStatus().loaded=false`，翻译引擎保持 ready。
- 导出：TXT（原文+译文）、MD（`# OCR 翻译` / `## 原文` / `## 译文`）、DOCX（`unzip -t` 通过，`[Content_Types].xml`、`_rels/.rels`、`word/document.xml` 可解析，原文与译文段落齐全；字数 1,325 字节）。
- 编辑后重新翻译：将原文改为「今天天气很好，我们去公园散步吧。」后点击翻译，HyTrans 0.6s 输出正确英文，历史记录新增 OCR 条目。
- 拍照与初始界面（v1.9.2）：修复前未选图时可见破图占位条，修复后 `#ocrPreviewWrap` 为 `display:none`、页面仅显示语言卡与选图/拍照卡；点击「拍照」成功调起系统相机（ZUI Camera），拍照确认后返回 App 完成 OCR（约 0.3s）并显示预览，临时 MediaStore 照片已删除（`content query` 无 `OCR_%` 记录、`Pictures/HyTrans` 为空）；取消拍照后 `ocrPicking=false`、进度隐藏、按钮恢复可用；空识别结果隐藏原文/译文卡并提示重试。

### 4.4 工程化与维护改进（v1.9.3）
- **版本单源**：新增 `version.properties`，Gradle、`build-and-sign.sh|ps1`、`verify-release.sh` 统一读取；关于页版本改由 `getDeviceInfo().versionName` 注入，移除 HTML/JS 硬编码版本；新增 `scripts/bump-version.sh`。
- **测试与 CI**：新增 JVM 单测 `AsrRoutingTest` / `OcrDocxWriterTest` / `AppLoggerTest`（`./gradlew test` 全部通过，HyTrans/VoxTrans 两个 flavor 均执行）；新增 `scripts/ci.sh`、`docs/github-actions-ci.yml`（GitHub Actions 模板：JS 语法 + test + lint + 双 flavor 构建）；新增 `scripts/smoke/run.js` 自动完成 `adb forward` 与 DevTools URL 解析，真机冒烟 `hymt ui|translate`、`vox ui` 均通过。
- **模块拆分**：Java 新增 `AsrRouting`（纯路由逻辑）、`OcrDocxWriter`（DOCX 生成）、`AppLogger`（轮转/崩溃日志）；前端 OCR 逻辑拆分为 `ocr.js`，`app.js` 行数由约 2908 降至约 2749；一次性 IO/下载/导入/OCR 任务统一到 `hytrans-io` 线程池并在销毁时关闭。
- **配置单一来源**：ASR 语言/路由移至 `assets/asr_routes.txt`，`AsrController` 读取并由 Bridge `getAsrRoutingConfig()` 注入 JS，消除 Java/JS 路由漂移。
- **边界加固**：历史记录新增单条/总量裁剪与 `QuotaExceededError` 降级；OCR/SenseVoice/Parakeet 模型下载与导入增加 SHA-256 校验；拍照临时照片启动时清理 24h 前残留；全局 `[hidden]{display:none!important}` 防止占位元素外露；全局崩溃日志 `files/crash.log` 纳入诊断信息。
- **安全/发布**：Manifest 改用 `network_security_config.xml`（仅 127.0.0.1/localhost 允许明文，移除全局 usesCleartextTraffic）；WebView 关闭 content 访问与 file-from-file；`release` buildType 启用 R8/资源压缩并支持环境变量注入正式签名（`assembleHymtRelease` 已验证可构建）。
- **构建可复现**：`build-ppocr-jni.sh` 固定 RapidOCRLite 提交 `3ee105a`；`build-and-sign.ps1` 补齐 JS 语法检查、SHA-256 输出与 `VERIFY_DOCS=1` 校验，与 bash 脚本行为对齐。
- **真机回归（骁龙 8 Gen 3）**：HyTrans 1.9.3 / VoxTrans 1.3.3 安装后页面加载正常（`ocr.js` 拆分、`asr_routes.txt` 动态配置生效，zh/en→SenseVoice、fr→Parakeet）；收紧网络配置后 HyTrans 翻译正常（0.4s / 34.4 tok/s），说明本机 127.0.0.1 回环未被拦截。

### 4.5 VoxTrans Parakeet QNN 落地与真机验证（v1.4.0，骁龙 8 Gen 3）
- **实现**：新增 `ParakeetQnnEngine.kt`（sherpa-onnx 2.0.2 QNN 预编译 JNI + `OfflineTransducerModelConfig`/`QnnConfig`，`provider=qnn`、`model_type=nemo_transducer`、`htpPerfMode=true`，>10s 音频按 10s 分块）；`ModelStore` 增加内部目录 `files/parakeet_qnn/`、ELF/大小校验、context 检测与支持判断（仅 voxnexus + Qualcomm SM8650/SM8635/SM7675 + 5 个 QNN 库存在）；`AsrController` 增加 QNN 优先加载、失败一次性回退 CPU、`onNotice` 提示与 `backend` 状态；`MainActivity` 新增 `importParakeetQnnModel()/deleteParakeetQnnModel()` 与 `getParakeetStatus()` QNN 字段，`asrResult` 携带 `backend`；前端设置页新增 QNN 行（导入/二次确认删除/状态/首次加载提示）并联动路由徽章、性能行与对讲标签。
- **性能（独占 HTP）**：热态 QNN 约 250 ms/10s 音频（RTF ≈ 0.025–0.039），CPU 约 0.13–0.15，提升约 3.5–4.3×；`0.wav`/`2.wav` 转写与 CPU 逐字一致；首次 context 生成约 12–28 秒，缓存后加载 1.7–2.4 秒。详见 `docs/experiments/PARAKET_QNN_BENCH.md`。
- **真机验收（骁龙 8 Gen 3）**：
  - 模型导入：通过 VoxTrans 页面按钮触发系统文档选择器，实际选择 `/sdcard/Download/` 的 `libdecoder.so`、`libencoder.so`、`libjoiner.so`、`tokens.txt` 并导入成功，内部 4 文件 SHA-256 与 `resources/models/parakeet_qnn/` 完全一致；状态 `qnnReady=true`、`qnnSize=624,308,803`、`qnnContextReady=false`，UI 显示「已就绪」与「首次加载约 30 秒」。
  - 引擎验证（移除测试桥前）：QNN 加载后识别 `0.wav` 输出与 CPU 一致，`backend:"qnn"`；生成的缓存约 588 MB encoder + 23 MB decoder + 6.2 MB joiner（约 617 MB）；`SenseVoice` 在替换 QNN 版 JNI 后仍正常（CPU）；删除 QNN 模型后 `qnnReady=false`、CPU `parakeetReady=true`，加载回退 `backend:"cpu"` 并输出正确文本。
  - 隔离与 UI：HyTrans 1.9.4 QNN 行 `hidden=true`、`qnnSupported=false`、`qnnReason="仅 VoxTrans 支持 QNN 加速"`，CPU Parakeet 与 Hexagon 翻译正常（0.44s / 35.3 tok/s）；VoxTrans 翻译正常（0.65s）。
  - 构建/发布：`scripts/build-and-sign.sh` 成功；两个 APK 通过 `zipalign -c -P 16 4`；`scripts/smoke/run.js hymt ui|translate`、`vox ui|translate` 全部通过；最终 APK 中无临时测试桥代码。
- **未落地项**：SenseVoice QNN 与 RapidOCRLite Vulkan 按确认暂不实现；HyTrans 保持原方案。

### 4.6 运行实测矩阵与防误设置（v1.9.5 / v1.4.1）
- 新增 [RUNTIME_TEST_MATRIX.md](RUNTIME_TEST_MATRIX.md)：统一记录正常路径、降级、故障与冲突场景的预期/实测/规避措施，以及采集缺口与后续计划。
- 本次补充实测发现：HyTrans Hexagon 引擎切到后台后 `libllama_server.so` 仍存活并占用 HTP（系统可用内存约 1.9 GB），此时在 VoxTrans 使用 QNN Parakeet 存在跨 App HTP 冲突风险；VoxTrans QNN 已就绪但未装 CPU GGUF 时旧 UI 仍显示「CPU 兜底」；QNN 缺少单个文件（如 tokens.txt）会正确判定未就绪并回退 CPU；取消 QNN 导入会发出「已取消选择」且状态不变。
- 防误设置/防冲突加固：QNN 详情固定提示「勿与 HyTrans Hexagon 同用」；无 CPU 兜底时徽章显示「已就绪·无兜底」并在详情/引擎说明中警告；首次 QNN 加载提示停止 HyTrans Hexagon；QNN 导入前预检内部存储空间（模型体积 + 650 MB 首次缓存余量，已有 context 时 16 MB 余量）；`getDiagnostics()` 补充 QNN/OCR 状态字段。
- 真机回归（骁龙 8 Gen 3，1.9.5/1.4.1）：HyTrans QNN 行保持隐藏、Hexagon 翻译 0.34s / 34.4 tok/s；VoxTrans 翻译 0.82s、QNN 就绪状态与提示正确、无 CPU 兜底警告验证通过（测试后已恢复模型文件）；`hymt/vox ui` 与 `translate` 冒烟通过；`ci.sh`、`verify-release.sh` 通过。

### 4.7 基础模型内置与跨 App HTP 互斥（v1.9.6 / v1.4.2，历史方案；v1.9.9 起改为模型包）
- **内置范围**：Gradle `syncBundledModels` 在构建时从 `resources/models/` 生成 APK assets：两版本共享 `assets/bundled/sensevoice/{model.int8.onnx,tokens.txt}` 与 `assets/bundled/ocr/{det,rec,dict,cls}`；仅 voxnexus flavor 追加 `assets/bundled/voxnexus/VoxNexus-MT-0.6B-Q4_0.gguf`。构建 APK：HyTrans 365,576,777 B（约 349 MiB）、VoxTrans 775,319,706 B（约 740 MiB），模型以不压缩方式打包。
- **首次启动释放**：`BundledModels.syncAll()` 在后台复制缺失或无效文件（临时 `.part` 原子改名），已有有效文件不覆盖，避免覆盖用户手动导入的模型；复制完成后通过 `bundledModelsReady` 事件刷新模型列表并自动选中/启动内置 VoxNexus；`getDeviceInfo().models[*].bundled=true` 标记内置模型，UI 隐藏删除按钮，`deleteModel()` 拒绝删除内置模型。
- **实测验证（骁龙 8 Gen 3）**：
  - 模拟首次启动（移走 VoxTrans 的 VoxNexus、SenseVoice、OCR det 文件后启动）：App 自动重新释放 3 个文件，SHA-256 与 `resources/models/` 完全一致；模型列表 `bundled=true`、引擎 `ready`、ASR/OCR 就绪，翻译正常（0.71s）。
  - HyTrans 移走 SenseVoice 模型与 OCR det 后启动：自动释放且 SHA-256 一致，ASR/OCR 就绪；HY-MT3 继续从手动导入的模型列表加载，Hexagon 翻译正常（0.40s / 35.9 tok/s）。
  - `deleteModel()` 对内置 VoxNexus 无效（文件保留）；VoxTrans 翻译 0.13–0.71s；`hymt/vox ui|translate` 冒烟通过。
- **跨 App HTP 互斥修复**：新增广播协议——VoxTrans 加载 QNN 前发送 `com.hytrans.app.action.STOP_ENGINE`（请求停止 HyTrans Hexagon 引擎，等待约 350 ms）；HyTrans 启动 Hexagon 前发送 `com.hytrans.vox.action.RELEASE_QNN`（请求释放 VoxTrans QNN 实例）。实测广播停止 HyTrans Hexagon 后 server 立即变为 `stopped`、系统可用内存回到约 3.57 GB；VoxTrans 收到释放广播无异常。QNN 详情/首次加载仍保留冲突提示作为兜底说明。

### 4.8 最终代码审计与打包（v1.9.7 / v1.4.3）
- **修复 1：跨 App 停止广播的 loading 竞态**：`STOP_ENGINE` 到达时若 HyTrans 正处于 `loading`（例如 Hexagon 启动线程等待 350 ms），旧实现未递增 `serverGen` 直接 `stopServerInternal()`，启动线程可能继续拉起 `libllama_server.so`。现广播处理先 `serverGen.incrementAndGet()` 再停止并 `emitStatus()`，启动线程在启动进程前检查 `gen != serverGen.get()` 直接退出；实测 loading 阶段广播后 server 保持 `stopped`、无 `libllama_server.so` 进程、可用内存约 3.7 GB。
- **修复 2：Gradle 内置模型同步任务误判 UP-TO-DATE**：`syncBundledModels` 增加 `outputs.upToDateWhen { false }`，避免无 `resources/models/` 的 CI 构建后补模型时被跳过；每次构建检查并增量复制（本次日志 `bundled models staged (0 copied)`）。
- **审计结论**：模型释放、QNN 导入/删除/回退、广播互斥、内置模型保护、前端状态刷新路径复核无新增阻塞问题；`ci.sh`、`verify-release.sh`、`hymt/vox ui|translate` 冒烟全部通过。
- 最终产物：`dist/HyTrans-1.9.7-debug.apk`（`8a47025524a4a7782e0718db21b5dddddadc1235a3f6b809e6a8e1d9798e1015`，365,576,777 B）、`dist/VoxTrans-1.4.3-debug.apk`（`da5c5a38b0ed37be374a567a0d5831769c15409bd100cce3a545d02525e5c144`，775,319,706 B），均通过 16 KB 对齐与内置 assets 校验并安装到骁龙验证机。

### 4.9 单 App 稳定性收敛（v1.9.8 / v1.4.4）
- **主场景定位**：用户通常只安装/使用其中一个 App，因此把“单 App 独立稳定运行”作为第一优先级；跨 App HTP 互斥降级为两个 App 同时安装时的附加保护。
- **消除单 App 额外开销**：`ModelStore.requestStopHyTransEngine()/requestReleaseVoxQnn()` 先检查对端包是否已安装，未安装时不发广播、不等待 350 ms；仅安装单个 App 时启动/识别不引入跨 App 延迟。
- **内置模型释放存储预检**：`BundledModels.syncAll()` 释放前按缺失内置资产总大小检查内部可用空间（预留 32 MB 余量）；不足时跳过复制并返回明确错误，`bundledModelsReady.error` 驱动模型空列表显示「内置模型释放失败：…（可清理存储后重试或手动导入）」，避免写满存储或留下半成品；`getDiagnostics()` 增加 `bundledSynced/bundledError`。
- **回归（骁龙 8 Gen 3）**：`hymt/vox ui|translate` 冒烟通过（HyTrans 0.45s / 34.2 tok/s，VoxTrans 1.05s）；内置模型/SenseVoice/OCR 状态正常；`ci.sh`、`verify-release.sh` 通过。

### 4.10 离线完整模型包方案最终落地（v1.9.9 / v1.4.5）
- **交付形态**：APK 不再内置模型（HyTrans 94,416,954 B ≈ 90 MiB；VoxTrans 141,307,435 B ≈ 135 MiB）；离线模型包仅保留两个 App 各自一个完整包：
  - `resources/packs/HyTrans-FullPack-1.0.0.zip`（2,105,234,151 B）：Hy-MT3 + SenseVoice + PP-OCRv6 small + Parakeet CPU。
  - `resources/packs/VoxTrans-FullPack-1.0.0.zip`（1,743,962,645 B）：VoxNexus + SenseVoice + PP-OCRv6 small + Parakeet CPU + Parakeet QNN 4 文件（QNN 文件在 manifest 带 `deviceConstraints`：Qualcomm + SM8650/SM8635/SM7675 + HTP v75；不匹配设备跳过且不占内部存储）。
- **App 导入实现**：设置 → 模型 →「导入模型包」(`Android.importModelPack()`) → SAF 选择 zip；流式读取 `manifest.json`（首条目），校验 schema/App 变体/设备约束/路径安全（防 Zip Slip）/可用空间（安装体积 + QNN context 余量 + 32 MB），逐个条目边解压边计算 size/SHA-256，写入目标目录 `.packpart`；全部通过后原子替换，清理旧 QNN context，重置 ASR/OCR 引擎并刷新模型/ASR/OCR/引擎状态；失败清理临时文件且不覆盖旧模型。支持取消/错误提示与进度显示（复用 `modelImportProgress`）。
- **真机验收（骁龙 8 Gen 3，Android 16）**：
  - VoxTrans 通过系统文档选择器选择 `/sdcard/Download/HyTrans-Packs/VoxTrans-FullPack-1.0.0.zip` 导入成功：`modelPackImported`，`skipped=0`（QNN 4 文件装入内部 `files/parakeet_qnn/`），模型/ASR/OCR 就绪；VoxNexus/Parakeet CPU 文件 SHA-256 与 `resources/packs` 一致；翻译冒烟通过（0.52–0.86s）。
  - HyTrans 同法导入 `HyTrans-FullPack-1.0.0.zip` 成功：Hy-MT3/Parakeet CPU SHA-256 一致，模型列表/ASR/OCR 就绪；Hexagon 翻译冒烟通过（0.29s / 37.9 tok/s）。
  - `hymt/vox ui|translate` 冒烟通过；`ci.sh`、`verify-release.sh`（检查 APK 不含 `assets/bundled/`、index 仅两个 FullPack）通过；天玑真机已复测：VoxTrans-FullPack 导入 `skipped=4`（QNN 文件全部跳过）、QNN 行隐藏、CPU 翻译 0.75s；HyTrans-FullPack 导入成功、CPU 翻译 0.53s / 27.4 tok/s，两版本 `ui|translate` 通过。
- 模型包与构建：`scripts/build-model-packs.py` 可重复生成两个 FullPack、`index.json`、`manifests/*.json`、`SHA256SUMS`；`resources/packs/README.md` 记录格式、目录映射与后续在线下载复用方式。

### 4.11 对讲翻译回归复盘与最终修复（v1.9.10/v1.4.6 → v1.9.11/v1.4.7）
- **现象**：对讲模式中对方（B 侧，英语）说话后，HyTrans 侧的 A 侧没有翻译成中文。
- **根因**：对讲调用 `translateIntercomTurn()` 只向 `translateText()` 传了 `srcCode/tgtCode`；HyTrans 分支的 `translateText()` 实际执行 `streamChat(opts.prompt || buildPrompt(text), opts)`，`buildPrompt()` 只读取主界面全局 `settings.target`，完全忽略 `tgtCode`；对讲专用 `buildIntercomPrompt()` 在代码中定义但从未被调用。VoxTrans 分支 `voxTranslateText()` 使用了 `srcCode/tgtCode`，因此一直正常。
- **为什么“之前正常、后来出问题”**：在现有 Git 历史中该缺陷从基线快照 就已存在（`buildIntercomPrompt` 未被调用）。它是否显现取决于主界面全局目标语言：当主界面目标恰好是中文时，`buildPrompt` 也会把英语翻成中文，看起来正常；主界面默认目标为英文时就会把“英语→中文”按“翻译成英文”处理，表现为不翻译。也就是说这是历史潜伏缺陷在默认设置/实际使用路径下暴露，并非模型包/QNN 迭代改坏；但它确实说明此前缺少对讲“非默认目标语言”的自动化回归。
- **彻底修复**：
  1. 对讲 `translateIntercomTurn()` 显式传入 `prompt: buildIntercomPrompt(text, srcCode, dstCode)`（保留口语化提示词与术语表风格）。
  2. 统一入口层面修复根因：`buildPrompt(text, targetCode)` 支持目标语言覆盖，`translateText()` 的 HyTrans 分支改为 `buildPrompt(text, opts.tgtCode)`，以后任何带 `tgtCode` 的调用方都不会再被全局目标带偏；VoxTrans 分支原本即遵守 `srcCode/tgtCode`。
  3. 排查全部调用点：文本翻译（全局 target）、文档翻译（全局 target）、OCR（src/tgt 与全局同步且透传 `tgtCode`）、对讲（专用 prompt + `tgtCode`）、VoxTrans（`voxTranslateText` 使用 `src/tgt`）均确认一致。
  4. 体验顺带修复：对讲 ASR 性能记录补充 `backend`（QNN/CPU 显示）；模型包取消导入提示改为「已取消导入模型包」而非失败。
- **自动化回归**：新增 `scripts/smoke/check_intercom.js` 与 `run.js <hymt|vox> intercom`，故意把主界面 `settings.target` 设为英文，模拟 B 侧英语 ASR 结果，验证 A 侧输出包含中文且不等于原文、状态为「已翻译 → 简体中文」。
- **真机结果（骁龙 8 Gen 3）**：HyTrans：`Hello, how are you today?` → `嗨，你今天怎么样？`（sidebar 已翻译 → 简体中文）；VoxTrans：`Hello, how are you today?` → `你好,你今天过得怎么样?`；两个 `intercom` 冒烟通过；此前也已在 1.9.10 上验证过该路径。APK/模型包功能与 Dimensity 验收保持通过。

### 4.12 天玑 TTS 朗读误报修复（v1.9.12 / v1.4.8）
- **现象**：天玑（REDMI K80 Ultra / MT6991 / Android 17，小米语音引擎 `com.xiaomi.mibrain.speech` 1.6.5）朗读时出现「系统语音不支持该语言」提示。
- **代码追溯**：TTS 相关代码在 Git 基线 与本版本之间的各次提交中没有被修改；问题来自语言判定过于脆弱：`speakNow()` 直接把 `Locale.forLanguageTag(tts)` 交给 `setLanguage()`，当请求 `zh-TW`（LANGUAGES 的繁体中文）或 `yue`（映射 `zh-HK`）时引擎返回 `LANG_NOT_SUPPORTED(-2)`，旧逻辑随即提示不支持；同时把 `LANG_MISSING_DATA(-1)` 与 `LANG_NOT_SUPPORTED(-2)` 合并处理，容易在引擎实际能读中文/英语时显示“不支持”。并非近期模型包/QNN 改动修改了 TTS 代码，但旧实现确实存在地区变体与提示不准确的问题。
- **真机定位（天玑）**：`zh-CN`、`en-US`、`en-GB` 返回 `setLanguage=0` 可正常 onStart/onDone；`zh-TW`、`zh-HK` 返回 `-2`；`fr-FR`、`de-DE`、`es-ES`、`ja-JP`、`ko-KR` 返回 `-2`（小米默认语音引擎不支持这些语音包）。
- **修复**：
  - `ttsLocaleCandidates()` 增加同语系回退：`zh-TW/zh-HK/yue → zh-CN/zh`，`en-GB → en-US/en`，其他语言尝试 `Locale(language)`；最后才回退系统默认 locale。
  - 区分 `LANG_MISSING_DATA`（提示缺少语音数据）与 `LANG_NOT_SUPPORTED`（提示未安装该语言语音包，已用默认语音）；同语系回退静默处理（如繁中/粤语用普通话语音），不再误报“不支持”。
  - 日志输出 requested/chosen/engine；`getDiagnostics()` 追加 `ttsReady/ttsInitFailed/ttsEngine/ttsLocale`，便于现场定位。
- **真机回归（天玑）**：HyTrans 1.9.12 与 VoxTrans 1.4.8 均验证：`zh-CN`/`en-US`/`en-GB` 直接成功；`zh-TW`/`zh-HK`/`yue` 静默回退 `zh-CN` 并正常朗读；`fr/de` 回退默认中文并提示「系统未安装该语言语音包，已用默认语音朗读」；`getDiagnostics()` 显示 `ttsReady=true ttsInitFailed=false ttsEngine=com.xiaomi.mibrain.speech ttsLocale=zh-CN`。

### 4.13 骁龙联想 TTS 云端依赖与引擎自动回退（v1.9.13 / v1.4.9）
- **定位**：骁龙验证机（Lenovo TB710FU）系统默认 TTS 为 `com.lenovo.menu_assistant.hd`（LenovoTTS）。其日志在离线时出现 `LenovoTTS: onSynthesizeText` → `LenovoTTS: network is not available` → 立即 `onDone`（无音频），且离线时 `setLanguage` 全部返回不可用；联网后可走云端合成并正常播放（日志显示 `TextToSpeechImpl: responseCode: 200`）。即骁龙默认联想 TTS 是**联网云端语音**，不是 App 自身 TTS 代码回归。
- **处理**：
  - 保留 TTS 语言同语系回退（zh-TW/zh-HK/yue → zh-CN、en-GB → en-US），且语言回退静默执行，不再弹“缺少数据/未安装语音包”等提示（按反馈移除离线/回退提醒）。
  - 当当前 TTS 引擎无法设置目标语言时，自动枚举 `TextToSpeech.getEngines()` 并尝试设备上其他已安装引擎（如 `dev.davidv.translator`，受系统后台策略限制可能不可绑定时自动跳过），成功则切换到可用引擎并朗读；所有引擎均不可用时才提示「无法朗读：当前没有可用的系统语音引擎」。
  - 保留 `getDiagnostics()` 的 `ttsReady/ttsInitFailed/ttsEngine/ttsLocale` 便于现场确认默认引擎。
- **验证（骁龙/天玑）**：骁龙联网状态 1.9.13 `zh-CN` 正常 onStart/onDone（`com.lenovo.menu_assistant.hd`）；离线状态自动尝试其他引擎后回退提示；天玑 1.9.13/1.4.9 小米离线引擎 `zh-CN/en-US/en-GB` 直接成功、`zh-TW/zh-HK/yue` 静默回退 `zh-CN`；两设备 APK 均已安装。

### 4.14 标签页合并与模型包入口优化（v1.9.15 / v1.4.11）
- **底部导航合并**：移除独立「OCR」底部入口，将「文档」与「OCR」合并为「文档/OCR」（底部导航 7→6 项）；页内新增「文档翻译 / 图片 OCR」分段切换（`#docSubTabs` / `#docPane` / `#ocrPane`）。保留 `switchTab('ocr')` 兼容映射；切换离开 OCR 分段或退出页面时释放 OCR 引擎，仍保留已加载 ASR 模型；文档选择完成后自动切回「文档翻译」。
- **模型包入口独立**：设置页顶部新增独立「离线模型包」卡片与全宽主按钮「导入离线模型包」（`#btnImportModelPack`），明确 FullPack 一次安装翻译/语音/OCR 模型；「模型」卡只保留次要按钮「导入 GGUF（备用）」（`#btnImportModel`），空模型列表文案同步指向顶部入口。
- **验证**：`node --check` 通过；Headless Chrome 390×844 页面级测试通过（底部 6 项、`文档/OCR` 入口、两个子页切换、`isOcrViewActive()`、独立模型包卡片与 GGUF 备份按钮）；`./gradlew test`、双 flavor debug 构建与签名、`zipalign -c -P 16 4`、`scripts/verify-release.sh` 通过。真机本次未连接。
- 产物：`dist/HyTrans-1.9.15-debug.apk`（SHA-256 `27159a77b15d764b766cd31af3d39706b4e819b6d96eb67eebd4674a01ea9062`，94,416,954 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.11-debug.apk`（SHA-256 `9582d17c35fc2db5a29230da6c09e1fb78c1c59cb2df730180d48bd6156405e1`，141,307,435 字节 ≈ 135 MiB）。

### 4.15 MITNC-1.0 许可证与开源大模型生成说明（v1.9.16 / v1.4.12）
- **许可证更新**：根目录 `LICENSE` 从 MIT License 替换为官方 **MITNC-1.0（MIT + NO CLAUDE License，SPDX：`LicenseRef-MITNC-1.0`）** 文本并保留版权人“略懂的大龙猫”；在除 Anthropic 及其关联方、员工/代理、爬虫/训练/评测管线与 Claude 等产品外的范围内保持 MIT 式授权。README 第 9 节与 `THIRD_PARTY_NOTICES.md` 同步说明其为 source-available 许可、非 OSI 开源许可；第三方组件仍按各自上游许可执行。
- **生成说明与 App 内展示**：README 底部新增强调说明“本项目代码与说明文档使用开源大模型辅助生成”；App 内许可弹窗标题改为“许可与开源说明”，新增原创代码 MITNC-1.0 声明与开源大模型辅助生成说明。
- **验证**：`node --check`、`./gradlew test`、双 flavor debug 构建与签名、`zipalign -c -P 16 4`、`scripts/verify-release.sh` 通过；真机本次未连接。
- 产物：`dist/HyTrans-1.9.16-debug.apk`（SHA-256 `c18badbfc84c805b67185cd3eb854008fcf3a77171df4c002a21136d380583ff`，94,416,954 字节 ≈ 90 MiB）、`dist/VoxTrans-1.4.12-debug.apk`（SHA-256 `21e183fd8b21856e59af4e09ee811ab830ed488b9b68b36a1f709493d1c063f6`，141,307,435 字节 ≈ 135 MiB）。

### 4.16 质量加固与局域网翻译服务（v1.9.19 / v1.4.15 → v1.10.0 / v1.5.0）
- 修复 `MainActivity` 注解误置导致的 lint error；`scripts/ci.sh` 纳入 lint 与双 flavor release 构建，CI 模板同步。
- 对讲取消后通过 `voiceEpoch` + JS phase 双重守卫丢弃迟到 ASR 结果，避免误翻译/自动朗读。
- `OcrDocxWriter` 按 OOXML `CT_RPr` 顺序输出 `rFonts → b → sz`，避免 Word 打开异常。
- WebView 仅允许 `file:///android_asset/www/` 页面导航，http/https 交外部浏览器，其余 scheme 拦截；关闭混合内容放宽与文件访问。
- 抽取 `TransferIO/HttpDownloader/DocxReader/ModelPackPlan/ModelPackCommitter`，统一下载/复制/文档解析/manifest 校验；模型包落盘改为备份+失败回滚。
- `verify-release.sh` 增加 apksigner 签名校验、模型包 SHA256SUMS 校验与文档版本头校验（`scripts/check-doc-versions.sh`）。
- 局域网翻译服务：设置页单开关同时开启 WebUI 与 API，前台服务常驻；新增 `EngineHost`/`LanServerService`/`LanGateway`/`GatewayCore`/`MiniHttpServer` 等，详见 `docs/LAN_SERVER_DESIGN.md`、`docs/LAN_SERVER_API.md`。
- 产物：`dist/HyTrans-1.10.0-debug.apk`（SHA-256 `167366c8bd46610d2b5c63550eb4a23b1a98acd054c46cc2576afbcc60d8d308`，94,548,240 字节 ≈ 90 MiB）、`dist/VoxTrans-1.5.0-debug.apk`（SHA-256 `262ccbe28db12b40da92bebee952eae311bc71ba56c69facf063915c62100f84`，141,438,721 字节 ≈ 135 MiB）。

### 4.19 局域网翻译服务改为免鉴权直连（v1.10.0 / v1.5.0 重建）
- **背景**：局域网服务仅偶尔开启，原 Token/配对码会让 WebUI 输入与 API 调用变得繁琐，改为**免鉴权直连**：开关打开后同一 Wi-Fi/热点内可直接访问 WebUI 与 API。
- **服务端**：`LanGateway` 移除 `authorized()` 校验与 401；`LanConfig` 移除配对码/Token 逻辑并清理旧键；`LanServerService` 状态 JSON 去掉 `token`/`pairCode`；`MainActivity` 移除 `regenerateLanToken`/`setLanPairCode`；`Authorization`/`X-API-Key` 头被忽略以兼容 OpenAI SDK。
- **界面**：设置页卡片移除 Token/配对码行，保留 WebUI/API 地址、示例 curl（无 Authorization）、端口与空闲自动停止；WebUI 移除登录卡与 401 流程，直接加载 `/v1/models`，失败时提示确认服务已开启。风险提示与首次开启确认保留（HTTP 明文、仅可信局域网、公共 Wi-Fi 勿开启）。
- **验证**：`ci.sh`、`build-and-sign.sh`、`verify-release.sh` 通过；骁龙 TB710FU 与天玑 25060RK16C 均完成安装与 APK 文件推送，真机 `hymt/vox server` 冒烟 4 组全部通过（`hymt server` 23/23、`vox server` 24/24：免鉴权 200、WebUI 无登录页、流式/chat/后台保持/停止拒连）。
- 产物：`dist/HyTrans-1.10.0-debug.apk`（SHA-256 `167366c8bd46610d2b5c63550eb4a23b1a98acd054c46cc2576afbcc60d8d308`，94,548,240 字节 ≈ 90 MiB）、`dist/VoxTrans-1.5.0-debug.apk`（SHA-256 `262ccbe28db12b40da92bebee952eae311bc71ba56c69facf063915c62100f84`，141,438,721 字节 ≈ 135 MiB）。双版本 `server/translate/ui/runtime` 冒烟与设置页开关交互已在 Lenovo TB710FU（Android 17）真机通过。

### 4.17 文档、代码注释与界面文案优化（v1.10.0 / v1.5.0 重建）
- **文档**：重写 `README.md`（两版本对照、功能、构建与安装、离线模型包、工程结构、开发规范、能力对比、文档地图、合规）与 `docs/ARCHITECTURE.md`（总体结构与文件职责、翻译/ASR/OCR/TTS 链路、Bridge 与原生事件表、模型包安装、局域网服务、权限、自测清单）；`THIRD_PARTY_NOTICES.md`、`docs/OPEN_SOURCE_REVIEW.md` 同步弹窗结构与署名位置。
- **代码注释**：`MainActivity.java` 补类级职责说明、分区标题及生命周期/ASR/OCR/Bridge/模型包/LAN 方法注释；`app.js` 补各功能函数、对讲状态机、`onNativeEvent` 字段、ASR 路由与启动顺序说明；`serverweb/app.js` 补 Token/SSE 协议说明并简化请求体构造。
- **界面**：关于卡片只保留标题、版本、作者、内存与「开源鸣谢 / 复制诊断信息」；开源鸣谢弹窗左对齐、固定标题栏 + 独立滚动区、组件三组卡片化、版本专属条目带 `HyTrans` / `VoxTrans` 标签，VoxNexus 署名与许可名称在 VoxNexus-MT-0.6B 条目内；OCR 保存按钮文案改为「保存 TXT / 保存 MD / 保存 DOCX」。
- **验证**：`node --check`、`scripts/ci.sh`、`scripts/build-and-sign.sh`、`scripts/verify-release.sh` 通过；随后真机 TB710FU 完成 `hymt/vox` × `ui|translate` 冒烟与关于页/鸣谢弹窗截图核对。

### 4.18 关于卡片与开源鸣谢职责重划（v1.10.0 / v1.5.0 重建）
- **关于卡片**：展示软件名称（关于 HyTrans / 关于 VoxTrans）、版本号、作者「略懂的大龙猫」、开源地址 `https://github.com/94486/HyTrans`（可点击打开）、开源协议 `MITNC-1.0（MIT + NO CLAUDE License）`、内存与「开源鸣谢 / 复制诊断信息」入口；不再承载任何第三方许可内容。
- **开源鸣谢弹窗**：标题改为「开源鸣谢」，去掉顶部 MITNC 卡片与来源/义务说明，按「翻译模型 / 语音与 OCR 模型 / 推理引擎与原生库」三组、每条只列**模块名称与许可协议**；通过 `[data-only="hymt|voxnexus"]` 按当前版本过滤，只显示该版本实际引入的模块（HyTrans 不显示 VoxNexus/QNN，VoxTrans 不显示 Hy-MT3/KleidiAI/OpenSSL）。VoxNexus-MT-0.6B 条目保留 `Powered by VoxNexus` 署名（许可 §5.2），FunASR/CC-BY-4.0 等署名由随 FullPack 的 `LICENSE`/`NOTICE` 与 `THIRD_PARTY_NOTICES.md` 承载。
- **文档同步**：`THIRD_PARTY_NOTICES.md`、`docs/OPEN_SOURCE_REVIEW.md`、`docs/ARCHITECTURE.md`、`README.md`、`docs/CHANGELOG.md` 同步展示职责与合规落地方式。
- 产物：`dist/HyTrans-1.10.0-debug.apk`（SHA-256 `167366c8bd46610d2b5c63550eb4a23b1a98acd054c46cc2576afbcc60d8d308`，94,548,240 字节 ≈ 90 MiB）、`dist/VoxTrans-1.5.0-debug.apk`（SHA-256 `262ccbe28db12b40da92bebee952eae311bc71ba56c69facf063915c62100f84`，141,438,721 字节 ≈ 135 MiB）。

### 4.20 悬浮翻译（OCR 抓屏原位译文，v1.11.0 / v1.6.0 新增）
- **入口与开关**：文档 → 图片 OCR 子页语言卡后新增「悬浮翻译」卡片（开关、状态、错误提示与说明；v1.11.4 已提升为与图片 OCR 平级的独立子页，见 4.24），开启前校验翻译模型与 OCR 模型就绪，系统依次确认通知（Android 13+，可选）→ 悬浮窗权限 → 录屏授权；关闭开关或通知栏「停止」即移除悬浮球/译文并结束服务。
- **服务与抓屏**：新增 `FloatingTranslateService`（`mediaProjection` 前台服务，通知渠道 `floating_translate`，常驻「显示/隐藏译文」「停止」按钮）、`ScreenCapturer`（MediaProjection + VirtualDisplay + ImageReader 持续镜像，抓屏前临时隐藏自家悬浮窗取干净帧，超时退回缓存帧）、`FloatingOverlay` + `FloatingBallView`（「译」字状态环悬浮球，可拖动吸边，位置持久化；单击 280 ms 判定窗口内区分双击）。
- **交互**：单击悬浮球立即抓屏重译（进行中再次单击取消旧任务并重新抓取；已有译文也重新识别翻译）；双击显示/隐藏译文并弹出提示；无译文双击提示先单击翻译；旋转/分辨率变化清空旧译文并提示重新点击。
- **OCR 与翻译**：帧最长边缩至 1600 复用 `OcrEngine`（PP-OCRv6 small），`OcrBlockGrouper` 将行合并为段落块（置信度过滤、同行/近行合并、CJK 无空格、西文补空格与连字符断词）；`FloatingTranslator` 逐块直连 `HyTransBackend`（带风格/术语表）/`VoxBackend`（`source=auto` 回退 en/zh-CN），单块超时 120 s 可取消；服务运行期间 `MainActivity` 不释放 OCR 引擎、不停止翻译引擎。
- **原位渲染**：复用 longmaotrans 经验——全屏 0.8 透明 `FLAG_NOT_TOUCHABLE` 覆盖层（不拦截触摸），`TranslationRenderer` 离屏渲染骨架与译文面板：`ColorAdapt` 亮/暗底自适应安全色域与墨色采样（对比度 ≥4.5）、`OverlayLayout` 避让其他原文块与已放置面板、`OverlayText` 禁则+均衡折行、`PrecompMath` 逐像素亮度预补偿抵消窗口透明度；先整屏显示骨架，再逐块替换为译文。
- **前端与单测**：`app.js` 新增悬浮翻译状态/配置同步（语言、风格、术语表前 40 条）、开关流程与 `floatingTranslateStatus` 事件处理；`scripts/smoke/check_ui.js` 增加卡片与函数校验；JVM 单测新增 `FloatingTranslateLogicTest`（PrecompMath、ColorAdapt、OcrBlockGrouper、OverlayLayout、OverlayText）。
- **权限**：Manifest 新增 `FOREGROUND_SERVICE_MEDIA_PROJECTION`、`SYSTEM_ALERT_WINDOW` 与 `FloatingTranslateService`（`foregroundServiceType="mediaProjection"`）；录屏数据仅在本机内存处理。
- **验证**：`compileHymtDebugJavaWithJavac`、`compileVoxnexusDebugJavaWithJavac`、`testHymtDebugUnitTest`（75 项）、`scripts/ci.sh`、`scripts/build-and-sign.ps1`、`scripts/verify-release.sh` 通过；文档同步 README、ARCHITECTURE（新增第 12 节）、CHANGELOG、FINAL_REPORT；真机交互待设备连接后验收。
- 产物：`dist/HyTrans-1.11.0-debug.apk`（SHA-256 `7f9e1c2f9b10a2943b028fdd1996d7f391f52b7b20d1e6d0ca011dc4ac547382`，94,654,736 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.0-debug.apk`（SHA-256 `2525345f3eff522c72e151c2d01d80c9705f9ffbb32bebd5190b123dbe3feac2`，141,545,217 字节 ≈ 135 MiB）。

### 4.21 悬浮翻译首次点击即失败修复（v1.11.1 / v1.6.1）
- **现象**：开启悬浮翻译后单击悬浮球，立即提示「悬浮翻译失败：length=24; index=24」（部分设备行/列换行显示）。
- **根因**：`TranslationRenderer.sampleBackground` 采样每个原文块周围 40 个像素点（12×2 上下 + 8×2 左右），但坐标数组 `xs/ys` 只分配了 `new int[24]`；写入第 25 个点（index=24）即抛 `ArrayIndexOutOfBoundsException: length=24; index=24`，被 `runPipeline` 兜底捕获后作为 `lastError` 显示。
- **修复**：`xs/ys` 改为 `new int[40]` 并加注释说明容量由采样点数决定；`test`（75 项）与 `lint` 重新通过；版本升至 HyTrans 1.11.1(43) / VoxTrans 1.6.1(33)。
- **产物**：`dist/HyTrans-1.11.1-debug.apk`（SHA-256 `c0c9cc644e7f7f8420714d67fb531a4e0f6c5e28686916cdb0520f6cb8afcf43`，94,646,544 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.1-debug.apk`（SHA-256 `185021375e5db7b8afb3adf0018ed7044baf21668ea189dacb12edb22f0ce939`，141,537,025 字节 ≈ 135 MiB）。

### 4.22 悬浮翻译文档/阅读式原位覆盖优化（v1.11.2 / v1.6.2）
- **问题**：1.11.x 悬浮翻译沿用漫画气泡式观感（圆角卡片、描边、文字描边、单行居中、宽松合并行），用于文档/阅读页面时像贴卡片、段落易被切碎或误并。
- **参考**：PlayTranslate 的 `TranslationOverlayView` / `OverlayLayout` / `OverlayToolkit` / `LayoutAnalyzer`——译文原位覆盖 OCR 框（少量 padding）、取框外周围平均色作近不透明底板（纯色矩形）、按底色亮度选深/浅文字色、字号自动适配框、段落按行距/对齐/首行缩进/短末行/夹行等版式证据合并。
- **落地**：`TranslationRenderer` 改为纯色矩形原位底板（无圆角/描边/文字描边）、常规字重（sans-serif）、行距 1.12、3dp×2dp 紧凑内边距、文字顶端对齐、面板顶部对齐原文顶部、骨架条数与原文行数一致并按原文对齐；`OverlayLayout.inferAlign` 单行默认左对齐（仅屏幕水平居中且明显窄于页面时按居中标题），多行仍按左/中/右判对齐；`OcrBlockGrouper` 行距上限 0.90 倍行高、按块水平并集判同栏、夹行阻挡、块内稳定行距下步进 >1.45 倍换段、0.9 倍行高首行缩进换段、72% 短末行+句末标点分段、全大写西文标题隔离。
- **验证**：`test` 双 flavor 各 78 项全过（`FloatingTranslateLogicTest` 新增 3 个文档分段用例并更新对齐断言），`lintHymtDebug lintVoxnexusDebug` 通过；无 ADB 设备连接，真机效果待验收。
- **产物**：`dist/HyTrans-1.11.2-debug.apk`（SHA-256 `9bf654a6300277935fc2a8c8668543526ccd795bc9f4b4e98f4e15e3cf1f3f7f`，94,646,544 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.2-debug.apk`（SHA-256 `344e5d371527a8795ca864fa8bacbfd31cbd132e0bbc8c7e104cfb9e48b1efa5`，141,537,025 字节 ≈ 135 MiB）；16 KB zipalign 与 apksigner 校验通过。

### 4.23 程序图标更换为龙猫气泡 + 字幕 H/V（v1.11.3 / v1.6.3）
- **需求**：参考本地龙猫翻译项目的程序图标，把龙猫右下角双向箭头气泡换成字幕标识：HyTrans 用 H、VoxTrans 用 V。
- **实现**：新增自适应图标 `main/res/mipmap-anydpi-v26/ic_launcher.xml` 与背景 `main/res/drawable/ic_launcher_background.xml`（龙猫气泡深蓝渐变底 + 光晕 + 圆环）；前景按 flavor 拆分：`hymt/res/drawable/ic_launcher_foreground.xml`（右下角圆角字幕气泡内绘制深色圆头粗体 H）、`voxnexus/res/drawable/ic_launcher_foreground.xml`（同气泡内绘制 V）；`ic_launcher_monochrome.xml` 提供单色主题图标并在气泡内以 evenOdd 镂空 H / V；Manifest 的 `android:icon`/`android:roundIcon` 改为 `@mipmap/ic_launcher`，删除旧的青绿色聊天气泡 `main/res/drawable/ic_launcher.xml`。
- **验证**：`test` 双 flavor 各 78 项、`lintHymtDebug lintVoxnexusDebug` 通过；`aapt2 dump badging` 确认版本 1.11.3(45) / 1.6.3(35) 与 `mipmap/ic_launcher` 引用，`aapt2 dump xmltree` 确认两个 APK 的前景分别为 H / V 字母路径；16 KB zipalign 与 apksigner 校验通过。
- **产物**：`dist/HyTrans-1.11.3-debug.apk`（SHA-256 `7c18733e489d332f0f833226a135b6f1abbc58fbd570b30232b7d0bd0cfd79be`，94,655,712 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.3-debug.apk`（SHA-256 `45b2ec84d3c83f862eff56e55ed1f5166b2c48cd21202a2ed5cd3a52fcbffd31`，141,546,193 字节 ≈ 135 MiB）。

### 4.24 悬浮翻译入口提升为与图片 OCR 平级的独立子页（v1.11.4 / v1.6.4）
- **问题**：悬浮翻译卡片原先放在「文档/OCR → 图片 OCR」子页语言卡之后，概念上属于屏幕级工具却藏在图片 OCR 内部，入口不够直观。
- **实现**：`#docSubTabs` 由「文档翻译 / 图片 OCR」改为「文档翻译 / 图片 OCR / 悬浮翻译」三段平级切换；`#floatTranslateCard` 从 `#ocrPane` 移入新增的 `#floatPane`；语言卡抽为 `#ocrLangCard` 放在切换条下方，图片 OCR 与悬浮翻译子页共享显示、文档翻译子页隐藏，语言/风格/术语表继续与主界面设置双向同步；`setDocSubTab()` 支持 `float` 分段并刷新 OCR/悬浮翻译状态，离开图片 OCR 子页仍释放 OCR 引擎；`scripts/smoke/check_ui.js` 同步校验三段、`#floatPane`、共享语言卡与卡片归属。
- **验证**：`node --check`、无头 Chrome 模拟 Android 桥 UI 切换检查（三段显隐、共享语言卡、`releaseOcrEngine` 与状态刷新）通过；`test` 双 flavor 各 78 项、`lintHymtDebug lintVoxnexusDebug` 通过；APK 内 `assets/www/index.html`/`app.js` 结构校验与 `aapt2 dump badging`（1.11.4(46) / 1.6.4(36)）通过；16 KB zipalign 与 apksigner 校验通过。
- **产物**：`dist/HyTrans-1.11.4-debug.apk`（SHA-256 `41a5f8d8f3cfcbdbfc0ffdd95cafc79b10b270c48bb9b76d9f2984fc074f3155`，94,655,712 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.4-debug.apk`（SHA-256 `002e2413bac05d9454248646c0e9468d9c1822726b295ed4239b37340dd89143`，141,546,193 字节 ≈ 135 MiB）；本次无 ADB 设备连接，界面切换真机效果待安装确认。

### 4.25 设置页卡片顺序调整：局域网翻译服务置顶、外观第二（v1.11.5 / v1.6.5）
- **需求**：设置页中「局域网翻译服务」是最常用入口，应移到最上方；「外观」主题设置放第二。
- **实现**：`assets/www/index.html` 中把 `#lanServerCard`（局域网翻译服务）整卡移至 `#tab-settings` 第一张卡、外观卡（`#themeChips`）移至第二张卡，其余卡片顺序保持「离线模型包 → 模型 → 语音识别 → OCR 模型 → 推理引擎 → 关于」；卡片内交互、状态刷新与原生服务逻辑不变。`scripts/smoke/check_ui.js` 增加 `lanFirst`、`appearanceSecond` 断言。
- **验证**：`node --check`、无头 Chrome 模拟 Android 桥 UI 检查（设置页前四张卡依次为 局域网翻译服务、外观、离线模型包、模型）通过；`test` 双 flavor 各 78 项、`lintHymtDebug lintVoxnexusDebug` 通过；APK 内 `assets/www/index.html` 确认卡片顺序与 `aapt2 dump badging`（1.11.5(47) / 1.6.5(37)）通过；16 KB zipalign 与 apksigner 校验通过。
- **产物**：`dist/HyTrans-1.11.5-debug.apk`（SHA-256 `e3adda15b3ffa360974c228171e6a13cf9b75dc9b7d63792109181c91bf6d2ec`，94,655,712 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.5-debug.apk`（SHA-256 `5c40f7a24503cf088d3eda306348a4dedf5ae40c68da454cf3dfb8a1fedeea43`，141,546,193 字节 ≈ 135 MiB）；本次无 ADB 设备连接，真机界面效果待安装确认。

### 4.26 悬浮翻译统一底色、深浅色设置、长按设置与字号版式协调（v1.11.6 / v1.6.6）
- **需求**：悬浮翻译把底色统一；设置可选底色深色或浅色；长按悬浮球可进行设置；译文字号既要符合覆盖区域大小，整体版式也要协调。
- **统一底色**：`ColorAdapt` 新增 `UNIFIED_LIGHT`（暖纸底 `#CAC9C3` + 深墨字 `#363940`）与 `UNIFIED_DARK`（深灰蓝底 `#383B44` + 浅字 `#C4C7CC`），均落在 0.8 窗口安全色域 `[51,204]` 且对比度 ≥4.5；`TranslationRenderer.Session` 按 `darkBg` 选用统一主题，删除逐块背景/墨色采样（`sampleBackground`/`sampleInk`/`BgSample`），整屏译文块与骨架共用同一底板，彻底消除相邻块深浅不一。
- **深/浅色设置与长按面板**：`FloatingTranslateConfig` 新增 `bg_theme`（`light`/`dark`，默认 `light`）及 `normalizeBgTheme/setBgTheme/bgTheme/isDarkBg`；`statusSnapshot` 增加 `bgTheme`；`MainActivity` 新增 Bridge `setFloatingTranslateBgTheme(theme)`（写入配置 → `FloatingTranslateService.notifyThemeChanged()` → 回发状态）；`FloatingOverlay` 在触摸判定中增加系统长按计时（按下启动、移动超 `2×slop` 取消、长按后抬手不触发单击），长按弹出原生圆角设置面板（半透明遮罩 +「悬浮翻译设置 / 译文底色（全屏统一）」+ 浅色底/深色底选项，当前项高亮 ✓，点选后关闭并回调，点击空白/返回键关闭）；运行中切换底色时 `applyThemeChange()` 用 worker 缓存的抓屏帧/块/逐块译文直接重建 `Session` 重渲染并整体替换面板（保留隐藏状态，不重抓屏/OCR/翻译）；无缓存或正在翻译时分别回退重新翻译/重开流水线；重新翻译时清缓存、旋转/停止时回收缓存帧；无文字或失败清掉上一屏残留译文。
- **前端**：`#floatTranslateCard` 新增「译文底色」`#floatBgChips`（浅色/深色 `.chip`，带 `aria-pressed`），`renderFloatTranslate()` 按状态 `bgTheme` 更新选中态，`onFloatBgSelect()` 调 `Android.setFloatingTranslateBgTheme` 并刷新；说明补充长按设置与统一底色；`scripts/smoke/check_ui.js` 增加 `floatTheme` 与 Bridge 断言。
- **字号与版式协调**：新增纯逻辑 `FloatingTypography`：按各块行数加权中位数字高求整屏基准字号（9.5dp~22sp），单块目标收敛到基准 0.85~1.25 倍，保留标题/正文层级同时避免 OCR 框抖动导致忽大忽小；`TranslationRenderer.prepareHorizontalFit` 移除「为减少行数主动乘 0.8/0.65 缩小字号」逻辑，改为在 `[首选下限 5.5sp, 最大字号]` 内按 0.25sp 二分求能完整放进覆盖区域的最大字号，仍放不下时继续收缩到绝对下限 4.5sp，极端密区用 `maxLines + ellipsize END` 保底不溢出；短块期望宽度由最多 4 字放宽到最多约 14 字，充分利用横向空白减少窄行堆叠；保持 1.12 行距、3dp×2dp 内边距、原文顶部/对齐一致。
- **验证**：`FloatingTranslateLogicTest` 新增统一浅/深色板、加权中位数、基准/协调字号用例（`FloatingTranslateLogicTest` 23 项，双 flavor 总单测 81 项）全过；`lintHymtDebug lintVoxnexusDebug`、`scripts/build-and-sign.ps1` 通过；`node --check` 与无头 Chrome 模拟 Android 桥 UI 检查通过（`#floatBgChips` 默认浅色、点击深色/浅色调用 Bridge 并更新 `.active`/`aria-pressed`、三段切换与设置页顺序不变）；APK 内 `assets/www/index.html`/`app.js` 含 `#floatBgChips`、长按说明与 `setFloatingTranslateBgTheme`；`aapt2 dump badging` 确认 1.11.6(48) / 1.6.6(38)；16 KB zipalign 与 apksigner 校验通过。
- **产物**：`dist/HyTrans-1.11.6-debug.apk`（SHA-256 `b11545943de536c09473f3df563b7dcf13eb4ea1fa2c0798835c7ad49f287358`，94,672,096 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.6-debug.apk`（SHA-256 `047ed70905c85c122264a7e4f5556f0e0db5bce3efc2d263ddaa628cd4973974`，141,562,577 字节 ≈ 135 MiB）；本次无 ADB 设备连接，真机长按设置、深浅底色与字号效果待安装确认。

### 4.27 悬浮翻译小圆角底色、RTL 语言敏感排版、优先级碰撞管理与密集降级可展开（v1.11.7 / v1.6.7）
- **需求**：迭代一版：① 译文底色改为**小圆角**而非直角矩形；② 落地「RTL 与语言敏感排版：方向、对齐、标点与断行规则」；③ 落地「优先级碰撞管理：按实际面板尺寸占用空间，高优先级内容先排，候选位置择优」；④ 落地「密集降级：不再无提示地缩到极小字号截断，改为附近气泡或明确标记可展开」。保留已确认的统一底色与浅/深色可选，不退回逐块采样背景。
- **小圆角统一底色**：`TranslationRenderer` 译文面板与骨架底板均改为 `drawRoundRect`，圆角 `PANEL_RADIUS_DP=5dp`（上限 `min(w,h)×0.35`），无描边、无文字描边；`flattenAndCompensate` 按 alpha 逐像素处理：透明跳过、不透明直接 `PrecompMath.encode`，圆角抗锯齿边缘先按底帧真实像素做 alpha 混合得到目标边缘色再反解预补偿，消除硬边与原文残留。
- **RTL 与语言敏感排版**：新增纯逻辑 `FloatingScript`（`isRtlLanguage` 覆盖 ar/fa/he/iw/ur/ps/sd/ug/yi/dv/ckb/ku/arc/syr/nqo 等并兼容 `-`/`_` 地区后缀；`isRtlText` 按 Unicode 首个强方向字符判定）；`TranslationRenderer.Session` 接收目标语言，`rtl = targetRtl || isRtlText(译文)`；`StaticLayout.Builder.setTextDirection(FIRSTSTRONG_RTL/LTR)`，`layoutAlign()` 将物理左/右换算为相对 `ALIGN_NORMAL/ALIGN_OPPOSITE`；`AdaptiveLayout.alignForRtl` 使 RTL 单行默认右对齐（仅原块明显贴左屏边且右侧大段留白时保留左对齐），居中标题仍居中、多行沿用原几何；断行使用 `BREAK_STRATEGY_HIGH_QUALITY`、无断词，`OverlayText.wrapBalanced` 禁则/均衡折行仅在完整显示且不增加行数时采用；`OverlayText` 行首禁则补充阿拉伯/波斯/乌尔都语逗号、分号、问号、句号、千分号（`،؛؟۔٪`）。
- **优先级碰撞管理**：新增纯逻辑 `AdaptiveLayout`：`priority` 将居中标题/按钮与 ≥base×1.15 大字号列为高优先级（2）、普通正文中（1）、单行小字号 ≤base×0.92 低（0），`priorityOrder` 按优先级降序再 top/left/原索引排序；`FloatingTranslateService` 流水线按 `session.priorityOrder()` 先译高优先级块并调用 `session.originalText(i)`；`Session` 不再调用旧 `OverlayLayout.resolve` 预分配槽位，骨架只覆盖原框，正式译文按实际文本测宽、在 `AdaptiveLayout.coreRegion`（包含原块、避让其他原文块与 `reservedPanels` 已占面板、保持 gap）的 TOP/FULL/UP 锚点间择优（字号优先、同字号优先 TOP 少移动）；每个完成面板将整像素矩形写入 `reservedPanels`，后续块避让，保证面板互不重叠且不覆盖原文/控件。主题重渲染同样按优先级顺序重排。
- **密集降级与可展开全文**：`FloatingTypography` 设为 `PREFERRED_MIN_SP=5.5f`、`EMERGENCY_MIN_SP=4.5f`（删除 `HARD_MIN_SP`）；核心区 5.5sp 仍放不下时调用 `AdaptiveLayout.nearbyRegions` 在原块上下左右空白求邻近气泡候选（距离升序去重，渲染阶段取最近 8 个可行区域按字体大小减距离/方位罚分评分），画轻量统一底色小圆角气泡；仍放不下才在原位以 5.5sp 按区域高度 `maxLines + ellipsize END` 省略号收尾（极端一行都容不下的框以 4.5sp 保底），`Panel.truncated=true`、`Panel.fullText` 保留完整译文；`FloatingTranslateService` 维护主线程 `overflowItems/truncatedCount`，状态 JSON 新增 `truncated`，完成提示追加「N 处未完整显示，长按悬浮球查看全文」；`FloatingOverlay.showSettingsPanel` 在有截断时显示「查看完整译文（N 处）」入口，`showFullTextDialog()` 展示可滚动、可选中复制的原生全文对话框，点击空白/返回/关闭退出，抓屏、旋转、销毁时同步关闭；前端 `renderFloatTranslate()` 在 `truncated>0` 时追加同样提示。
- **验证**：新增 `AdaptiveLayoutTest` 15 项（RTL 语言/文本与 RTL 标点行首禁则、优先级与阅读顺序、核心区四向避障/贴边不缩小、TOP/FULL/UP 去重顺序、邻近气泡四向/避障/最大距离/无效输入、RTL 对齐与空 src 安全）；`FloatingTranslateLogicTest` 保持 23 项、其余测试类 58 项，**双 flavor 总单测各 96 项**全过；`lintHymtDebug lintVoxnexusDebug`、`node --check`、无头 Chrome 模拟 Android 桥 UI 检查（三段切换、底色 chips、设置顺序）通过；`scripts/build-and-sign.ps1` 通过；APK 内 `assets/www/app.js` 含截断全文提示，`aapt2 dump badging` 确认 1.11.7(49) / 1.6.7(39)，16 KB zipalign 与 apksigner 校验通过。
- **产物**：`dist/HyTrans-1.11.7-debug.apk`（SHA-256 `a036ab1a4b35870bfcc62de9378bc04008ffb7a575ddf5d816defaa32130ce14`，94,700,768 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.7-debug.apk`（SHA-256 `929c9ed756a02ff2e2dc406010f65d8d755f76ece7e7ccb59d9eb01016ce2e81`，141,591,249 字节 ≈ 135 MiB）；本次无 ADB 设备连接，真机小圆角底色、RTL 目标语言、优先级避让/附近气泡与全文对话框效果待安装确认。

### 4.28 程序内图标统一与深靛蓝/银蓝 UI 视觉协调（v1.11.8 / v1.6.8）
- **需求**：上一版只替换了桌面启动器图标（龙猫气泡 + 右下角 H/V 字幕气泡），程序内顶栏仍是旧双聊天气泡青绿 SVG、通知栏仍用系统通用图标、关于卡无品牌图，且界面青绿主色与图标的深靛蓝/奶油/银蓝色系不协调；本版统一程序内图标并把 UI 设计协调到同一视觉体系。
- **程序内品牌图标**：新增 `assets/www/brand-mark-h.svg`、`brand-mark-v.svg`（与启动器 `ic_launcher_foreground.xml` 同源路径：龙猫、粉色耳内、深色五官、银蓝渐变字幕气泡，右下角 H 或 V 描边字母；外加与 `ic_launcher_background` 相同的深靛蓝渐变、径向蓝光与细圆环）；`index.html` 顶栏 `<div class="logo"><svg>` 旧双聊天气泡替换为 `<img id="brandLogo" class="logo" src="brand-mark-h.svg" width="42" height="42">`，新增 `#favicon` 与 `meta[name=theme-color]`；关于卡 `#aboutTitle` 下新增 `.about-brand` 品牌行（`#aboutLogo` 48dp、`#aboutBrandName`「HyTrans/VoxTrans 离线翻译」、`#aboutBrandTag`「本地离线翻译 · 全程不联网」）；`applyVariantUI` 为 VoxTrans 同步切换顶栏、关于卡、favicon 为 `brand-mark-v.svg`。
- **启动页与通知栏图标**：`res/values/styles.xml` 的 `windowBackground` 改为 `launch_background.xml` layer-list（`#2A2F63→#191C38→#0E1022` 渐变底 + 居中 96dp `@mipmap/ic_launcher`），状态栏/导航栏与 `colorAccent` 改为 `#141733`/`#7C86FF`；`MainActivity` 状态栏/导航栏/根背景改为 `#141733`/`#0E1022`、WebView 背景改为 `#F4F5FB`，`applyTheme` 的 `theme-color`/WebView 背景同步；两 flavor 新增 `res/drawable/ic_stat_notify.xml`（24dp 108 viewport 单色龙猫 + 字幕气泡镂空 H / V，缩放 1.7 居中），`FloatingTranslateService` 与 `LanServerService` 的 `setSmallIcon` 从 `android.R.drawable.ic_menu_view`/`ic_menu_share` 改为 `R.drawable.ic_stat_notify`。
- **UI 配色协调**：`app.css` 主题变量切换为图标色系：浅色 `--bg:#F4F5FB`、`--bg-soft:#EAEDF8`、`--card-2:#F8F9FE`、`--text:#171A2E`、`--muted:#66708C`、`--line:#E2E6F3`、`--primary:#4F53D8`、`--primary-2:#7C86FF`、`--primary-soft:#EEF0FF`、`--primary-ink:#343A9E`；深色 `--bg:#0E1022`、`--bg-soft:#141733`、`--card:#191C38`、`--card-2:#202546`、`--text:#ECEEFA`、`--muted:#9AA3C7`、`--line:#2C335C`、`--primary:#A5B0FF`、`--primary-2:#C3CBFF`、`--primary-soft:#252B5C`；顶栏改为 `radial-gradient(125% 150% at 100% 0%, #4A50BA 0%, #1D2148 56%, #12152E 100%)`，`.logo` 改为 42px 图标投影与银蓝描边光晕，`.brand-text p` 改为 `#C3CBFF`，`.engine-pill` 改银蓝描边；主按钮/麦克风/对讲麦克风/进度条/输出卡边框/离线包卡/标签选中/开关/弹窗遮罩/toast/下拉箭头等硬编码青绿与深蓝全部替换为靛蓝/银蓝，深色选中态文字改为 `#10143A`；新增 `.about-brand/.about-logo/.about-brand-name/.about-brand-tag` 明暗两套渐变底；`FloatingOverlay` 长按设置面板、全文对话框与提示条同步为深靛蓝卡片（`#191C38`）/选中项 `#4F53D8`/按钮 `#565FD8`/银蓝标签 `#A9B4FF`。
- **验证**：`node --check`（app.js、check_ui.js）通过；无头 Chrome（412×915，模拟 Android 桥）分别加载 HyTrans/VoxTrans 并截图检查浅色首页、浅色设置顶部/关于卡、深色首页/关于卡：两版本图片加载成功、H/V 图标与 favicon/关于名称对应、`--primary:#4F53D8`、无旧青绿硬编码；`scripts/smoke/check_ui.js` 新增 `brandLogo/aboutLogo/aboutBrand/favicon` 断言；`test` 双 flavor 各 96 项、`lintHymtDebug lintVoxnexusDebug` 通过；`scripts/build-and-sign.ps1` 通过；APK 内确认 `brand-mark-h.svg`/`brand-mark-v.svg` 均打包、`app.css` 含新主色且不含 `#0F766E`、`ic_stat_notify.xml` 两 flavor 分别为 H/V 路径、`launch_background` 已打包；`aapt2 dump badging` 确认 1.11.8(50) / 1.6.8(40)，16 KB zipalign 与 apksigner 校验通过。
- **产物**：`dist/HyTrans-1.11.8-debug.apk`（SHA-256 `611b20dd35ef70b10f1dfd4ec97e08dea1f5520ba68e6816e7b2f6f4aded2964`，94,692,879 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.8-debug.apk`（SHA-256 `8670fceb14d2b84aaf8e9d41e22710a325da2da1e5a919b2c3ea67e8358eb884`，141,583,360 字节 ≈ 135 MiB）；本次无 ADB 设备连接，真机冷启动、通知栏图标与深浅色 UI 效果待安装确认。
- **后续（v1.11.9 / v1.6.9）**：程序界面配色已回归青绿，图标底色改为 HyTrans 绿色 / VoxTrans 蓝色并协调前景气泡与描边，悬浮按钮重设计，详见 4.29。

### 4.29 悬浮按钮重设计、青绿配色回归与绿/蓝主题图标（v1.11.9 / v1.6.9）
- **需求**：悬浮按钮重新设计；程序配色回归之前的青绿配色；程序图标底色 HyTrans 用绿色、VoxTrans 用蓝色，改底色后图标设计依然协调。
- **悬浮按钮重设计（`FloatingBallView`）**：由 58dp 渐变圆「译」字 + 状态环改为 74dp 窗口内约 55dp 圆角方形青绿渐变「译」按钮（`#2DD4BF → #14B8A6 → #0F766E`，32% 圆角、1.1dp 内描边、顶部玻璃反光 + 左上柔光斑 + 底部压暗、三层柔化投影，按压回弹缩放沿用）；状态反馈：IDLE 静止；BUSY 外圈 250° 白色旋转弧（带暗底描边，900ms/圈）；DONE/EMPTY/ERROR 右下角弹出白色圆角标（白底 + 状态色 ✓ / – / !，170ms 0.55→1.0 弹出缩放，约 0.9s 后自动回 IDLE），「译」字加微偏移投影；触摸区域、拖动吸边与单击/双击/长按手势逻辑不变。
- **程序配色回归青绿**：`app.css` 恢复 v1.11.7 青绿主题令牌（浅色 `--bg:#F1F5F8`、`--bg-soft:#E8EFF4`、`--card-2:#F7FAFC`、`--text:#0F172A`、`--muted:#64748B`、`--line:#E2E8F0`、`--primary:#0F766E`、`--primary-2:#14B8A6`、`--primary-soft:#E6FFFA`、`--primary-ink:#0B4F4A`；深色 `--bg:#0B1220`、`--bg-soft:#101B2D`、`--card:#121E31`、`--card-2:#17263D`、`--text:#E8F0FA`、`--muted:#94A3B8`、`--line:#223247`、`--primary:#2DD4BF`、`--primary-2:#5EEAD4`、`--primary-soft:#0C2C2C`、`--primary-ink:#99F6E4`），顶栏恢复 `#115E59 → #0B172A`，主按钮/麦克风/对讲麦克风 `#0F766E → #0D9488`，进度条/选中态/输出卡/离线包卡/遮罩/toast/下拉箭头等硬编码全部恢复青绿；`.about-brand` 渐变与 `.about-logo` 投影同步改回青绿体系（保留 `brand-mark-*.svg` 图标与 favicon）；`app.js` 深浅 WebView 背景（`#0B1220`/`#F1F5F8`）与 `theme-color`（`#0B172A`）、`index.html` meta、`styles.xml`（状态栏/导航栏 `#0F172A`、colorAccent `#14B8A6`）、`MainActivity` 状态栏/导航栏/根背景 `#0F172A` 与 WebView `#F3F6F9`、`FloatingOverlay` 提示条/设置面板/全文对话框（卡片 `0xF41C222E`、选中项与按钮 `0xFF0F766E`、标签 `0xFF5EEAD4`、文字/分隔线恢复原石板色）全部恢复青绿前配色。
- **图标绿/蓝底色与前景协调**：`ic_launcher_background.xml` 与 `launch_background.xml` 移入 flavor 资源：`hymt` 绿色渐变底 `#1C6E5F → #0E3A34 → #071F1C` + 青绿光晕（`#2DD4BF/#14B8A6`、`#572DD4BF/#1A14B8A6`），`voxnexus` 蓝色渐变底 `#1E4FB8 → #10295A → #07142B` + 蓝光晕（`#4A9BFF/#2F6FE0`、`#574A9BFF/#1A2F6FE0`）；前景同步协调：HyTrans 字幕气泡由银蓝改为薄荷青渐变 `#A7F3D0 → #5EEAD4`、气泡/字母描边 `#0B3B36`、五官 `#12211F`、投影 `#06120F`，VoxTrans 沿用银蓝气泡 `#C3CBFF → #8B97FF`、描边 `#0E1B3D`、五官 `#131C36`、投影 `#060C1B`；HyTrans 单色图标气泡色同步为 `#99F6E4`；`brand-mark-h.svg`/`brand-mark-v.svg` 与桌面图标同色同源（绿底/蓝底 + 对应气泡/描边/五官/投影）。
- **验证**：`node --check`（app.js / ocr.js / check_ui.js）通过；无头 Chrome（412×915，模拟 Android 桥）分别加载两版本，确认浅色 `--primary:#0F766E`、`--bg:#F1F5F8`、深色 `--primary:#2DD4BF`、`--bg:#0B1220`、`theme-color:#0B172A`、顶栏与主按钮青绿渐变、品牌图/关于卡/favicon 加载成功且无错误；无头预览确认 5 状态悬浮按钮浅/深底均清晰；`test` 双 flavor 各 96 项、`lintHymtDebug lintVoxnexusDebug` 通过；`scripts/build-and-sign.ps1` 通过；APK 内 `app.css` 含 `#0F766E` 且无 `#4F53D8`，两 SVG 绿/蓝底、`ic_launcher_background` 渐变经 `aapt2 dump xmltree` 确认按 flavor 区分，`aapt2 dump badging` 确认 1.11.9(51) / 1.6.9(41)，16 KB zipalign 与 apksigner 校验通过。
- **产物**：`dist/HyTrans-1.11.9-debug.apk`（SHA-256 `a5b849bce8d902283730884ac0b75d0350b2eb2cad4878961ca1bbcaa93ef3cc`，94,709,263 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.9-debug.apk`（SHA-256 `171cffe05c6c2ee559cde1717a835092c4569925aee769d25e359563a1a0a05f`，141,599,744 字节 ≈ 135 MiB）；本次无 ADB 设备连接，真机桌面图标底色、冷启动与悬浮按钮状态反馈待安装确认。

- **后续（v1.11.10 / v1.6.10）**：按 UI 综合评审落地图标安全区与角标放大、浅色对比度修正、VoxTrans 蓝色品牌面、统一分段控件、首页模型引导条与悬浮按钮角标让位，详见 4.30。

### 4.30 UI 综合梳理落地：图标安全区、对比度修正、分段控件与首页引导条（v1.11.10 / v1.6.10）
- **需求**：按 UI 综合评审结论落地：① 主程序图标安全区与 H/V 角标放大加粗，并以形状区分两版本；② 浅色界面对比度修正与 VoxTrans 蓝色品牌面；③ 选择控件收敛为统一样式；④ 首页无模型引导；⑤ 悬浮按钮状态角标出现时「译」字避让。
- **主程序图标（`ic_launcher_foreground.xml` / `ic_launcher_monochrome.xml` / `brand-mark-h/v.svg`）**：两 flavor 前景外层加 `group` 以 (54,54) 为中心缩放 0.94，使龙猫气泡 + 字幕角标完整落入 66dp 安全圆，圆形/圆角遮罩下不被裁切；右下角 H/V 角标放大并加粗（笔画 3.3）：HyTrans 改为圆角方形（x57.5–80.5 / y54.5–77.5，圆角 6，H 笔画 3.3），VoxTrans 改为圆形（圆心 (69,66)、半径 11.2，V 笔画 3.3），不再仅依赖绿/蓝底色区分；单色通知图标同步 0.94 缩放与 H/V 镂空路径（evenOdd 多边形），`brand-mark-h/v.svg` 用 `transform="translate(54 54) scale(0.94) translate(-54 -54)"` 重写为同一几何。
- **配色与对比度**：`app.css` 浅色 `--muted` 由 `#64748B` 调深为 `#5B6B80`（在 `#F1F5F8` 上对比度 4.96:1，原 4.34:1），下拉箭头同步 `%235B6B80`；主按钮/麦克风/对讲麦克风渐变终点由 `#0D9488` 改为 `#0C7F77`（`#0F766E → #0C7F77`，白字最低对比度 4.86:1，原 3.74:1）；VoxTrans 新增蓝色品牌面：`.variant-voxnexus .topbar` 径向 `#1E3A8A → #0B172A`、`.brand-text p` `#BFDBFE`、`.about-brand` 浅色蓝渐变 `rgba(30,79,184,.08) → rgba(74,155,255,.16)`、深色 `rgba(74,155,255,.16) → rgba(11,26,58,.55)`，与蓝底图标呼应；其余按钮/选中态/开关保持青绿主色。
- **分段控件**：新增统一 `.seg`/`.seg .chip` 规则（容器 `--bg-soft`、圆角 13、内边距 3、间距 3，选中项主色填充 + 浅色白字/深色深字 `#06201E`），与 `.sub-tabs` 共用样式；`#themeChips` 改 `class="seg wide"`（外观主题），`#floatBgChips` 改 `class="seg"`（译文底色），替换原 `chips` 行内样式；翻译风格 chip 等保留原形态。
- **首页模型引导条**：`index.html` 首页操作区新增 `#modelGuide` 引导条（默认「尚未导入离线模型包 / 导入后即可开始本地离线翻译 / 去导入 →」），`app.css` 新增 `.model-guide*` 主色浅底样式；`app.js` 新增 `updateModelGuide()`（引擎 `ready`/`loading` 时隐藏；`error` 显示「推理引擎异常 / 去查看 →」；无 `currentModel` 显示「尚未导入离线模型包 / 去导入 →」；有模型未加载显示「模型尚未加载 / 加载本地模型后即可开始翻译 / 去加载 →」），在 `setEngineUI()` 末尾调用；新增 `goToModelSettings()` 切到设置页并 80ms 后平滑滚动到离线模型包卡或 `#engineCard`，`#modelGuide` 与顶栏 `#enginePill` 点击均走同一入口。
- **悬浮按钮角标避让**：`FloatingBallView.onDraw` 在 DONE/EMPTY/ERROR 角标弹出期间按 `badgeScale` 计算 `glyphScale = 1 - 0.08·t`、左上偏移 0.4dp·t 绘制「译」字，角标出现时「译」字缩至 92% 让位；IDLE/BUSY 保持原居中字号，状态机/手势/触摸区域未改。
- **验证**：`node --check`（`app.js`/`ocr.js`/`scripts/smoke/check_ui.js`）通过；无头 Chrome 模拟 Android 桥双版本校验 `UI CHECK OK`（浅色 `--muted:#5B6B80`、主按钮渐变终点 `rgb(12,127,119)`、Vox 顶栏 `rgb(30,58,138)` / 副标题 `rgb(191,219,254)` / 关于卡蓝色品牌块、`.seg`/`.seg wide` 选中态、引导条三态文案与点击切页滚动、就绪时引导条隐藏且胶囊显示「本地引擎就绪」、360dp 无横向溢出且 6 个 dock 标签无截断、无 JS 错误）；无头预览确认新图标在 66dp 安全圆/圆形遮罩/48px 下不被裁切且方圆有别、悬浮译文底色分段正常；JVM 单测双 flavor 各 96 项、`lintHymtDebug lintVoxnexusDebug` 通过；`scripts/build-and-sign.ps1` 通过；APK 内 `app.css` 含 `#0C7F77`/`#5B6B80`/`.seg`/`.model-guide` 且无 `#4F53D8`，`aapt2 dump xmltree` 确认两 APK `ic_launcher_foreground` 均含 pivot (54,54) 与 scale 0.94，`aapt2 dump badging` 确认 1.11.10(52) / 1.6.10(42)，16 KB zipalign 与 apksigner 校验通过。
- **产物**：`dist/HyTrans-1.11.10-debug.apk`（SHA-256 `a4dbc91d6ebe83c825ba358b093b7ad3075a98233ab6cdd408c27391d6cc116a`，94,713,359 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.10-debug.apk`（SHA-256 `4112402f457a270a88d903737d767285bcd47e383a06f547f7a5da8bb81ae9c2`，141,603,840 字节 ≈ 135 MiB）；本次无 ADB 设备连接，真机桌面圆形遮罩图标、冷启动、首页引导条点击滚动与悬浮按钮角标让位效果待安装确认。
- **后续（v1.11.11 / v1.6.11）**：两个版本的程序界面配色完全统一为青绿色系，移除 VoxTrans 蓝色品牌面，详见 4.31。

### 4.31 程序界面配色全统一青绿：移除 VoxTrans 蓝色品牌面（v1.11.11 / v1.6.11）
- **需求**：主程序与程序配色全部统一成青绿色系，取消上版按版本区分的蓝色品牌面。
- **改动**：`app.css` 删除 `.variant-voxnexus .topbar` 径向蓝光 `#1E3A8A → #0B172A`、`.variant-voxnexus .brand-text p` 副标题 `#BFDBFE` 及 `.variant-voxnexus .about-brand` 明/暗两套蓝色渐变（`rgba(30,79,184,.08) → rgba(74,155,255,.16)`、`rgba(74,155,255,.16) → rgba(11,26,58,.55)`）；两个版本共用同一套青绿色系：顶栏 `#115E59 → #0B172A`、副标题 `#A7F3D0`、关于卡品牌块 `rgba(15,118,110,.09) → rgba(20,184,166,.16)`（深色 `rgba(45,212,191,.15) → rgba(12,30,49,.55)`）、主按钮/选中态/开关青绿不变。图标仍按版本区分底色并保留已确认的造型协调（HyTrans 绿色底 / VoxTrans 蓝色底、HH 圆角方形 H / Vox 圆形 V）。
- **验证**：无头 Chrome 双版本校验 `UI CHECK OK`（VoxTrans 顶栏 `rgb(17,94,89)`、副标题 `rgb(167,243,208)`、关于卡品牌块 `15,118,110/20,184,166`，且与 HyTrans 计算样式完全一致；深色 Vox 顶栏仍为 `rgb(17,94,89)`、关于卡品牌块含 `45,212,191`；其余 v1.11.10 校验项保持通过）；JVM 单测、Lint、`scripts/build-and-sign.ps1` 通过；APK 内 `app.css` 不再含 `#1E3A8A`/`#BFDBFE`/`30, 79, 184`/`74, 155, 255` 蓝色品牌面规则，`aapt2 dump badging` 确认 1.11.11(53) / 1.6.11(43)，`verify-release.sh` 通过。
- **产物**：`dist/HyTrans-1.11.12-debug.apk`（SHA-256 `88eaf876e4194f8cb6743ef6a6b5a44d78f47578c048c794eb378aabf26be408`，94,713,359 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.12-debug.apk`（SHA-256 `7343650fd4f166beef33ea4edbdeaa4447fb8aa40652f2d962d03ad4f8fce029`，141,603,840 字节 ≈ 135 MiB）；本次无 ADB 设备连接，真机 VoxTrans 青绿界面效果待安装确认。
### 4.32 双品牌配色：HyTrans 墨玉青 + VoxTrans 钴蓝（v1.11.12 / v1.6.12）
- **需求**：用户否定“统一绿”和“仅 Vox 品牌面变蓝”，要求按品牌设计能力为 HyTrans / VoxTrans 分别设计完整色调——主图标底色不同，程序界面（主色、顶栏、按钮、选中态、关于卡、悬浮按钮、系统栏等）也采用与各自图标对应的色调，配色符合程序功能定位且美观。
- **品牌方案**：
  - **HyTrans = 墨玉青（Jade）**，定位旗舰全能、沉稳耐读：绿底图标（薄荷青气泡 + 深绿描边 + 圆角方形 H 角标）；浅色暖纸底 `#F4F6F2`、卡面纯白、主色 `#0B6B59`、辅色 `#16A085`、主按钮 `#0E7A66→#085546`、顶栏径向 `#0F7060→#0A3B33→#07211C`、副标题 `#A6E8D7`、开关关态轨道 `#C9D6CF`；深色深林底 `#071411`、卡面 `#0E211C`、主色 `#3DD6B7`、辅色 `#7CE9D2`、顶栏 `#0C4A3F→#07211C→#051713`。
  - **VoxTrans = 钴蓝（Cobalt）**，定位轻量迅捷、清透利落：蓝底图标（银蓝气泡 + 深蓝描边 + 圆形 V 角标）；浅色冷瓷底 `#F2F5FB`、卡面纯白、主色 `#1F55D8`、辅色 `#3E8BFF`、主按钮 `#2A63E8→#1642B4`、顶栏径向 `#1E55CC→#0A2352→#071A3B`、副标题 `#B9D4FF`、开关关态轨道 `#C6D4EA`；深色午夜底 `#061020`、卡面 `#0C1B33`、主色 `#77ACFF`、辅色 `#A5C8FF`、顶栏 `#1B4CC0→#081B42→#061430`。
  - 图标造型保持既有设计（龙猫气泡 + H/V 字幕角标，0.94 收进 66dp 安全圆），仅底色与配套前景色沿用对应品牌（HH 绿底 / Vox 蓝底），冷启动背景同步；两版本浅/深色关键文字对比度脚本核算均 ≥4.5:1（HH muted/bg 6.07、白字/grad 5.26/8.76、ink/soft 9.09；Vox muted/bg 5.89、白字/grad 5.19/8.49、ink/soft 9.13；深色 on-primary/primary HH 9.29、Vox 8.15）。
- **改动**：`app.css` 全量令牌化，`:root` / `html[data-theme="dark"]` 为墨玉青，`body.variant-voxnexus` 与 `html[data-theme="dark"] body.variant-voxnexus` 覆盖为钴蓝，所有硬编码 teal 改为 `--primary*`/`--primary-rgb`/`--primary-grad-start/end`/`--topbar-*`/`--switch-off`/`--on-primary-solid` 等变量；`app.js applyTheme()` 按版本写 `theme-color`（HH `#07211C` / Vox `#071A3B`）与 WebView 底色；新增 `src/hymt/res/values/colors.xml` 与 `src/voxnexus/res/values/colors.xml`（`brand_topbar`/`brand_accent`/`brand_bg_light|dark`/`brand_ball_top|mid|bottom`/`brand_panel*`），`styles.xml`、`MainActivity`（状态栏/导航栏/根容器/WebView 初始底色）、`FloatingBallView`（悬浮球渐变）、`FloatingOverlay`（长按设置面板与完整译文弹窗）均改读 flavor 品牌色。悬浮按钮仍为圆角方形「译」按钮，随品牌取青绿/钴蓝渐变。
- **验证**：无头 Chrome 双版本校验 `UI CHECK OK`（HY/Vox 浅深色 muted/primary/bg/theme-color/主按钮渐变/顶栏/副标题/关于卡渐变与 360dp/引导条/分段控件断言）；`audit2\` 33 张全页面截图（HH 24 + Vox 9）与 `brand_v11112.png` 双品牌色板预览目检：HH 墨玉青暖纸底、Vox 钴蓝冷瓷底，顶栏/主按钮/芯片/分段/关于卡/悬浮窗均各自一致且明显区分；`test`（双 flavor 各 96 项）、`lintHymtDebug`/`lintVoxnexusDebug`、`scripts/build-and-sign.ps1` 通过。
- **产物**：`dist/HyTrans-1.11.12-debug.apk`（SHA-256 `88eaf876e4194f8cb6743ef6a6b5a44d78f47578c048c794eb378aabf26be408`，94,713,359 字节 ≈ 90 MiB）、`dist/VoxTrans-1.6.12-debug.apk`（SHA-256 `7343650fd4f166beef33ea4edbdeaa4447fb8aa40652f2d962d03ad4f8fce029`，141,603,840 字节 ≈ 135 MiB），均 zipalign 16KB 对齐并调试签名。
### 4.33 VoxTrans 雾海蓝：钴蓝收敛为低饱和蓝色，缓解大面积视觉疲劳（v1.11.13 / v1.6.13）
- **需求**：用户认可 v1.11.12 双品牌方向、满意 HyTrans 墨玉青，但指出 VoxTrans 蓝色仍有提升空间——大量使用蓝色带来视觉疲劳，并要求继续优化配色细节。
- **问题分析**：v1.11.12 的钴蓝在 VoxTrans 中同时铺在顶栏（高饱和径向 `#1E55CC→#0A2352`）、整宽主按钮（`#2A63E8→#1642B4`）、分段/芯片选中态、浅蓝引导卡（`#E3ECFF`）、泛蓝页面底（`#F2F5FB`）与底部导航选中态，且多处叠加蓝色投影，形成整屏高饱和蓝，阅读时刺眼；页面底、卡片、边框也都带明显蓝味，缺少中性留白。
- **方案：雾海蓝（Mist Sea）**，保留蓝色识别与蓝底图标，但降低饱和度并把大面积改为中性冷灰：
  - 浅色：页面底 `#F2F5FB → #F3F5F7`、`--bg-soft #E4EBF8 → #E7ECF1`、`--card-2 #F5F8FE → #F7F9FB`、`--line #D9E3F3 → #DCE3EA`、`--text #0E1A33 → #14202E`、`--muted #4E5F7E → #536479`、`--switch-off #C6D4EA → #C7D0DA`；主色 `#1F55D8 → #1E5F94`（低饱和钢蓝）、辅色 `#3E8BFF → #5C9BC8`（雾蓝）、`--primary-soft #E3ECFF → #E1EDF6`、`--primary-ink #16358F → #134263`；主按钮 `#2A63E8→#1642B4 → #2C74A8→#1A4E7A`、顶栏 `#1E55CC→#0A2352→#071A3B → #20527A→#102A42→#0A1C2C`、副标题 `#B9D4FF → #B6D6EB`、`--brand-bg #0A2352 → #0C2438`；阴影改中性冷灰蓝 `rgba(18,36,56,.09/.06)`；下拉箭头色 `#4E5F7E → #536479`。
  - 深色：`--bg #061020 → #0A1118`（中性深灰蓝）、`--bg-soft #0A172C → #111A24`、`--card #0C1B33 → #141E29`、`--card-2 #122746 → #1A2735`、`--text #E8F1FF → #E8EEF4`、`--muted #8EA6CC → #93A5B7`、`--line #1C3358 → #253444`、`--primary #77ACFF → #6FB4E4`、`--primary-2 #A5C8FF → #9CCBEA`、`--primary-soft #0F2B58 → #12324A`、`--primary-ink #C2DBFF → #BFE0F5`、`--on-primary-solid #041226 → #06202F`、顶栏 `#1B4CC0→#081B42→#061430 → #1D4C72→#0F2639→#0A1A28`、`--brand-bg #0A2352 → #0E263A`、`--switch-off #2A4166 → #2B3C4E`、`--nav-bg rgba(12,27,51,.96) → rgba(20,30,41,.96)`。
  - 细节收敛：新增 `.variant-voxnexus` 覆盖——主按钮投影 `.28 → .20`、芯片 `.25 → .18`、分段 `.26 → .18`、麦克风投影 `.35/.14 → .26/.12`，离线模型包卡片渐变 `var(--primary-soft) → rgba(var(--primary-2-rgb), .12)`；实心蓝收敛为只用于主操作、选中项与关键强调，绿色仅保留为“就绪/推荐”语义色。
  - 原生层：`src/voxnexus/res/values/colors.xml` 全量更新（`brand_topbar #0C2438`、`brand_accent #1E5F94`、`brand_bg_light #F3F5F7`、`brand_bg_dark #0A1118`、`brand_ball_top|mid|bottom #B7D9F0/#5C9BC8/#1E5F94`、`brand_panel #F40F2335`、`brand_panel_option #173041`、`brand_panel_selected #1E5F94`、`brand_panel_accent #B7D9F0`、`brand_panel_divider #22405A`）；`app.js applyTheme()` 的 Vox `theme-color #0C2438`、WebView 底色 `#F3F5F7`/`#0A1118`；`FloatingBallView` 注释同步。
  - HyTrans 墨玉青全部令牌与 v1.11.12 完全一致，未作改动；图标造型、H/V 角标、启动页均未改动。
- **验证**：对比度脚本全量 ≥4.5:1（Vox 浅色 muted/bg 5.54、muted/card 6.06、白字/gradStart 5.04、白字/gradEnd 8.70、白字/primary 6.73、primary/soft 5.66、ink/soft 8.88、副标题/顶栏 5.42；深色 on-primary/primary 7.43、primary/card 7.47、primary/bg 8.43、muted/card 6.66、muted/bg 7.51、ink/soft 9.61）。无头 Chrome `ui_v11113_check.js` 输出 `UI CHECK OK`（HH 断言沿用旧值全部通过，证明绿色未变；Vox 新值 muted/primary/bg/theme-color/主按钮渐变/顶栏/副标题/关于卡/深色 primary/bg/顶栏/关于卡 全部通过）。`audit3\` 33 张全页面截图与 `brand_v11113.png` 双品牌色板预览目检：Vox 页面回归中性冷灰白 + 钢蓝重点，顶栏/主按钮/分段/引导条/关于卡/深色页均克制统一，不再满屏高饱和蓝；HH 截图与 v1.11.12 一致。`test`（双 flavor 各 96 项）、`lintHymtDebug`/`lintVoxnexusDebug`、`scripts/build-and-sign.ps1`、`scripts/verify-release.sh` 通过。
- **产物**：`dist/HyTrans-1.11.13-debug.apk`（SHA-256 `78f5f24be6814eb20d2a123dde28e3f1435f6f2914d75e614667cf8d1343aabe`，94,713,359 字节 ≈ 90 MiB，内容为未改动的墨玉青 HyTrans，仅版本号递增）、`dist/VoxTrans-1.6.13-debug.apk`（SHA-256 `5ca9271bd5631e69f38d632a250997fbab0ca234a72c1d4d77f0ac6c99497832`，141,603,840 字节 ≈ 135 MiB），均 zipalign 16KB 对齐并调试签名。
### 4.34 v1.12.0 / v1.7.0 功能升级：悬浮翻译排版、去历史与对照视图、文档增强、局域网增强

- **悬浮翻译（六项 + 回归集）**：
  - 可读性下限与语义分类：新增 `FloatingSemantics`（Kind/优先级/最小字号/限宽/邻近距离上限）；`FloatingTypography` 提升为正文 9.5sp、首选 9.0sp、标签 8.5sp、紧急 7.5sp（取代旧 5.5sp/4.5sp）；`AdaptiveLayout` 接受语义优先级排序。
  - 两次规划：`TranslationRenderer.renderAll(String[])` 先 Pass 1 按优先级占位，再 Pass 2 最多两轮局部重排修复，总代价不降则回滚；保留 `reservedPanels` 全局避让。
  - 归属标示：新增 `BubbleOwnership`；`OverlayLayout.Block` 携带 `text/sourceRect` 等字段；`Panel` 记录 `side/tag/fontSp/targetSp/movedPx/minReadableSp/accentColor/haloColor`；`FloatingOverlay` 三遍绘制归属连线与原文框光晕、译文位图、同号圆形角标及截断「…」。
  - 两阶段流水线与滚动失效：`FloatingTranslateService` 先逐块收集译文再一次 `renderAll` 替换；`ScreenCapturer.peekLatestFrame()` + `FrameChangeDetector`（亮度网格 diff ≥0.055、首延迟 1.6s、每 900ms 检查、连续 2 次变化清除旧译文并提示重译；掩码排除悬浮球/浮层）。
  - 指标与门禁：`FloatingLayoutMetrics` 输出 complete/truncated/nearby/readable 率、平均字号/收缩/偏移与 JSON；门禁 `readableRate≥0.90`、`truncationRate≤0.25`、`nearbyRate≤0.50`、`minFontSp≥7.5`；新增 `FloatingLayoutRegressionTest` golden 回归集。
- **去掉翻译历史 + 原文/译文对照**：删除历史页/底部入口/读写逻辑，清理旧 `hytrans.history.v1`；输出卡新增「仅译文 / 原文对照」分段，按段落与句末标点切分并做句数/段落数/比例/整段四级对齐；清空输入同步清空对照。
- **文档翻译增强**：`DocxRewriter` 优先回写原 DOCX（保留样式、列表编号、表格、页眉页脚、图片等部件；双语追加带原文 `pPr`（去 `numPr`）与首 run `rPr` 的译文段）；`DocTaskService` 前台任务（20MB / 80 万字上限，切后台继续翻译，通知进度）；前端段落单元切分、失败段重试一次并保留原文、TXT/DOCX 均支持仅译文/双语导出；新增 `DocxRewriterTest` 4 项。
- **局域网增强**：`LanConfig` 可选 API Key（默认关闭；`ht_` + 28 位随机、常量时间比较）；`LanGateway` 鉴权（Bearer / X-API-Key）、每 IP 240 次/分钟限流、公开 `/openapi.json`、Vox `/v1/chat/completions` 翻译包装（显式 target/source → system 指令 → 字符集源语言推断，剥离指令外壳，`X-Translation-Source/Target`）、统一错误 `{code,type,message,retryable}` 与 `Retry-After`/`retryAfterMs`；WebUI 重写（状态胶囊、API Key 卡片、折叠风格/术语表、自动重试、API 示例、移动端适配）；新增 `LanGatewayTest` 5 项、更新 `check_server.js`。
- **验证**：`node --check`（app.js / ocr.js / serverweb/app.js / check_server.js）通过；`test`（双 flavor 各 115 项，含新增 `LanGatewayTest` 5 项与 `FloatingLayoutRegressionTest`）、`lintHymtDebug lintVoxnexusDebug` 通过；无头 Chrome 双版本 `UI CHECK OK`（无历史残留、对照视图对齐行、文档双语导出控件、LAN API Key 控件；截图 `audit4\`）；`scripts/build-and-sign.ps1`、`scripts/verify-release.sh` 通过。
- **产物**：`dist/HyTrans-1.12.0-debug.apk`（SHA-256 `c0144a9554906ed15b1f58140f003f65c66c5d346a594e8c9a96d4cfc30b504d`，94774799 字节）、`dist/VoxTrans-1.7.0-debug.apk`（SHA-256 `30b42510c8517987cfb2e9f286e95d9fe0752173ea243f33ebc7ef2d70287491`，141665280 字节）。
- **真机验证（2026-12-28，Lenovo TB710FU / SM8650Q 骁龙 8 Gen 3 / Android 17）**：两个 APK 已推送 `/sdcard/Download/` 并覆盖安装，版本确认为 HyTrans 1.12.0(56) / VoxTrans 1.7.0(46)。
  - `server` 冒烟：HyTrans 24/24、VoxTrans 27/27 全过（`/health`、`/openapi.json`、模型/翻译/SSE/超长/错误结构、HyTrans chat 直通、Vox chat 翻译包装与 `X-Translation-Target/Source`、WebUI 可选鉴权元素、切后台、停止拒连；端口 8080/8081）。
  - `ui` 冒烟：双版本均通过（无历史入口、5 个底部导航、`#outViewChips`、`#docExportModeChips/#btnDocExportDocx`、`#lanApiKeyToggle/#lanKeyBox`、品牌图/关于卡/QNN 行等）；`translate` 冒烟双版本通过（HyTrans 约 0.3s / 35.3 tok/s，VoxTrans 约 0.9s / 46 字）；`intercom` 冒烟双版本通过（HyTrans 3.1s、VoxTrans 1.0s）；`runtime` 冒烟双版本通过（HyTrans 后端 `hexagon`，Vox 后端 `voxnexus`，OCR 预热/释放与忙标志正常；两组 ASR 预热因系统可用内存未达 1GB 阈值按设计跳过）。
  - 真机附加验证（CDP + 实际 HTTP）：双版本对照视图真实翻译（中→英，行内原文/译文对齐）、文档两段翻译流程（结果正确、无失败段）、可选 API Key 全链路（生成 `ht_`+28 位密钥、`/health authRequired=true` 且不泄露密钥、无密钥/错密钥 401 `authentication_error`、Bearer 与 `X-API-Key` 均 200、`/v1/translate` 401→200、重新生成后旧密钥 401/新密钥 200、设置页开关与密钥框同步、关闭保护后免鉴权 200）均 20/20 通过。
  - 悬浮翻译真机验证（HyTrans，MediaProjection 单应用共享 VoxTrans 首页，截图翻译为英文）：OCR 识别 20 块，`layoutMetrics` 输出 `total=20, complete=20, truncated=0, nearby=0, readable=20, completeRate=1.0, readableRate=1.0, minFontSp=9.5, avgFontSp=17.99, avgShrinkRatio=0.972, avgShiftPx=84.9`；切换页面后滚动/内容变化监测命中并自动清除旧译文（日志 `stale overlay cleared diff=0.2005`，状态恢复 `hasTranslation=false/count=0`）；验证截图仅存于本地，不随仓库发布。
  - 冒烟脚本同步修正：`check_ui.js` 底部导航数 6→5 并新增无历史/对照视图/文档双语导出/LAN API Key 断言；`check_intercom.js` 注入前显式置 `intercom.phase='listening'/side='B'`（否则 `handleIntercomAsrResult` 按取消兜底直接 return）。两个脚本修正后双版本真机均退出码 0。
- **待真机补测**：DOCX 的 SAF 原位回写/双语导出（需文件选择器交互）与长文档后台通知进度；悬浮翻译在更多应用/横竖屏/RTL/密集文本场景以及 VoxTrans 悬浮翻译实测；局域网真实局域网跨设备访问可选 API Key 与 WebUI 浏览器交互（本轮经 adb forward 验证 API 与静态页）。

### 4.35 v1.12.1 / v1.7.1 悬浮翻译同级字号统一

- **问题**：v1.12.0 每块按自身 OCR 字高独立取目标字号（基准 0.85~1.25 倍）并各自收缩到类型下限，同一层级的正文/按钮/标签会因 OCR 框抖动或覆盖区域差异出现明显大小差异（实机 20 块中最低 9.5sp、平均 18sp），整屏显得杂乱。
- **三级统一字号**：`FloatingTypography` 新增 `Level { TITLE, BODY, SECONDARY }`，标题级 = `TITLE`；正文级 = `BODY / LIST_ITEM / TABLE_CELL / BUTTON`；辅助级 = `LABEL / CAPTION`。`initialLevelSp(level, baseSp)` 生成三级统一字号：标题约 1.22× 基准且至少高出正文 2sp（封顶 24sp）、正文 = 基准（下限 9.5sp）、辅助约 0.86× 且至少低于正文 1sp（下限 8.5sp）；同级所有块共享同一目标字号。
- **同级共识与收缩下限**：`TranslationRenderer.renderAll` 在 Pass 1 前最多 3 轮预排；`FloatingTypography.consensusSp` 取该级完整放入字号 25 分位，若低于当前目标 93% 则将整级目标统一下调到该分位（下限为初始字号 78% 与类型下限取大），再整级重排；`peerFitFloorSp` 将同级完整展示的收缩下限设为共识字号的 90%（与类型下限取大），低于下限时走附近气泡或带省略号的截断预览，不再静默缩成同级一半大小。
- **指标与门禁**：`FloatingLayoutMetrics` 新增 `peerSpread`（按三级分别统计完整面板 max/min 字号，取最大相对差 `(max−min)/max`），写入 `layoutMetrics` JSON；回归门禁增加 `peerSpread ≤ 0.12`。
- **单测**：`AdaptiveLayoutTest` 新增 2 项（三级映射与全基准范围层级差；共识触发、78% 绝对下限、90% 收缩下限）、`FloatingLayoutRegressionTest` 新增 1 项（同级相近通过、18 vs 11.5 混排被门禁拦截）、`FloatingTranslateLogicTest` 更新字号换算断言；双 flavor 各 118 项通过。
- **验证**：`node --check`、`lintHymtDebug lintVoxnexusDebug`、无头 UI `UI CHECK OK`、`scripts/build-and-sign.ps1`、`scripts/verify-release.sh` 通过。
- **产物**：`dist/HyTrans-1.12.1-debug.apk`（SHA-256 `cb56cf993d4d9b4fd801d356ebc543b033ffd70d94b4672b91f0acc10ca0e267`，94774799 字节）、`dist/VoxTrans-1.7.1-debug.apk`（SHA-256 `32b23175dabe7c2217739645a4800f39fce2a8692949c5496c745f0df667753a`，141665280 字节）。

### 4.36 v1.12.2 / v1.7.2 悬浮翻译保底字号不再绕过同级收缩下限

- **问题**：骁龙真机 HyTrans 1.12.1（23 块）实测 `peerSpread=0.553` 高于 0.12 门禁，`minFontSp=8.77`、`avgFontSp=19.47`。定位 `TranslationRenderer.fitWithFallbackFloor`：当覆盖区高度连同级收缩下限的一行都放不下时，用 `EMERGENCY_MIN_SP=7.5` 保底字号重排后按「高度是否在框内」决定 `truncated`，使 8.77sp 小框被当作完整展示，绕过同级字号统计并与同级约 19.6sp 形成反差。
- **修复**：凡进入保底字号路径一律 `em.truncated = true`，不再计入完整展示与 `peerSpread`；Pass 2 仍优先尝试附近气泡（同级完整字号 + 同号归属标记），无空间时保留带省略号的截断预览与长按全文。正常字号与附近气泡路径不变。
- **真机验证（骁龙验证机，HyTrans 1.12.2，24 块）**：`total=24, complete=24, truncated=0, nearby=3, readable=24, minFontSp=16.89, avgFontSp=19.87, avgTargetSp=20.06, avgShrinkRatio=0.990, peerSpread=0.100, avgShiftPx=114.0`，全部门禁通过（`peerSpread ≤ 0.12`、`nearbyRate=0.125 ≤ 0.50`、`readableRate=1.000 ≥ 0.90`）；同级字号相对差由 1.12.1 的 0.553 降至 0.100，近旁气泡与主体面板字号一致。天玑验证机 安装 VoxTrans 1.7.2(48) 成功（按要求不测试）。
- **自动化**：`test` 双 flavor 各 118 项、`lintHymtDebug lintVoxnexusDebug`、`node --check`、无头 UI `UI CHECK OK`、`scripts/build-and-sign.ps1`、`scripts/verify-release.sh` 通过。
- **产物**：`dist/HyTrans-1.12.2-debug.apk`（SHA-256 `cbb5fb55e1b5a111ad1aab7201f371becc5b202140fc46a102750a7ad9f2ff93`，94774799 字节）、`dist/VoxTrans-1.7.2-debug.apk`（SHA-256 `10212e2cf89f3bfed6ffd5544400a7a212f469ed35179af08e2a1d3672a4f7a1`，141665280 字节）。
### 4.37 v1.12.7 / v1.7.7 悬浮翻译原位覆盖重构与 OCR 去噪

- **目标**：用户明确拒绝把译文移到附近气泡并画归属角标/连线，要求真正的原位覆盖，且标题/正文/辅助三级字号彼此接近、同级字号一致。
- **实现**：
  - `TranslationRenderer` 删除 nearby 主路径调用（`findNearbyPlacement` 保留但不再参与排版）；`computePlacement` 改为普通核心区完整候选 → `tryInlinePlacement` 原位扩张 → 核心区截断候选 → `forceCoreFallback` 原位精确框截断兜底。
  - `tryInlinePlacement` 分两阶段：紧贴核心区（仅把安全间距收紧为 0，不覆盖其他原文）与开放核心区（只避让已占面板，允许少量侵入他块原文框但硬限制 `maxSourceOverlapRatio ≤ 0.28`、`overlapsReserved` 过滤）。
  - 三级字号收敛：`TITLE_SCALE 1.22→1.10`、`SECONDARY_SCALE 0.86→0.92`；`title=max(body*1.10, body+1.5)`、`secondary=min(body*0.92, body-1.0)`，保持层级顺序且比例差 <1.30。
  - 短标签横向扩张：compact/TITLE 上限 `max(src.width*3.4, src.width+6*targetPx)`（受 oneLine 与屏幕宽约束），LIST_ITEM 2.4×；`Bluetooth`、`Wallpaper and Theme Style` 等整词单行。
  - OCR 去噪：`OcrBlockGrouper` 先合并同基线小间距碎片（≤0.60 行高、中心对齐、兼容小字号徽标框），再按段落合并；`FloatingTranslateService` 跳过状态栏内 OCR 行，`isLikelyIconNoise` 过滤单字符/方形/小框/低置信度图标误识别（如「川」「8」）。
  - 指标与测试：`FloatingLayoutMetrics` 新增 `inPlace`/`inPlaceRate`，JSON 输出同名新字段，回归门禁 `inPlaceRate ≥ 0.95`；单测新增同基线碎片/徽标合并、图标噪声过滤、全部位移反例拦截等，双 flavor 各 122 项通过。
- **真机验证**：骁龙验证机、HyTrans 1.12.6（与 1.12.7 仅差调试日志移除）系统设置页 29 块：`complete=29, truncated=0, nearby=0, inPlace=29, readable=29, inPlaceRate=1.000, minFontSp=18.68, avgFontSp=20.24, avgTargetSp=20.38, peerSpread=0.037`；HyTrans 主页面 21 块：`complete=21, truncated=0, nearby=0, inPlace=21, inPlaceRate=1.000, peerSpread=0.046`。截图确认无气泡、无角标连线、状态栏与图标单字噪声不再生成面板，SSID 与频段徽标合并为整行面板。
- **交付**：`dist/HyTrans-1.12.7-debug.apk`（SHA-256 `62e942a1cc11f20706174002682526e498226df156054939f7eb2bb594e73490`，94791183 字节）已安装骁龙；`dist/VoxTrans-1.7.7-debug.apk`（SHA-256 `e818fdce01faa0f297049aa8a042a06547a9b2b8f0335e603310a3db5eef0b72`，141681664 字节）已推送天玑安装（按要求不测试）。

### 4.38 v1.12.8 / v1.7.8 悬浮翻译 OCR 图标噪声、频段徽标与覆盖边界收口

- **实现**：
  - `OcrBlockGrouper.isLikelyIconNoise` 支持单拉丁字母图标噪声：小方框内单个字母（刷新图标→`C`、底部图标→`P`）即使高置信度也过滤；单个数字/CJK 仍仅在偏低置信度（`<0.86`）且小框时过滤。
  - 同基线碎片合并对 WLAN 频段徽标（`5G` / `2.4G` / `2.4G/5G`）放宽到间距 ≤1.10×行高、高度比 ≤3.0、中心差 ≤0.45×行高，减少 SSID 与徽标分块导致的末尾露出。
  - `TranslationRenderer.geomOf` 给 OCR 原框增加 2~5dp 外扩（按字高封顶并裁剪到屏幕内），覆盖字形抗锯齿边缘与圆角徽标描边。
- **自动化**：双 flavor 单测通过（新增 `grouper_mergesWideBandBadge`，扩展 `grouper_filtersIconNoise` 覆盖高置信单字母图标），`scripts/build-and-sign.ps1` 构建签名成功。
- **真机**：
  - 天玑验证机 / VoxTrans 1.7.8(54)：系统设置首页 22 块，`complete=22, truncated=0, nearby=0, inPlace=22, readable=22, completeRate=1.000, inPlaceRate=1.000, readableRate=1.000, minFontSp=16.13, avgFontSp=17.82, avgTargetSp=17.86, avgShrinkRatio=0.997, peerSpread=0.037`；译文面板干净无残影；残留头像图标误识为 `NU` 的小面板待后续过滤。
  - 骁龙验证机 / HyTrans 1.12.8(64)：系统设置页 26 块指标 `complete=26, truncated=0, nearby=0, inPlace=26, readable=26, inPlaceRate=1.000, readableRate=1.000, peerSpread=0.015, minFontSp=18.71`；WLAN 列表部分 SSID 行仍存在面板残影/边界显示问题，列为已知残留待后续处理。
- **交付**：`dist/HyTrans-1.12.8-debug.apk`（SHA-256 `9e4b8aacbb7f99bd37b70cef801ca54e7b0ab701c0d254eeaa9dad93ec64fccb`，94791183 字节）、`dist/VoxTrans-1.7.8-debug.apk`（SHA-256 `a44478f1e8e9878414d147ce021473f993863db785db9700ac99d557c40bafb2`，141681664 字节）；两台设备均已安装并核对版本号。
### 4.39 v1.12.9 / v1.7.9 悬浮翻译 P0 全部与 P1-5/6/8 修复

- **实现**：
  - OCR 成功分支残留 `addHistory` 异常修复；`AdaptiveLayout.coreRegion` 按所属分栏边界计算核心区，其他分栏同高块不再挡住本栏上下扩展；右对齐值列（`已开启/已关闭/查看` 等）按右缘锚定向左扩宽；4 层穿透悬浮窗叠加实现等效 0.9984 不透明；稳定帧与深浅底切换重绘保留。
  - 拉丁文字按词换行不硬拆、扩宽优先受限缩字兜底；图标误识单汉字（如 Wi‑Fi→「川」）过滤；目标英文时纯拉丁/数字/符号块保留原始像素不送模型；25~26 块批处理（每批 ≤6 条）带进度提示与 Toast 避让。
- **自动化**：双 flavor 单测 132 项通过（新增分栏核心区、图标噪声过滤、英文目标跳过回归）；`scripts/build-and-sign.ps1` 通过。
- **真机**：骁龙验证机 / HyTrans 1.12.9(65) / 横屏 3200×2000 / 系统 WLAN 设置页：`total=15, complete=15, truncated=0, nearby=0, inPlace=15, readable=15, completeRate=1.000, truncationRate=0.000, inPlaceRate=1.000, readableRate=1.000, minFontSp=18.71, avgFontSp=20.13, avgTargetSp=20.23, avgShrinkRatio=0.995, peerSpread=0.013, containerOverflow=0, sourceOverlap=0, midWordBreak=0, opaqueRate=1.000, windowAlpha=1.000, ocrMs=1722, translateMs=3833, layoutMs=62, totalMs=5617`；截图确认同级字号相近、不透明无重影、SSID 原样保留；触摸穿透正常。VoxTrans 1.7.9(55) 以相同源码构建，尚未在天玑真机测试。
- **交付**：`dist/HyTrans-1.12.9-debug.apk`（SHA-256 `0e9c7a645629f67dda39729bd346d37894453dcec7cea847f3cf3824f063fa17`，94823951 字节）、`dist/VoxTrans-1.7.9-debug.apk`（SHA-256 `de37206475f1029c4354523f1c6d6c34cff23f9c8e98145a194f131a5525a193`，141714432 字节）；HyTrans 已安装骁龙并验证。

## 5. 部署与模型目录注意事项

- **模型不随 APK 打包**，推荐通过 App 设置页「离线模型包」卡片「导入离线模型包」一次安装；也可放在 App 外部私有目录 `Android/data/<包名>/files/models/` 或通过「导入 GGUF（备用）」单个导入。
  - HyTrans：`/sdcard/Android/data/com.hytrans.app/files/models/`
  - VoxTrans：`/sdcard/Android/data/com.hytrans.vox/files/models/`
- **Android 15/16 FUSE 注意**：首次安装 App 后应先启动一次，让 App 自己创建 `files/models` 目录；若先用 adb shell 手动 `mkdir` 创建同名目录，部分设备上 App 可能列举不到其中文件（重启/重建目录后恢复）。推荐直接通过 App 导入，或先启动 App 再用 `adb push` 推入 App 创建的目录。
- SenseVoice 模型路径：`/sdcard/Android/data/<包名>/files/asr/{model.int8.onnx,tokens.txt}`；HyTrans 与 VoxTrans 各自独立目录，需分别导入。
- Parakeet 模型路径：`/sdcard/Android/data/<包名>/files/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf`；也可在设置页点击「下载外语模型」（hf-mirror）或「导入 GGUF」。
- Parakeet QNN 模型（仅 VoxTrans，骁龙 HTP v75）：`resources/models/parakeet_qnn/`（可由 `scripts/fetch-parakeet-qnn-model.sh` 获取）；将 4 个文件推到 `/sdcard/Download/` 后在 VoxTrans 设置页「Parakeet QNN → 导入 QNN」多选导入，文件会复制到内部 `files/parakeet_qnn/`；首次加载生成约 617 MB context 缓存，总计约 1.2 GB 内部存储。
- OCR 模型路径：`/sdcard/Android/data/<包名>/files/ocr/`，需要 `PP-OCRv6_det_small.onnx`、`PP-OCRv6_rec_small.onnx`、`ppocrv6_dict.txt`（可选 `ch_ppocr_mobile_v2.0_cls_mobile.onnx`）；也可在设置页「OCR 模型」点击下载（ModelScope，约 30 MB）或多选导入。
- 当前 APK 使用 debug 签名，仅用于内部安装测试；对外发布需另建 release keystore。

## 6. 已知限制
- VoxTrans：33 种语言、无术语表/风格、VoxNexus 许可有商业使用与再分发限制；不含 Hexagon NPU 后端。
- HyTrans：天玑平台无可用开放 NPU/GPU 加速路径，使用 KleidiAI CPU；骁龙 8 Elite/8 Elite Gen 5 的 HTP v79/v81 库已打包但未在对应真机验收。
- 系统 TTS 依赖设备自带引擎，当前测试机以中/英为主，其他语种可能回退默认语音。
- 文档翻译与长文本在低内存设备上并发加载大模型时可能触发系统回收（建议一次只加载一个翻译引擎）。
- OCR 为 CPU 推理且按检测框顺序拼接文本，不提供版面分析/表格还原；超长或低清图片先缩放到最长边 ≤1600 再识别，必要时可识别后手动编辑原文再翻译。
- VoxTrans Parakeet QNN：仅骁龙 SM8650/SM8635/SM7675（HTP v75）+ 已打包 QNN v75 运行库，其他平台（含天玑及 HTP v79/v81 等）继续 CPU 兜底；首次加载需约 12–28 秒生成 NPU 缓存且占用约 1.2 GB 内部存储；QNN 固定 10 秒输入窗口，长语音依赖现有 10 秒分块流式；QNN 库再分发需遵守 Qualcomm 许可；SenseVoice QNN、RapidOCRLite Vulkan 暂未实现，HyTrans 不启用 QNN。
- 模型包：APK 不再内置模型（约 90/135 MiB），首次使用需导入对应 FullPack（约 2.11 GB / 1.74 GB）；QNN 首次加载仍需 12–28 秒生成约 617 MB 缓存（仅首次）；模型包后续可扩展在线下载复用同一安装器。
