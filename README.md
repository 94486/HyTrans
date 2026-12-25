# HyTrans / VoxTrans — Android 本地离线翻译

> 作者：**略懂的大龙猫**　｜　当前定版：**2026-12-25**

面向 Android 的**完全离线翻译应用**：文本翻译、文档翻译、OCR 图片翻译、语音输入翻译、面对面「对讲」、系统 TTS 朗读、术语表、历史记录与**局域网翻译服务（WebUI + HTTP API）**；全部推理在本机完成。

安装包网盘下载：

- https://pan.baidu.com/s/10k8QCgFwbJYz-HnPtkClFg?pwd=kzcp
- https://pan.quark.cn/s/6f149e2bad33

## 1. 两个版本

| 应用 | 包名 | 版本 | 翻译模型 | 定位 |
|---|---|---|---|---|
| **HyTrans** | `com.hytrans.app` | **1.10.0**（versionCode 41） | Hy-MT3-1.8B Q4_K_M | 功能完整：78 语种、术语表/风格、Hexagon NPU 加速 |
| **VoxTrans** | `com.hytrans.vox` | **1.5.0**（versionCode 31） | VoxNexus-MT-0.6B Q4_0 | 轻量快速：33 语种，可与 HyTrans 并存安装 |

两版本共用同一套界面与引擎代码，通过 Gradle flavor 区分为两个独立 App；APK 均**不内置模型**，首次使用需导入对应的离线模型包（见第 4 节）。

## 2. 功能特性

- **翻译**：HyTrans 支持 78 种目标语言、翻译风格（通用/法律/商务/口语/学术/自定义）与术语表；VoxTrans 支持 33 种语言（`zh-CN→zh-Hans`、`zh-TW→zh-Hant`、`tl→fil`）。长文本流式输出，可停止、复制、分享、朗读。
- **文档翻译**：选择 txt / md / docx，按段落分块翻译，可导出与分享。
- **OCR 图片翻译**：PP-OCRv6 small（RapidOCRLite CPU，约 30 MB）；相册选图或直接拍照，识别文本可编辑后重新翻译，结果保存 TXT / MD / DOCX。
- **语音**：默认 SenseVoice-Small（中/英/日/韩/粤）；可选 Parakeet TDT 0.6B v3（25 种欧洲语言），按源语言自动路由；VoxTrans 在骁龙 SM8650/SM8635/SM7675（HTP v75）上可选 Parakeet QNN 加速，失败自动回退 CPU。
- **对讲模式**：上下分屏、双方语言独立，说完自动识别并翻译、可自动朗读。
- **局域网翻译服务**：设置页一个开关同时提供 WebUI 与 HTTP API（`/v1/translate`、`/v1/models`、`/health`；HyTrans 另提供 OpenAI 兼容 `/v1/chat/completions`），**免密码/密钥直连**；前台服务支持切后台/息屏持续服务。
- **离线**：运行时只访问 `127.0.0.1` 与子进程 stdin/stdout；唯一主动联网是用户点击的模型下载。

## 3. 快速开始

### 3.1 开发环境

| 组件 | 版本 / 说明 |
|---|---|
| JDK | 17（设置 `JAVA_HOME`） |
| Android SDK | `platforms;android-35`、`build-tools;35.0.0`、`platform-tools` |
| Gradle | 工程自带 Wrapper 8.9（腾讯云镜像）；AGP 8.7.3 / Kotlin 2.0.21 |
| NDK / CMake | 构建 APK 不需要（原生库已预编译）；仅重编 Parakeet / OCR JNI 时需要 NDK r29（见 `scripts/build-parakeet-jni.sh`、`scripts/build-ppocr-jni.sh`） |
| 其他 | Node（可选，`node --check` 校验 JS）；adb |

最低 Android 10（API 29），仅 `arm64-v8a`，targetSdk 34、compileSdk 35。

### 3.2 构建与安装

```bash
# Git Bash / macOS / Linux
JAVA_HOME=/path/to/jdk17 ANDROID_HOME=/path/to/android-sdk ./scripts/build-and-sign.sh

# Windows PowerShell
powershell -ExecutionPolicy Bypass -File .\scripts\build-and-sign.ps1
```

脚本依次执行 `assembleHymtDebug assembleVoxnexusDebug` → `zipalign -f -P 16 4` → `apksigner` 重签 → 对齐校验，输出：

- `dist/HyTrans-1.10.0-debug.apk`（约 90 MiB）
- `dist/VoxTrans-1.5.0-debug.apk`（约 135 MiB，含 QNN 运行库）

注意：

- **不要直接安装 Gradle 的未对齐中间包**：`.so` 不压缩打包，必须经 `zipalign -P 16` + 重签，否则 Android 16 会提示 16 KB 对齐警告。
- 调试签名默认在 `keystore/debug.keystore`（不入库，首次构建自动生成），仅用于内部测试；可用 `HYTRANS_KEYSTORE` / `HYTRANS_KEYSTORE_PASS` / `HYTRANS_KEY_ALIAS` 指定其他本地签名；正式发布请使用独立 release keystore。

```bash
adb install -r dist/HyTrans-1.10.0-debug.apk
adb install -r dist/VoxTrans-1.5.0-debug.apk
adb logcat -s HyTrans:* AndroidRuntime:E
```

- 小米/红米若拦截 ADB 安装：开发者选项开启「USB 安装」。
- WebView 调试：`adb forward tcp:19222 localabstract:webview_devtools_remote_<pid>` 后访问 `http://127.0.0.1:19222/json`。

## 4. 离线模型包与首次使用

自分发轻量 APK 起，「**一个 App 一个 FullPack，一次导入全部模型**」；单文件导入与在线下载仍保留为高级入口。

| 压缩包（`resources/packs/`） | 适用 App | 包含模型 | 大小 |
|---|---|---|---:|
| `HyTrans-FullPack-1.0.0.zip` | HyTrans | Hy-MT3-1.8B + SenseVoice-Small + PP-OCRv6 small + Parakeet CPU Q4_K_M | 2.11 GB |
| `VoxTrans-FullPack-1.0.0.zip` | VoxTrans | VoxNexus-MT-0.6B + SenseVoice-Small + PP-OCRv6 small + Parakeet CPU Q4_K_M + Parakeet QNN 4 文件 | 1.74 GB |

首次部署步骤：

1. 安装对应 APK；把对应 FullPack 放到手机 `/sdcard/Download/`（或 `adb push resources/packs/... /sdcard/Download/`）。
2. 打开 App → 设置 → 顶部「离线模型包」→「导入离线模型包」→ 选择对应 zip。App 会校验 `manifest.json`、App 匹配、设备约束、可用空间与逐文件大小/SHA-256，全部通过后原子替换并清理旧 QNN 缓存，完成后自动选中并启动翻译模型。
3. 导入完成后，模型列表、SenseVoice、OCR、Parakeet CPU/QNN 同时就绪，可直接使用。
4. 备用入口：模型卡「导入 GGUF（备用）」单文件导入；语音/OCR 标签页的下载/导入按钮；设置页「OCR 模型」下载/导入。

补充说明：

- `VoxTrans-FullPack` 中的 QNN 文件带设备约束（Qualcomm + SM8650/SM8635/SM7675 + HTP v75）：支持设备直接装入内部 `files/parakeet_qnn/`，首次加载生成约 617 MB 缓存（约 12–28 秒）；天玑等其他设备导入时自动跳过 QNN 文件，不影响 CPU 模型。
- 模型目录为外部私有目录 `Android/data/<包名>/files/{models,asr,ocr,parakeet}/`；QNN 模型必须在内部 `files/parakeet_qnn/`（Android linker 要求）。不要用 `adb shell mkdir` 预创建目录，交给 App 创建。
- 不再单独分发 Huihui 模型包；如需可在设置页手动导入 GGUF。
- OCR 进入页面会保留已加载的 SenseVoice/Parakeet；离开 OCR 页卸载 OCR 引擎；翻译模型保持加载。

## 5. 工程结构

```
HyTrans/
├─ README.md / THIRD_PARTY_NOTICES.md / LICENSE
├─ version.properties              # 单一版本来源（Gradle/脚本/关于页共用）
├─ gradlew / gradlew.bat / gradle/ # Gradle Wrapper 8.9
├─ scripts/
│   ├─ build-and-sign.sh|ps1       # 构建两个 flavor + 16KB 对齐 + 重签
│   ├─ ci.sh                       # 本地 CI：JS 语法 + 文档版本头 + 单测 + lint + 双 flavor 构建
│   ├─ verify-release.sh           # 发布校验：对齐、签名、哈希、文档一致、模型包校验
│   ├─ bump-version.sh / check-doc-versions.sh
│   ├─ smoke/run.js                # 真机 CDP 冒烟：ui/translate/intercom/runtime/server
│   ├─ build-parakeet-jni.sh / build-ppocr-jni.sh / fetch-parakeet-qnn-model.sh
│   └─ build-model-packs.py        # 生成 FullPack / index.json / manifests / SHA256SUMS
├─ third_party/{parakeet_jni,ppocr_jni}/  # JNI 包装源码与 CMake
├─ dist/                           # 两个 debug APK
├─ resources/                      # 模型、引擎原包、许可（约 7.6 GB，含 packs 约 3.6 GB）
│   ├─ models/                     # 各模型 GGUF/ONNX/QNN 与 LICENSE/NOTICE
│   ├─ packs/                      # 两个 FullPack + 清单
│   ├─ licenses/                   # 各第三方许可原文（voxnexus-mt / rapidocrlite / funasr-sensevoice / qnn）
│   ├─ engine/                     # Termux deb / sherpa-onnx 原包 / 备份
│   └─ README.md + SHA256SUMS
├─ docs/                           # 见第 9 节文档地图
└─ app/
   ├─ build.gradle                 # 版本号与 flavor（hymt / voxnexus）
   └─ src/
      ├─ main/                    # 共用 Java/Kotlin/Web 资源（assets/www、assets/serverweb、asr_routes.txt）
      ├─ hymt/                    # HyTrans 品牌字符串 + 30 个 .so（约 87 MiB）
      ├─ voxnexus/                # VoxTrans 品牌字符串 + 23 个 .so（约 132 MiB，含 QNN 运行库）
      └─ test/                    # JVM 单测
```

## 6. 开发规范

1. **版本号**：只改 `version.properties`（或 `scripts/bump-version.sh <hyVer> <hyCode> <voxVer> <voxCode>`）；Gradle、构建脚本、发布校验与关于页版本号都读取同一来源，随后更新 `docs/CHANGELOG.md`。
2. **双版本分支**：原生用 `isVoxVariant()`（`R.string.variant_mode == "voxnexus"`）；前端用 `Android.getVariant()` 与 `body.variant-voxnexus`。改动需同时检查 `hymt` 与 `voxnexus` 两条路径。
3. **界面**：全部在 `app/src/main/assets/www/`，无框架/无 CDN；原生与 JS 通过 `window.Android.*` 与 `window.onNativeEvent(e)` 通信，字段变更同步 `docs/ARCHITECTURE.md`。
4. **选型变更**：模型、引擎或硬件后端调整需先更新 `docs/ENGINE_SELECTION.md`（取舍理由、实测数据与重评估条件）。
5. **离线**：运行时只访问 `127.0.0.1` 或子进程 stdin/stdout；唯一联网是用户主动点击的模型下载。
6. **原生库**：放在 `app/src/<flavor>/jniLibs/arm64-v8a/`，升级流程与 16 KB 对齐/去调试段/OpenCL 处理见 `docs/NATIVE_LIBS.md`；改动后必须跑 `scripts/build-and-sign.sh`。
7. **OCR**：PP-OCRv6 small（RapidOCRLite，`third_party/ppocr_jni` + `scripts/build-ppocr-jni.sh`），模型在 `Android/data/<包名>/files/ocr/`。
8. **加速后端**：默认 `engineBackend="auto"`（骁龙自动 Hexagon，其他 CPU；失败自动回退）；不要再加入已否决的 Vulkan / OpenCL / MediaTek NPU 路径（见 `docs/NPU_QNN.md`）。
9. **语音识别**：默认 SenseVoice-Small；Parakeet CPU 两版本均可用；Parakeet QNN 仅 VoxTrans 骁龙 HTP v75（失败/其他 SoC 回退 CPU）；Qwen3-ASR 已评估放弃。
10. **权限最小化**：仅 `INTERNET`、`WAKE_LOCK`、`RECORD_AUDIO`（另有局域网服务所需的 `FOREGROUND_SERVICE*`、`POST_NOTIFICATIONS`、`ACCESS_*`）；`AndroidManifest.xml` 保留 TTS `<queries>` 声明。
11. **存储键**：`localStorage` 使用 `hytrans.settings.v1` / `hytrans.glossary.v1` / `hytrans.history.v1`；结构变更需兼容迁移。
12. **提交前检查**：

    ```bash
    ./scripts/ci.sh               # JS 语法 + 文档版本头 + 单测 + lint + 双 flavor debug/release 构建
    ./scripts/build-and-sign.sh   # 生成 dist APK
    ./scripts/verify-release.sh   # 对齐 + 签名 + 哈希 + 文档一致 + 模型包校验
    ```

    真机冒烟：`node scripts/smoke/run.js hymt|vox ui|translate|intercom|runtime|server`（自动完成 adb forward 与 CDP 连接）。手工自测按 `docs/ARCHITECTURE.md` 第 13 节执行。

## 7. 能力对比

| 能力 | HyTrans 1.10.0 | VoxTrans 1.5.0 |
|---|---|---|
| 翻译模型 | Hy-MT3-1.8B Q4_K_M | VoxNexus-MT-0.6B Q4_0 |
| 目标语言 | 78 种 | 33 种（映射 `zh-CN→zh-Hans`、`zh-TW→zh-Hant`、`tl→fil`） |
| 翻译风格 / 术语表 | 支持 | 不支持（界面隐藏） |
| 加速后端 | 最优模式（骁龙 Hexagon NPU / 天玑 KleidiAI CPU，可切换/回退） | 内置 VoxNexus CPU 引擎 |
| 生成参数 | 自动最优（只读展示） | 无（界面隐藏） |
| 文本 / 文档翻译 | 流式输出、txt/md/docx、导出/分享 | 同左（按行/句切分调用 CLI worker） |
| OCR 图片翻译 | PP-OCRv6 small，选图/拍照 + 自动翻译，保存 TXT/MD/DOCX | 同左（33 语言） |
| 语音输入 / 对讲 | SenseVoice-Small + 可选 Parakeet Q4（CPU）+ 自动路由 + TTS | 同左；骁龙 HTP v75 可选 Parakeet QNN（CPU 兜底） |
| Parakeet QNN | 不支持 | 仅骁龙 SM8650/SM8635/SM7675（HTP v75）可选 |
| 局域网翻译服务 | 支持（默认端口 8080；免鉴权；`/v1/translate` + 可选 `/v1/chat/completions`） | 支持（默认端口 8081；免鉴权；`/v1/translate`，无 chat/completions） |
| 语音模型目录 | `Android/data/com.hytrans.app/files/asr/` | `Android/data/com.hytrans.vox/files/asr/` |

## 8. 实测摘要

完整数据与验证过程见 `docs/FINAL_REPORT.md`、`docs/ENGINE_SELECTION.md`、`docs/RUNTIME_TEST_MATRIX.md`。

- **HyTrans 翻译**：骁龙 Hexagon NPU prefill 1083.6 t/s、decode 36.3 t/s（App 内约 36 tok/s）；天玑 KleidiAI CPU 20–22 t/s。
- **HyTrans vs VoxTrans 端到端**：同名测试句，VoxTrans 骁龙快约 2.6–4.0×、天玑快约 3.6–4.9×。
- **语音识别**：SenseVoice-Small 比 Qwen3-ASR 0.6B 快约 10–18×（RTF 0.02–0.03 vs 0.20–0.57）；Parakeet v3 Q4_K_M 优化后 2.75–5.33 s 音频约 0.45–0.75 s（RTF ≈ 0.14–0.17）。
- **Parakeet QNN（VoxTrans，骁龙 HTP v75）**：热态约 250 ms/10 s 音频（RTF ≈ 0.025–0.039），较 CPU 快约 3.5–4.3×，文本一致；首次生成缓存约 12–28 秒；模型 596 MB + 缓存约 617 MB。
- **模型包导入**：两个 FullPack（2.11 GB / 1.74 GB）导入校验通过，模型/ASR/OCR/引擎就绪；骁龙 QNN 文件正常安装，非支持设备按 manifest 约束跳过。
- **局域网翻译服务**：Lenovo TB710FU（Android 17）实测双版本 `server` 冒烟通过（免鉴权直连、切后台、真实局域网、同机双开隔离、息屏 3 s/7 s 后 `/health` 仍 200）。
- **验证设备**：Lenovo TB710FU（骁龙 8 Gen 3 / SM8650Q / Android 16）、REDMI K80 Ultra（天玑 9400+ / MT6991 / Android 17）。

## 9. 文档地图

| 文档 | 内容 |
|---|---|
| `docs/ARCHITECTURE.md` | 代码结构、两版本机制、Bridge API、原生事件、权限与自测清单 |
| `docs/DEVELOPMENT_LOGIC.md` | 阶段开发逻辑、架构调用链与核心数据总览 |
| `docs/FINAL_REPORT.md` | 定版方案、真机实测、取舍与部署注意 |
| `docs/ENGINE_SELECTION.md` | 模型/引擎/硬件分工的选型依据与验证方法 |
| `docs/TEST_PLAN.md` | 完整测试方案（功能/模型包/故障/性能/发布验收） |
| `docs/MODEL_INVENTORY.md` | 模型、量化、文件大小与内存占用清单 |
| `docs/RUNTIME_TEST_MATRIX.md` | 运行场景实测矩阵、故障与冲突处理 |
| `docs/NATIVE_LIBS.md` | 原生库清单、来源、改动与 16 KB 对齐 |
| `docs/NPU_QNN.md` | 骁龙 Hexagon NPU 接入与实测 |
| `docs/LAN_SERVER_DESIGN.md` / `LAN_SERVER_API.md` | 局域网服务的落地设计与 API 文档 |
| `docs/OPEN_SOURCE_REVIEW.md` / `THIRD_PARTY_NOTICES.md` | 开源许可审查报告 / 第三方组件与许可清单 |
| `docs/CHANGELOG.md` | 版本变更记录（含构建产物哈希） |

仓库按版本打标签（现有标签至 `v1.9.9`；其后的工作区改动尚未打标签）；模型与 APK 二进制不入库。

## 10. 分发与备份

- 工程含资源约 7.6 GB（模型约 4.0 GiB，含 QNN 模型 596 MiB；`resources/packs/` 约 3.6 GB，zip 不入库；原生库约 220 MiB；原始引擎存档约 57 MB）。
- 仅需源码/轻量工程时可省略 `resources/` 与 `dist/`，按 `resources/README.md` 单独获取模型。
- 模型包清单与校验见 `resources/packs/README.md`；可用 `python scripts/build-model-packs.py` 重新生成。

## 11. 许可证与合规

- **原创代码**：**MITNC-1.0（MIT + NO CLAUDE License，SPDX：`LicenseRef-MITNC-1.0`）**，见根目录 `LICENSE`。除排除对象外保留 MIT 式自由使用、修改、分发与商用权利；Anthropic, PBC 及其关联方、员工/代理、爬虫、训练与评测管线及产品（含 Claude、Claude Code 等）被排除在授权范围外。该许可属 **source-available**，并非 OSI 定义的开源许可证。
- **第三方组件**：完整组件、来源、许可与义务对照见 `THIRD_PARTY_NOTICES.md`，逐项审查结论与发布前待办见 `docs/OPEN_SOURCE_REVIEW.md`。使用时须遵守各自上游条款（VoxNexus MT Community License、Qualcomm QNN 运行库条款、SenseVoiceSmall FunASR Model License v1.1、CC-BY-4.0 / Apache-2.0 等）。
- **App 内展示**：设置页「关于」卡片展示软件名称、作者「略懂的大龙猫」、开源地址 `https://github.com/94486/HyTrans` 与开源协议 `MITNC-1.0`；「开源鸣谢」弹窗按当前版本只列引入的其它开源模块名称与许可协议（VoxTrans 的 VoxNexus 条目含 `Powered by VoxNexus` 署名），关于卡片不展示第三方许可内容。许可全文不随 APK 打包，保留在 `resources/licenses/` 与 `resources/models/parakeet/`。
- **对外分发**：随 FullPack 或含模型产物分发时须附对应许可原文；商业使用 VoxNexus 前须按许可完成注册并遵守营收门槛。待办清单见 `docs/OPEN_SOURCE_REVIEW.md` 第 5 节。
- 模型权重、APK 与模型包 zip 不纳入 Git 仓库。

---

> **本项目代码与说明文档使用开源大模型辅助生成。**
