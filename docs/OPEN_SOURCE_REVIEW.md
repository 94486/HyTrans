# 开源许可审查报告（HyTrans / VoxTrans）

> 审查日期：2026-12-25　｜　范围：HyTrans 1.10.0（`com.hytrans.app`）与 VoxTrans 1.5.0（`com.hytrans.vox`）两个 APK 的运行时内容、随 FullPack/在线下载/可选导入分发的模型，以及仓库内复制的第三方源码。
> 说明：本文是工程合规审查记录，不构成法律意见；正式对外发布前请由发布方按上游许可证原文与实际分发物复核。

## 1. 审查范围与方法

- 解包 `dist/HyTrans-1.10.0-debug.apk`、`dist/VoxTrans-1.5.0-debug.apk` 核对 `lib/arm64-v8a/`、`assets/`、META-INF 与资源（当前 APK 内**不含**任何许可证文本文件）。
- 核对 `app/src/{hymt,voxnexus}/jniLibs/arm64-v8a/` 文件清单、`app/src/main/kotlin/com/k2fsa/sherpa/onnx/` 第三方 Kotlin API、`third_party/` JNI 包装。
- 运行 `./gradlew :app:dependencies --configuration voxnexusDebugRuntimeClasspath`：运行时仅 `org.jetbrains.kotlin:kotlin-stdlib:2.0.21` → `org.jetbrains:annotations:13.0`；无其他 Maven 运行时依赖（JUnit 仅测试期）。
- 核对 `resources/models/`、`resources/packs/`（两个 FullPack 的内容清单与 `build-model-packs.py`）、`resources/licenses/` 与 `resources/models/parakeet/` 内的许可/ NOTICE 文件。
- 对照 App 内设置页「关于」卡片与其「开源鸣谢」弹窗（`#licenseMask`）以及 `THIRD_PARTY_NOTICES.md` 的覆盖情况。

## 2. 组件清单与许可结论

完整清单与逐条义务见 `THIRD_PARTY_NOTICES.md` 第 2–5 节，摘要如下：

| 类别 | 组件 | 许可证 | 关键义务 |
|---|---|---|---|
| 运行时库 | Kotlin 标准库 2.0.21、JetBrains annotations 13.0 | Apache-2.0 | 提供许可副本、保留声明 |
| 引擎/原生库 | llama.cpp / ggml b13368 | MIT | 保留版权与许可声明 |
| 引擎/原生库 | KleidiAI v1.32.0 | Apache-2.0 | 许可副本、保留 NOTICE（如有） |
| 引擎/原生库 | OpenSSL 3.6.5（仅 HyTrans） | Apache-2.0 | 同上 |
| 引擎/原生库 | LLVM libc++（两版本） | Apache-2.0 with LLVM Exceptions | 同上 |
| 引擎/原生库 | sherpa-onnx 2.0.2（含 Kotlin API） | Apache-2.0 | 同上 |
| 引擎/原生库 | ONNX Runtime（sherpa-onnx 2.0.2 内置） | MIT | 保留声明 |
| 引擎/原生库 | transcribe.cpp v0.6.0 + ggml | MIT | 保留声明 |
| 引擎/原生库 | RapidOCRLite v5.0.0a18 | Apache-2.0 | 许可 + NOTICE（已归档） |
| 引擎/原生库 | VoxNexus MT 引擎 v0.1.3（仅 VoxTrans） | MIT | 保留声明（原文已归档） |
| 引擎/原生库 | Qualcomm QNN 运行库 2.51.0（仅 VoxTrans） | Qualcomm 专有许可 | 遵守 Qualcomm 条款，随附 NOTICE/LICENSE（已归档） |
| 模型 | Hy-MT3-1.8B（HyTrans-FullPack） | Apache-2.0 | Apache-2.0 原文随附 |
| 模型 | SenseVoiceSmall（两个 FullPack / 可在线下载） | **FunASR Model License v1.1** + 商用说明 | **注明出处与作者、保留模型名称**；已归档原文 |
| 模型 | VoxNexus-MT-0.6B（VoxTrans-FullPack） | VoxNexus MT Community License 1.0 + Gemma Terms | §5.2 署名、§4 注册、§5.1 随附与 NOTICE、营收门槛；细则见 `THIRD_PARTY_NOTICES.md` 第 5 节 |
| 模型 | Parakeet TDT 0.6B v3 CPU GGUF / QNN（两个 FullPack / 可在线下载） | CC-BY-4.0 | 署名 NVIDIA、标注修改（handy-computer 量化）、许可链接、保留 NOTICE |
| 模型 | PP-OCRv6 small / PP-OCRv4 mobile cls（两个 FullPack / 可在线下载） | Apache-2.0 | 许可 + NOTICE（已归档） |
| 模型（可选） | Huihui-HY-MT1.5-1.8B-abliterated（不在 FullPack） | 以原仓库为准（未核实） | 用户自行导入；发布前需核对上游许可 |
| 自有代码 | HyTrans / VoxTrans | MITNC-1.0（source-available） | 根目录 `LICENSE`，排除 Anthropic 及其关联方与 Claude 等产品 |
| 字体/图标 | 无第三方字体/图标库 | — | 自制内联 SVG / Android 矢量图 |

## 3. App 内展示落地

| 展示位置 | 内容 | 说明 |
|---|---|---|
| 关于卡片本体 | 软件名称（关于 HyTrans / 关于 VoxTrans）、版本号、作者「略懂的大龙猫」、开源地址 `https://github.com/94486/HyTrans`（可点击）、开源协议 `MITNC-1.0（MIT + NO CLAUDE License）`、内存与「开源鸣谢 / 复制诊断信息」入口 | 关于卡片只体现本软件信息，不展示第三方许可内容 |
| 关于卡「开源鸣谢」按钮 → `#licenseMask`（两版本共用 HTML，按 `[data-only]` 过滤当前版本条目） | 按「翻译模型 / 语音与 OCR 模型 / 推理引擎与原生库」三组，每条只列**模块名称与开源许可协议**；VoxNexus-MT-0.6B 条目保留主色加粗 `Powered by VoxNexus` | 左对齐、固定标题栏 + 独立滚动区；HyTrans 不显示 VoxNexus/QNN 条目，VoxTrans 不显示 Hy-MT3/KleidiAI/OpenSSL 条目；不含来源链接、义务说明与许可全文 |
| 关于卡「复制诊断信息」 | 版本/设备/引擎/模型/日志尾部 | 不含许可文本 |

**不放进 App 的内容**：许可全文、注册表单/链接列表、完整合规条款对照、体积较大的通用 Apache-2.0 文本。App 只做本软件协议/地址展示、第三方模块名称与许可协议展示以及必要的 `Powered by VoxNexus` 署名；FunASR / CC-BY-4.0 的出处、作者与修改署名随 `LICENSE`/`NOTICE` 与 `THIRD_PARTY_NOTICES.md` 承载。

## 4. 审查发现与已处理项

1. **SenseVoiceSmall 许可标注不准确**：原文档与 App 弹窗写「以原仓库许可为准」。官方模型页（`iic/SenseVoiceSmall`）标注为 **`funasr-model-license-v1.1`（FunASR Model License v1.1）**，允许商用/再分发，但要求注明出处与作者并保留模型名称，建议署名 `SenseVoiceSmall by FunAudioLLM / FunASR, Alibaba Group`。已更新 App 鸣谢与全部文档，并新增 `resources/licenses/funasr-sensevoice/{MODEL_LICENSE,NOTICE}`（原文取自 FunASR 官方仓库 `MODEL_LICENSE`，`resources/SHA256SUMS` 同步为 36 项）；署名随 FullPack 的 NOTICE 与 `THIRD_PARTY_NOTICES.md` 承载。
2. **App 鸣谢遗漏组件**：原弹窗缺少 RapidOCRLite、PP-OCRv6/PP-OCRv4 模型、Kotlin 标准库/JetBrains annotations；已全部补入并按类别分组，同时拆分为每条「模块名称 + 许可协议」一一对应。Huihui 可选模型不在 APK/FullPack 引入范围，仅保留在 `THIRD_PARTY_NOTICES.md` 第 3 节。
3. **Parakeet CC-BY-4.0 署名不完整**：补充量化修改方 `handy-computer`（GGUF 转换/量化）与 NOTICE 指向；CPU GGUF 与 QNN 两个分发形态均覆盖，署名随 `resources/models/parakeet/{LICENSE,NOTICE}` 分发。
4. **VoxNexus 署名位置**：按 §5.2 展示 `Powered by VoxNexus`，不侵入翻译主界面；许可全文不随 APK 打包。署名与许可名称统一放在「开源鸣谢」弹窗的 VoxNexus-MT-0.6B 条目中，避免关于页重复堆叠许可说明。
5. **Qualcomm QNN 措辞**：App 内原写「见 resources/licenses/qnn/」（对用户无意义），改为「Qualcomm Technologies 专有许可」，原文归档路径保留在开发文档。
6. **弹窗命名与职责分离**：关于卡按钮「第三方许可」→「开源鸣谢」，弹窗标题「许可与开源说明」→「开源鸣谢」；关于卡片只放软件名称、作者、开源地址与 MITNC 协议，第三方模块内容统一只出现在鸣谢弹窗。
7. **弹窗版式与版本过滤**：原弹窗继承 `.voice-sheet` 的居中对齐，条目是一整段居中文字且滚动区不可靠；改为左对齐、固定标题栏 + 独立滚动区，条目按「模块名称 + 许可协议」结构化显示，并按 `[data-only]` 只显示当前版本实际引入的模块，深浅色主题均复核。

## 5. 未闭环项与发布前检查清单

以下事项不在 App 内展示，属于**对外分发/商业发布前**必须完成的动作，当前状态如下：

- [ ] **FullPack 模型包尚未内置许可文件**：`resources/packs/HyTrans-FullPack-1.0.0.zip` 与 `VoxTrans-FullPack-1.0.0.zip` 目前只含 `manifest.json` 与模型文件。对外分发压缩包时须随附对应许可原文（或后续改造 `scripts/build-model-packs.py` 把许可目录打进 zip）：
  - HyTrans-FullPack：Apache-2.0（Hy-MT3、PP-OCRv6/v4、RapidOCRLite LICENSE+NOTICE）、`resources/licenses/funasr-sensevoice/`（SenseVoiceSmall）、`resources/models/parakeet/{LICENSE,NOTICE}`（Parakeet CPU）。
  - VoxTrans-FullPack：上述全部 + `resources/licenses/voxnexus-mt/{VoxNexus-LICENSE,VoxNexus-GEMMA_TERMS,VoxNexus-NOTICE}`（VoxNexus） + Parakeet QNN 的 CC-BY-4.0 署名与 NOTICE。
- [ ] **MIT/Apache 原生库许可原文未在仓库单独归档**：llama.cpp/ggml、KleidiAI、OpenSSL、LLVM libc++、sherpa-onnx、ONNX Runtime、transcribe.cpp、Kotlin 标准库/annotations 目前仅在 `THIRD_PARTY_NOTICES.md` 列明许可与来源；建议公开发布二进制前把上游 LICENSE 原文补入 `resources/licenses/` 并同步 `resources/SHA256SUMS`。
- [ ] **VoxNexus 商业使用合规（分发者义务）**：首次商业使用前在 `https://voxnexus.ai/community-license/register` 注册；机构（含关联方）年营收 ≤ USD 1,000,000 免费但须注册并署名 `Powered by VoxNexus`；超过须取得企业许可（`partner@voxnexus.ai`）。`VoxTrans-FullPack` 对外分发时随附 LICENSE 与 Gemma Terms 副本并保留 NOTICE。
- [ ] **Qualcomm QNN 运行库再分发**：VoxTrans 内含 5 个 QNN `.so`，对外分发前按 `resources/licenses/qnn/{NOTICE.txt,LICENSE.pdf}` 与 Qualcomm 条款复核。
- [ ] **Huihui-HY-MT1.5-1.8B-abliterated**：可选模型，不在 FullPack/在线下载中；上游许可未核实，若随仓库/发布物分发需先补齐核对。

## 6. 维护约定

- 新增/升级任何第三方库、模型或复制源码时，同步更新：`THIRD_PARTY_NOTICES.md`（组件/许可/义务/原文位置）、App 内「开源鸣谢」弹窗、`resources/licenses/` 与 `resources/SHA256SUMS`、本审查报告及 `docs/CHANGELOG.md`。
- 版本/哈希变更仍遵循 `version.properties` 单一版本源与 `scripts/verify-release.sh` 文档一致性校验。
