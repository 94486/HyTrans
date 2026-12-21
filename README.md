# HyTrans — Android 本地离线翻译 App（定版开发工程）

> 作者：**略懂的大龙猫**

安装包网盘下载：

网盘分享： https://pan.baidu.com/s/10k8QCgFwbJYz-HnPtkClFg?pwd=kzcp

网盘分享： https://pan.quark.cn/s/6f149e2bad33

面向 Android 的**完全离线翻译应用**：文本翻译、文档翻译、语音输入翻译、面对面「对讲」、系统 TTS 朗读、术语表与历史记录；全部在本机完成推理。

**当前定版（2026-12-21）**：
- **HyTrans 离线翻译**：`com.hytrans.app`，版本 **1.9.16**（versionCode 37），Hy-MT3-1.8B Q4_K_M，完整功能；保持原方案（Hexagon 翻译 + CPU Parakeet）。
- **VoxTrans 离线翻译（备选）**：`com.hytrans.vox`，版本 **1.4.12**（versionCode 27），VoxNexus-MT-0.6B Q4_0，轻量快速，可与 HyTrans 并存安装。
- **OCR 图片翻译（v1.9.0 新增）**：两个版本均支持 **PP-OCRv6 small**（RapidOCRLite CPU，约 30 MB：det/rec/dict + 可选 cls，随 FullPack 导入），支持从相册选图或直接拍照，识别后自动翻译，结果可保存为 **TXT / MD / DOCX**；切到 OCR 页保留已加载的 ASR 模型（不自动卸载，性能够用），翻译模型 + OCR 模型协同工作。
- 语音识别：默认 **SenseVoice-Small**（中/英/日/韩/粤）；可选 **Parakeet TDT 0.6B v3 Q4_K_M（483 MiB，25 种欧洲语言）** 外语语音引擎，按源语言自动路由；Qwen3-ASR 经真机验证后放弃（详见 `docs/FINAL_REPORT.md`）。
- **离线完整模型包（v1.9.9 / v1.4.5 落地）**：APK 不再内置模型（HyTrans 约 90 MiB / VoxTrans 约 135 MiB）；每个 App 只需在设置页「导入模型包」导入对应的一个 FullPack（HyTrans-FullPack 含 HY-MT3+SenseVoice+OCR+Parakeet CPU；VoxTrans-FullPack 含 VoxNexus+SenseVoice+OCR+Parakeet CPU+Parakeet QNN 条件文件），一次动作安装全部模型。单个模型导入/下载仍保留作高级备用。
- **VoxTrans Parakeet QNN（v1.4.x，仅 VoxTrans）**：在骁龙 SM8650 / SM8635 / SM7675（HTP v75，如骁龙 8 Gen 3）上可选导入 QNN 模型，由 sherpa-onnx 2.0.2 QNN 后端在 Hexagon NPU 上运行 Parakeet（CPU GGUF 自动兜底）；天玑及其他平台继续使用 CPU Parakeet。HyTrans 不启用 QNN；SenseVoice QNN 与 RapidOCRLite Vulkan 暂不落地。
- 支持 ABI：`arm64-v8a`；最低 Android 10（API 29）；targetSdk 34；compileSdk 35。
- 验证设备：Lenovo TB710FU（骁龙 8 Gen 3 / SM8650Q / Android 16）；REDMI K80 Ultra（天玑 9400+ / MT6991 / Android 17）。

## 1. 完整工程结构

拷贝整个 `HyTrans` 文件夹即可继续开发。构建缓存（`.gradle/`、`.kotlin/`、`build/`、`app/build/`、`local.properties`）无需拷贝。

```
HyTrans/
├─ README.md                       # 本文件
├─ THIRD_PARTY_NOTICES.md          # 第三方组件与许可证说明
├─ gradlew / gradlew.bat / gradle/ # Gradle Wrapper 8.9（国内镜像）
├─ keystore/debug.keystore         # 开发调试签名（与手机已装版本同签名）
├─ version.properties              # 单一版本来源（Gradle / 构建 / 发布校验统一读取）
├─ docs/github-actions-ci.yml      # GitHub Actions CI 模板（本地用 scripts/ci.sh；需要时复制到 .github/workflows/ci.yml）
├─ scripts/build-and-sign.sh|ps1   # 构建两个 flavor + 16KB 对齐 + 重签（双平台功能对齐）
├─ scripts/ci.sh / bump-version.sh # 本地 CI 入口 / 更新版本号
├─ scripts/smoke/run.js            # 自动 adb forward + 解析 WebView DevTools URL 跑真机冒烟
├─ scripts/build-parakeet-jni.sh   # 重新编译 Parakeet JNI（ARMv8.2 优化 + 基线兜底，transcribe.cpp + NDK r29）
├─ scripts/build-ppocr-jni.sh      # 重新编译 OCR JNI（RapidOCRLite 固定提交 3ee105a + 包装，NDK r29）
├─ scripts/fetch-parakeet-qnn-model.sh # 下载官方 sherpa-onnx QNN Parakeet 模型（4 文件，VoxTrans 骁龙 HTP v75）
├─ scripts/build-model-packs.py      # 从 resources/models/ 生成各 App 模型包（zip+manifest+index+SHA256SUMS）
├─ third_party/parakeet_jni/       # Parakeet JNI 包装源码与 CMake
├─ third_party/ppocr_jni/          # RapidOCRLite JNI 包装源码与 CMake
├─ dist/
│   ├─ HyTrans-1.9.16-debug.apk     # 主应用轻量包（约 90 MiB，不含模型）
│   └─ VoxTrans-1.4.12-debug.apk    # 备选应用轻量包（约 135 MiB，含 QNN 运行库，不含模型）
├─ resources/                      # 离线模型 + 原始引擎资源 + 许可证（约 4.3 GB）
│   ├─ models/Hy-MT3-1.8B-Q4_K_M.gguf（1286 MB）
│   ├─ models/VoxNexus-MT-0.6B-Q4_0.gguf（346 MB）
│   ├─ models/Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf（1081 MB，可选）
│   ├─ models/SenseVoice/{model.int8.onnx,tokens.txt}（228 MB）
│   ├─ models/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf（463 MB）+ LICENSE/NOTICE
│   ├─ models/parakeet_qnn/        # QNN Parakeet 模型 4 文件（约 596 MiB，VoxTrans 骁龙 HTP v75 可选）
│   ├─ packs/                      # 生成的模型压缩包 + manifests/index.json/SHA256SUMS/README.md
│   ├─ models/ppocr/               # PP-OCRv6 small det/rec/dict + PP-OCRv4 cls（约 30 MB）
│   ├─ licenses/voxnexus-mt/       # VoxNexus 许可 + Gemma Terms + 引擎 MIT
│   ├─ licenses/rapidocrlite/      # RapidOCRLite / PP-OCRv6 Apache-2.0 许可与 NOTICE
│   ├─ licenses/qnn/               # Qualcomm QNN 运行库 NOTICE + LICENSE.pdf
│   ├─ engine/                     # Termux deb / sherpa-onnx 原包 / 补丁前备份
│   └─ README.md + SHA256SUMS
├─ docs/
│   ├─ DEVELOPMENT_LOGIC.md        # ★ 阶段开发逻辑、架构与核心数据总览
│   ├─ FINAL_REPORT.md             # ★ 定版方案、真机实测、取舍与部署注意
│   ├─ ENGINE_SELECTION.md         # ★ 模型/引擎/硬件分工选型依据与验证方法
│   ├─ TEST_PLAN.md                # ★ 完整测试方案（功能/模型包/故障/性能/发布验收）
│   ├─ MODEL_INVENTORY.md          # ★ 模型/量化/文件大小/内存占用清单
│   ├─ RUNTIME_TEST_MATRIX.md      # ★ 运行场景实测矩阵、故障/冲突与防误设置
│   ├─ ARCHITECTURE.md             # 代码结构、双版本机制、Bridge API、事件协议
│   ├─ NATIVE_LIBS.md              # 原生库清单、来源、改动与 16KB 对齐
│   ├─ NPU_QNN.md                  # 骁龙 Hexagon NPU 接入与实测
│   ├─ CHANGELOG.md                # 版本变更记录
│   └─ experiments/PARAKET_QNN_BENCH.md # Parakeet TDT QNN/NPU 对比测试报告
└─ app/
   ├─ build.gradle                 # 版本号与 flavor（hymt / voxnexus）
   └─ src/
      ├─ main/                     # 共用 Java/Kotlin/Web 资源
      │   ├─ java/com/hytrans/app/MainActivity.java
      │   ├─ java/com/hytrans/app/{ModelStore,AsrController}.java（模型包导入在 MainActivity）
      │   ├─ java/com/hytrans/app/EngineCapabilities.java
      │   ├─ java/com/hytrans/app/HexagonBackend.java
      │   ├─ kotlin/com/hytrans/app/SenseVoiceEngine.kt
      │   ├─ kotlin/com/hytrans/app/ParakeetEngine.kt
      │   ├─ kotlin/com/hytrans/app/ParakeetQnnEngine.kt # 仅 VoxTrans + 骁龙 HTP v75 启用
      │   ├─ java/com/hytrans/app/{AsrRouting,OcrDocxWriter,AppLogger}.java
      │   ├─ kotlin/com/hytrans/app/OcrEngine.kt
      │   ├─ kotlin/com/k2fsa/sherpa/onnx/*
      │   ├─ assets/asr_routes.txt       # ASR 语言/路由单一配置（Java/JS 共用）
      │   ├─ assets/www/{index.html,app.css,app.js,ocr.js}
      │   ├─ res/xml/network_security_config.xml # 仅允许 127.0.0.1/localhost 明文
      │   └─ ../../test/java/com/hytrans/app/*Test.java # JVM 单测（路由/DOCX/日志）
      ├─ hymt/res/values/strings.xml       # HyTrans 品牌字符串
      ├─ voxnexus/res/values/strings.xml   # VoxTrans 品牌字符串
      ├─ hymt/jniLibs/arm64-v8a/           # 30 个 .so（约 87 MiB）
      └─ voxnexus/jniLibs/arm64-v8a/       # 23 个 .so（约 132 MiB，含 5 个 QNN 运行库）
```

## 2. 开发环境

| 组件 | 版本 / 说明 |
|---|---|
| JDK | **17**（设置 `JAVA_HOME`） |
| Android SDK | `platforms;android-35`、`build-tools;35.0.0`、`platform-tools` |
| Gradle | 工程自带 Wrapper 8.9（腾讯云镜像） |
| AGP / Kotlin | 8.7.3 / 2.0.21 |
| NDK / CMake | 构建 APK **不需要**（原生库已预编译）；仅重新编译 Parakeet / OCR JNI 时需要 NDK r29 + CMake/Ninja（见 `scripts/build-parakeet-jni.sh`、`scripts/build-ppocr-jni.sh`） |
| 其他 | Node（可选，`node --check` 校验 JS）；adb |

## 3. 构建与安装

### 3.1 一键构建两个版本（推荐）
```bash
# Git Bash / macOS / Linux
JAVA_HOME=/path/to/jdk17 ANDROID_HOME=/path/to/android-sdk ./scripts/build-and-sign.sh

# Windows PowerShell
powershell -ExecutionPolicy Bypass -File .\scripts\build-and-sign.ps1
```
脚本依次执行：`assembleHymtDebug assembleVoxnexusDebug` → `zipalign -f -P 16 4` → `apksigner` 重签 → 对齐校验，输出：
- `dist/HyTrans-<versionName>-debug.apk`
- `dist/VoxTrans-<versionName>-debug.apk`

**模型包**：APK 不打包模型，`resources/packs/` 提供两个离线完整包；`verify-release.sh` 会检查 APK 不含 `assets/bundled/` 且 `resources/packs/index.json` 只包含两个 FullPack。

**不要直接安装 Gradle 的未对齐中间包**：`.so` 不压缩打包且保留 `extractNativeLibs=true`，必须经 `zipalign -P 16` + 重签，否则 Android 16 会弹出 16 KB 对齐警告。

### 3.2 手动等价命令（Git Bash）
```bash
./gradlew --no-daemon --console=plain assembleHymtDebug assembleVoxnexusDebug
BT="$ANDROID_HOME/build-tools/36.0.0"
"$BT/zipalign" -f -P 16 4 app/build/outputs/apk/hymt/debug/app-hymt-debug.apk /tmp/hy.apk
"$BT/apksigner" sign --ks keystore/debug.keystore --ks-pass pass:android \
  --key-pass pass:android --ks-key-alias androiddebugkey \
  --out dist/HyTrans-1.9.16-debug.apk /tmp/hy.apk
"$BT/zipalign" -c -P 16 4 dist/HyTrans-1.9.16-debug.apk
# VoxTrans 同理：app/build/outputs/apk/voxnexus/debug/app-voxnexus-debug.apk -> dist/VoxTrans-1.4.12-debug.apk
```

### 3.3 安装与调试
```bash
adb install -r dist/HyTrans-1.9.16-debug.apk
adb install -r dist/VoxTrans-1.4.12-debug.apk
adb logcat -s HyTrans:* AndroidRuntime:E
```
- 当前为 debug 签名（`keystore/debug.keystore`，alias `androiddebugkey`，密码 `android`），不可用于正式发布。
- 小米/红米若拦截 ADB 安装：开发者选项开启「USB 安装」。
- WebView 调试：`adb forward tcp:19222 localabstract:webview_devtools_remote_<pid>` 后访问 `http://127.0.0.1:19222/json`。

## 4. 离线模型包与首次使用

自 **HyTrans 1.9.9 / VoxTrans 1.4.5** 起，APK 恢复轻量（不再内置模型），采用“**每个 App 一个离线完整模型包，一次导入全部模型**”：

| 压缩包 | 适用 App | 包含模型 | 大小 |
|---|---|---|---:|
| `HyTrans-FullPack-1.0.0.zip` | HyTrans | Hy-MT3-1.8B + SenseVoice-Small + PP-OCRv6 small + Parakeet CPU Q4_K_M | 2.11 GB |
| `VoxTrans-FullPack-1.0.0.zip` | VoxTrans | VoxNexus-MT-0.6B + SenseVoice-Small + PP-OCRv6 small + Parakeet CPU Q4_K_M + Parakeet QNN 4 文件 | 1.74 GB |

- 压缩包位于 `resources/packs/`（`python scripts/build-model-packs.py` 可重建）；清单/SHA/索引见 `resources/packs/README.md`、`index.json`、`SHA256SUMS`。
- `VoxTrans-FullPack` 里的 QNN 文件带设备约束（Qualcomm + SM8650/SM8635/SM7675 + HTP v75）：骁龙 HTP v75 安装到内部 `files/parakeet_qnn/`，首次 QNN 加载生成约 617 MB 缓存（12–28 秒，仅首次）；天玑等其他设备导入时自动跳过 QNN 文件，不影响 CPU 模型。Parakeet CPU 包内自带，可自动兜底。
- 不再单独分发 Huihui 模型包；如需可在设置页手动导入 GGUF。

**首次部署步骤（每个 App 只需一个导入动作）**：
1. 安装对应 APK；把对应 FullPack zip 放到手机 `/sdcard/Download/`（`adb push resources/packs/... /sdcard/Download/`）。
2. 打开 App → 设置 → 模型 → **「导入模型包」** → 选择对应 zip；App 会校验 `manifest.json`、App 匹配、设备约束、可用空间、逐文件大小/SHA-256，全部通过后原子替换并清理旧 QNN context，完成后自动选中并启动翻译模型。
3. 导入完成后模型列表、SenseVoice（ASR）、OCR、Parakeet CPU/QNN 同时就绪；可立即翻译/语音/OCR。
4. 备用入口仍保留：模型卡片「＋ 导入 GGUF」单文件导入、语音/OCR/QNN 各自下载或导入按钮（高级用户/单独更新模型使用）。
5. 模型目录说明：外部私有目录 `Android/data/<包名>/files/{models,asr,ocr,parakeet}/`；QNN 模型必须在内部 `files/parakeet_qnn/`（Android linker 要求）。不要用 `adb shell mkdir` 预创建目录，直接由 App/导入器创建。

### 4.1 OCR 模型（PP-OCRv6 small）
- OCR 模型（det/rec/dict/cls，约 32 MB）随 FullPack 一次导入；设置页「OCR 模型」仍保留下载/导入按钮用于单独覆盖或修复。
- 使用：底部导航「OCR」→ 选择图片或「拍照」→ 自动识别并翻译；结果可编辑、复制、朗读、保存 TXT / MD / DOCX。
- 模式隔离：进入 OCR 页保留已加载的 SenseVoice/Parakeet；离开 OCR 页会卸载 OCR 引擎；翻译模型保持加载。

## 5. 开发规范

1. **版本号**：只修改根目录 `version.properties`（或运行 `scripts/bump-version.sh <hyVer> <hyCode> <voxVer> <voxCode>`）；Gradle、`build-and-sign.sh|ps1`、`verify-release.sh` 与关于页版本号（`getDeviceInfo().versionName` 注入）全部读取同一份版本源，不再手改 HTML/JS/脚本；随后同步更新 `docs/CHANGELOG.md`。
2. **双版本分支**：原生通过 `isVoxVariant()`（`R.string.variant_mode == "voxnexus"`）区分；前端通过 `Android.getVariant()` 与 `body.variant-voxnexus` 区分。新增功能如需区分版本，必须同时检查 `hymt` 与 `voxnexus` 两条路径。
3. **界面**：全部在 `app/src/main/assets/www/`，无框架/无 CDN；原生与 JS 通过 `window.Android.*` + `window.onNativeEvent(e)` 通信，字段变更同步更新 `docs/ARCHITECTURE.md`；模型、引擎或硬件后端选型变更必须同步更新 `docs/ENGINE_SELECTION.md`（取舍理由、实测数据与重评估条件）。
4. **离线**：运行时仅访问 `127.0.0.1` 或子进程 stdin/stdout；唯一联网行为是用户主动点击的「下载语音模型」。
5. **原生库**：放在 `app/src/<flavor>/jniLibs/arm64-v8a/`，不要直接替换成品库；升级流程与 16KB/去调试段/OpenCL 处理见 `docs/NATIVE_LIBS.md`；改动后必须跑 `scripts/build-and-sign.sh` 校验对齐。
6. **OCR 图片翻译**：PP-OCRv6 small（RapidOCRLite，`third_party/ppocr_jni` + `scripts/build-ppocr-jni.sh`）；模型放 `Android/data/<包名>/files/ocr/`，可在设置页下载/导入。进入 OCR 页不卸载 SenseVoice/Parakeet（保留已加载模型），离开 OCR 页卸载 OCR 引擎；翻译引擎保留。
7. **加速后端**：默认 `engineBackend="auto"`（骁龙自动 Hexagon，其他 CPU；失败自动回退）；不要再加入已否决的 Vulkan/OpenCL/MediaTek NPU 路径，见 `docs/NPU_QNN.md`。
8. **语音识别**：默认 SenseVoice-Small，可选 Parakeet TDT 0.6B v3 Q4_K_M（`third_party/parakeet_jni` + `scripts/build-parakeet-jni.sh`，需 NDK r29）；**仅 VoxTrans** 在骁龙 SM8650/SM8635/SM7675 上可选 QNN 后端（sherpa-onnx 2.0.2 QNN JNI + `ParakeetQnnEngine.kt`，失败/其他 SoC 回退 CPU）；HyTrans 保持 CPU Parakeet，SenseVoice QNN 与 RapidOCRLite Vulkan 暂不落地；Qwen3-ASR 已评估放弃，数据见 `docs/FINAL_REPORT.md`。
9. **权限最小化**：仅 `INTERNET`、`WAKE_LOCK`、`RECORD_AUDIO`；`AndroidManifest.xml` 保留 TTS `<queries>` 声明。
10. **存储键**：`localStorage` 使用 `hytrans.settings.v1` / `hytrans.glossary.v1` / `hytrans.history.v1`；结构变更需兼容迁移。
11. **模型包导入与跨 App HTP 互斥**：模型包格式为 `resources/packs/` 下两个 FullPack（`manifest.json` + `files[]` 逐文件 SHA-256）；App 通过 `Android.importModelPack()` 导入（校验 App 变体/设备约束/空间/路径安全/SHA-256，原子替换并清理 QNN context）。单 App 未安装对端时跳过跨 App 广播/等待；QNN 加载前发送 `com.hytrans.app.action.STOP_ENGINE` 请求停止 HyTrans Hexagon，HyTrans 启动 Hexagon 前发送 `com.hytrans.vox.action.RELEASE_QNN` 释放 QNN。
12. **提交前检查**：
    ```bash
    ./gradlew --no-daemon --console=plain assembleHymtDebug assembleVoxnexusDebug
    node --check app/src/main/assets/www/app.js
    ./scripts/build-and-sign.sh
    ```
    并真机自测：HyTrans 文本/文档/语音/对讲/OCR/术语表/加速后端切换（QNN 行保持隐藏）；VoxTrans 品牌、33 语言、隐藏项、中英互译、OCR、Parakeet QNN 导入/状态/CPU 兜底。
   自动化检查：`./scripts/ci.sh`（JS 语法 + Gradle 单测 + 双 flavor 构建，CI 同样执行）；`./scripts/verify-release.sh`（对齐+哈希+文档一致性+轻量 APK/模型包索引检查）；真机可通过 `node scripts/smoke/run.js hymt ui|translate`、`node scripts/smoke/run.js vox ui` 自动完成 adb forward 与 CDP 冒烟。

## 6. 当前能力一览

| 能力 | HyTrans 1.9.16 | VoxTrans 1.4.12 |
|---|---|---|
| 翻译模型 | Hy-MT3-1.8B Q4_K_M（FullPack 导入） | VoxNexus-MT-0.6B Q4_0（FullPack 导入） |
| 模型交付 | HyTrans-FullPack（一次导入全部模型，APK 不含模型） | VoxTrans-FullPack（一次导入全部模型，APK 不含模型） |
| 目标语言 | 78 种 | 33 种（`zh-CN→zh-Hans`、`zh-TW→zh-Hant`、`tl→fil`） |
| 翻译风格 / 术语表 | 支持 | 不支持（界面隐藏） |
| 加速后端 | 最优模式（骁龙 Hexagon NPU / 天玑 KleidiAI CPU，可切换/回退） | 内置 VoxNexus CPU 引擎 |
| 生成参数 | 自动最优（只读展示） | 无（界面隐藏） |
| 文本 / 文档翻译 | 流式输出、txt/md/docx、导出/分享 | 同左（Vox 按行/句切分调用 CLI worker） |
| OCR 图片翻译 | PP-OCRv6 small（30 MB），选图/拍照 + 自动翻译，保存 TXT/MD/DOCX | 同左（33 语言） |
| 语音输入 / 对讲 | SenseVoice-Small（5 语言）+ 可选 Parakeet v3 Q4（CPU，25 种欧洲语言，自动/手动路由）+ TTS | SenseVoice-Small + 可选 Parakeet v3 Q4（骁龙 HTP v75 可选 QNN NPU，CPU GGUF 兜底/天玑使用 CPU）+ TTS |
| Parakeet QNN 加速 | 不支持（保持原方案） | 仅骁龙 SM8650/SM8635/SM7675（HTP v75）可选 |
| 历史记录 | 支持 | 支持 |
| 语音模型路径 | `Android/data/com.hytrans.app/files/asr/` | `Android/data/com.hytrans.vox/files/asr/` |

## 7. 定版实测摘要（详见 `docs/FINAL_REPORT.md`）

- **HyTrans**：骁龙 Hexagon NPU prefill 1083.6 t/s / decode 36.3 t/s；App 内 36 tok/s。天玑 KleidiAI CPU 20–22 t/s。
- **HyTrans vs VoxTrans 端到端**：同名测试句，VoxTrans 在骁龙快约 2.6–4.0×、天玑快约 3.6–4.9×。
- **ASR**：SenseVoice-Small 比 Qwen3-ASR 0.6B 快约 10–18×（RTF 0.02–0.03 vs 0.20–0.57），故放弃 Qwen3-ASR。
- **Parakeet v3 Q4_K_M（可选外语引擎）**：JNI 直连 transcribe.cpp（无网络/进程开销），ARMv8.2 dotprod+i8mm+fp16 优化库 + ARMv8-A 基线兜底；动态线程（骁龙 4 线程、天玑 6 线程）；长语音边录边分段识别并实时显示部分结果（SenseVoice 与 Parakeet 均已接入）。优化后骁龙 2.75–5.33s 音频识别约 0.45–0.75s（RTF ≈ 0.14–0.17），天玑约 0.43–0.77s（RTF ≈ 0.13–0.16）；较初版提速约 15–35%。
- **模型包导入（v1.9.9 / 1.4.5）**：两个轻量 APK（约 90/135 MiB）通过「导入模型包」一次导入对应 FullPack；实测 VoxTrans-FullPack（1.74 GB）与 HyTrans-FullPack（2.11 GB）导入成功、逐文件 SHA-256 校验通过，导入后模型列表/ASR/OCR/引擎就绪且翻译正常；骁龙 QNN 文件正常安装，非支持设备按 manifest 约束跳过。
- **许可证与生成说明（v1.9.16 / v1.4.12）**：项目原创代码切换为 **MITNC-1.0（MIT + NO CLAUDE License，`LicenseRef-MITNC-1.0`）**；README 底部与 App 许可弹窗强调“本项目代码与说明文档使用开源大模型辅助生成”。
- **UI 与模型包入口（v1.9.15 / v1.4.11）**：底部「文档」「OCR」合并为单个「文档/OCR」入口，页内「文档翻译 / 图片 OCR」分段切换；设置页顶部新增独立「离线模型包」主卡片与全宽「导入离线模型包」按钮，模型卡仅保留次要入口「导入 GGUF（备用）」。
- **Parakeet QNN（VoxTrans 1.4.0 / 1.4.x，骁龙 HTP v75）**：热态约 250ms/10s 音频（RTF ≈ 0.025–0.039），较 CPU（RTF ≈ 0.13–0.15）快约 3.5–4.3×，识别文本一致；首次 context 生成约 12–28 秒（之后约 1.7–2.4 秒）；模型 596 MB + context 约 617 MB 存于内部存储；已实测 SAF 导入/删除、CPU 回退与 UI 显示。测试报告见 `docs/experiments/PARAKET_QNN_BENCH.md`。

## 7.1 工程与发布
- Git 仓库已初始化，按版本打定版标签（最新 `v1.9.16`，提交作者：略懂的大龙猫）；模型与 APK 二进制不入库。
- 核心逻辑拆分：`ModelStore`（模型目录/收集/GGUF 与 QNN 校验）、`AsrController`（双 ASR 路由/QNN 与 CPU 兜底/线程/分段流式）、`ParakeetQnnEngine`（VoxTrans QNN 后端）。
- 开发逻辑总览：阶段目标、架构调用链、模型交付、硬件协同、核心数据与路线图见 `docs/DEVELOPMENT_LOGIC.md`。
- 选型依据：为什么选择/否决各模型与引擎、骁龙/天玑硬件分工、验证方法与后续提升路线见 `docs/ENGINE_SELECTION.md`。
- 运行矩阵：正常/降级/故障/冲突场景实测（含 HTP 跨 App 占用、QNN 模型缺失/取消导入/无 CPU 兜底等）与防误设置措施见 `docs/RUNTIME_TEST_MATRIX.md`。

## 8. 分发/备份
- 工程含资源约 4.3 GB（模型约 3.9 GiB，含 QNN 模型 596 MiB；原生库约 220 MiB；原始引擎存档约 57 MB）；模型包 `resources/packs/` 约 3.6 GB（git 忽略 zip）。最终 APK：`HyTrans-1.9.16-debug.apk` 约 90 MiB、`VoxTrans-1.4.12-debug.apk` 约 135 MiB（不含模型）。
- 仅需源码/轻量工程时可不带 `resources/` 与 `dist/`，按 `resources/README.md` 单独获取模型。
- 模型压缩包（每个 App 一个离线完整包一次导入）：`resources/packs/`（`HyTrans-FullPack-1.0.0.zip` = Hy-MT3 + SenseVoice + OCR + Parakeet CPU；`VoxTrans-FullPack-1.0.0.zip` = VoxNexus + SenseVoice + OCR + Parakeet CPU + Parakeet QNN 条件文件），清单与校验见 `resources/packs/README.md`；可由 `python scripts/build-model-packs.py` 重新生成。
- 许可证与合规说明见 `THIRD_PARTY_NOTICES.md` 与 `resources/licenses/`。

## 9. 许可证
- 本仓库原创代码采用 **MITNC-1.0（MIT + NO CLAUDE License，SPDX：`LicenseRef-MITNC-1.0`）**，见根目录 `LICENSE`。除排除对象外保留 MIT 式自由使用、修改、分发与商用权利；Anthropic, PBC 及其关联方、员工/代理、爬虫、训练与评测管线及产品（含 Claude、Claude Code 等）被排除在授权范围外。
- MITNC-1.0 属于 **source-available（源代码可用）** 许可，并非 OSI 定义下的开源许可证。
- 第三方组件、原生库、推理引擎与模型的许可证/署名要求见 `THIRD_PARTY_NOTICES.md` 与 `resources/licenses/`，使用时须遵守各自上游条款（特别是 VoxNexus MT Community License、Qualcomm QNN 运行库条款、模型 CC-BY-4.0/Apache-2.0 等）。
- 模型权重、APK 与模型包 zip 不纳入 Git 仓库；如需模型请按 `resources/README.md`、`resources/packs/README.md` 获取并遵守对应许可。

---

> **本项目代码与说明文档使用开源大模型辅助生成。**
