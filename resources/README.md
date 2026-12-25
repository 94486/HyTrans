# HyTrans / VoxTrans 本地资源包（模型 + 许可证 + 原始引擎文件）

本目录随开发工程一起整理，包含两个版本 App 的离线模型、许可证文本，以及构建/复现原生引擎的原始存档。拷贝整个 `HyTrans` 目录后无需重新下载；v1.9.9 / v1.4.5 起 APK 不再内置模型；本目录的 `packs/` 提供每个 App 一个离线完整模型包（`HyTrans-FullPack-1.0.0.zip`、`VoxTrans-FullPack-1.0.0.zip`）；v1.9.15+ / v1.4.11+ 在设置页顶部通过「导入离线模型包」一次安装全部模型。

## 1. 目录清单

```
resources/
├─ README.md                                  # 本文件
├─ SHA256SUMS                                 # 全部 34 个文件校验值
├─ models/
│   ├─ Hy-MT3-1.8B-Q4_K_M.gguf                # 1286 MB  HyTrans 主翻译模型（Apache-2.0）
│   ├─ VoxNexus-MT-0.6B-Q4_0.gguf             # 346 MB   VoxTrans 翻译模型（VoxNexus 社区许可）
│   ├─ Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf  # 1081 MB 可选无限制版模型
│   ├─ SenseVoice/
│   │   ├─ model.int8.onnx                    # 228 MB   SenseVoice-Small int8
│   │   └─ tokens.txt                         # 0.3 MB
│   ├─ parakeet/
│   │   ├─ parakeet-tdt-0.6b-v3-Q4_K_M.gguf   # 463 MB   Parakeet 外语语音识别 CPU 模型（CC-BY-4.0）
│   │   └─ LICENSE / NOTICE                   # CC-BY-4.0 许可与来源说明
│   ├─ parakeet_qnn/                          # VoxTrans 骁龙 HTP v75 可选 QNN 模型（约 596 MB）
│   │   ├─ libencoder.so                      # 566 MB   QNN encoder（内部存储 dlopen）
│   │   ├─ libdecoder.so                      # 23 MB    QNN decoder
│   │   ├─ libjoiner.so                       # 6.4 MB   QNN joiner
│   │   ├─ tokens.txt                         # 92 KB    词表
│   │   └─ info.txt                           # 10s 窗口信息
│   └─ ppocr/
│       ├─ PP-OCRv6_det_small.onnx            # 9.9 MB   PP-OCRv6 文本检测（Apache-2.0）
│       ├─ PP-OCRv6_rec_small.onnx            # 21.2 MB  PP-OCRv6 文本识别（Apache-2.0）
│       ├─ ppocrv6_dict.txt                   # 75 KB    识别字典
│       └─ ch_ppocr_mobile_v2.0_cls_mobile.onnx # 0.6 MB PP-OCRv4 文本行方向分类（可选）
├─ licenses/rapidocrlite/
│   ├─ LICENSE                                # Apache License 2.0（RapidOCRLite）
│   └─ NOTICE                                 # RapidOCRLite / PP-OCRv6 来源说明
├─ licenses/funasr-sensevoice/
│   ├─ MODEL_LICENSE                          # FunASR Model License v1.1（SenseVoiceSmall）
│   └─ NOTICE                                 # SenseVoiceSmall 署名要求与 ONNX 导出来源
├─ licenses/voxnexus-mt/
│   ├─ VoxNexus-LICENSE                       # VoxNexus MT Community License 1.0
│   ├─ VoxNexus-GEMMA_TERMS                   # Gemma Terms of Use
│   ├─ VoxNexus-NOTICE                        # NOTICE
│   └─ LICENSE / ENGINE-LICENSE               # 引擎 MIT License（内容相同）
├─ licenses/qnn/
│   ├─ NOTICE.txt                             # Qualcomm QNN 运行库 NOTICE
│   └─ LICENSE.pdf                            # Qualcomm 许可文本（来自 qnn-runtime AAR）
└─ engine/
    ├─ termux-debs/                           # v1.4 时代 Termux aarch64 存档（当前不再打入 APK）
    │   ├─ llama-cpp_1.1.1-4_aarch64.deb
    │   ├─ llama-cpp-backend-vulkan_1.1.1-4_aarch64.deb
    │   ├─ libc++_30_aarch64.deb
    │   ├─ openssl-4.1.1_aarch64.deb
    │   ├─ openssl3-3.6.5_aarch64.deb
    │   └─ libandroid-spawn_0.3_aarch64.deb
    ├─ sherpa-onnx/sherpa-onnx.rn-2.0.2.tgz   # npm @siteed/sherpa-onnx.rn 2.0.2 原包
    └─ backup/libllama-server-impl.so.orig-backup  # 补丁前原件，仅供对照
```

当前正式原生库已分别放在 `app/src/hymt/jniLibs/arm64-v8a/`（30 个 `.so`）和 `app/src/voxnexus/jniLibs/arm64-v8a/`（23 个 `.so`，含 5 个 QNN 运行库和 QNN 版 sherpa JNI），详见 `docs/NATIVE_LIBS.md`。

## 2. 文件校验值（SHA-256）

完整列表见 `SHA256SUMS`，核心文件：

| 文件（相对 `resources/`） | 大小 | SHA-256 |
|---|---:|---|
| `models/Hy-MT3-1.8B-Q4_K_M.gguf` | 1286 MB | `bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942` |
| `models/VoxNexus-MT-0.6B-Q4_0.gguf` | 346 MB | `8e5bb02399d158d5d4ddf0f9a705115b60d8c2af4f301de43d2bcea7e2b9cd97` |
| `models/Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf` | 1081 MB | `30737790499a9b4e578081303f2990c1f9efdec92277df99c78b763435d23292` |
| `models/SenseVoice/model.int8.onnx` | 228 MB | `c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51` |
| `models/SenseVoice/tokens.txt` | 0.3 MB | `f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc` |
| `models/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf` | 463 MB | `b68557be1e3c40207fd7c4bd9d63f1d3316b963f15325bfb0cc16a8bb0ffd181` |
| `models/parakeet/LICENSE` | 18 KB | `9ba9550ad48438d0836ddab3da480b3b69ffa0aac7b7878b5a0039e7ab429411` |
| `models/parakeet_qnn/libencoder.so` | 566 MB | `6794014f05ea0786f4cb8ab9e5b05f77156c8d45e92a8548c333c937850d1f28` |
| `models/parakeet_qnn/libdecoder.so` | 23 MB | `051fca1010e2e7f4505452004c18b91e4c60ac2dcc99f6cad88a87864488a5b0` |
| `models/parakeet_qnn/libjoiner.so` | 6.4 MB | `f16ef3c910113d060829cd2f0774692f14dbc09f5025ac633aa655b96acbf35d` |
| `models/parakeet_qnn/tokens.txt` | 92 KB | `d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d` |
| `licenses/qnn/NOTICE.txt` | 128 KB | `0c5e8aad3506d0ab881cabaf0dae8de64e1784dc1ee6c873caf24a78fbf01924` |
| `licenses/qnn/LICENSE.pdf` | 145 KB | `ec1dccfdcba5c6e64126e84199b8362bf4999107bfa567ebe831dbb4c461692b` |
| `models/ppocr/PP-OCRv6_det_small.onnx` | 9.9 MB | `090f04abcd9d9a7498bc4ebf677e4cb9bdce1fe4197ddb7e529f1ef44e1ff94f` |
| `models/ppocr/PP-OCRv6_rec_small.onnx` | 21.2 MB | `6f327246b50388f3c176ae304bd95767ea6dc0c9ae92153ef8cbe210b3c14884` |
| `models/ppocr/ppocrv6_dict.txt` | 75 KB | `b5f2bfe2bdd9448429e3e82b51c789775d9b42f2403d082b00662eb77e401c5d` |
| `models/ppocr/ch_ppocr_mobile_v2.0_cls_mobile.onnx` | 0.6 MB | `e47acedf663230f8863ff1ab0e64dd2d82b838fceb5957146dab185a89d6215c` |
| `licenses/voxnexus-mt/VoxNexus-LICENSE` | 20 KB | `e7dfddce21a6631b28db9f4641e9e57adda3ec77d8f7fad17dc2d7b0b4a36370` |
| `licenses/voxnexus-mt/VoxNexus-GEMMA_TERMS` | 14 KB | `8f14717ad1cb6e783cae8dc238640e5e15315ca0cbccba58dd96cc8da5b117a8` |

校验：
```bash
cd resources && sha256sum -c SHA256SUMS
```

## 3. 部署到手机

> **重要**：先安装并启动一次目标 App，让它自己创建 `Android/data/<包名>/files/{models,asr,ocr}` 目录，再 push 文件；先用 `adb shell mkdir` 预创建目录在部分 Android 15/16 设备上会导致 App 列举不到模型。也可以直接在 App 内用「导入」按钮选择 Download 文件。

> **模型包说明（当前主流程）**：安装轻量 APK 后，在 App 设置页顶部「导入离线模型包」选择 `packs/HyTrans-FullPack-1.0.0.zip`（HyTrans）或 `packs/VoxTrans-FullPack-1.0.0.zip`（VoxTrans）一次导入全部模型。下面按单模型手动 push 的说明仅作为高级/修复备用。

### 3.0 导入完整模型包（推荐）
```bash
adb install -r dist/HyTrans-1.9.16-debug.apk   # 或 dist/VoxTrans-1.4.12-debug.apk
adb push resources/packs/HyTrans-FullPack-1.0.0.zip /sdcard/Download/   # VoxTrans 选 VoxTrans-FullPack
# 打开 App → 设置 → 顶部「导入离线模型包」→ 选择对应 zip（本包已含全部必需模型）
```

### 3.1 HyTrans（`com.hytrans.app`）
```bash
adb install -r dist/HyTrans-1.9.16-debug.apk
# 启动一次 HyTrans 后：
adb push resources/models/Hy-MT3-1.8B-Q4_K_M.gguf /sdcard/Android/data/com.hytrans.app/files/models/
adb push resources/models/SenseVoice/model.int8.onnx /sdcard/Android/data/com.hytrans.app/files/asr/
adb push resources/models/SenseVoice/tokens.txt /sdcard/Android/data/com.hytrans.app/files/asr/
```
也可以把模型推到 `/sdcard/Download/`，在 App：设置 → 模型 →「导入 GGUF（备用）」；语音：设置 → 语音识别模型 → 导入模型文件（多选两个文件）。

### 3.2 VoxTrans（`com.hytrans.vox`）
```bash
adb install -r dist/VoxTrans-1.4.12-debug.apk
# 启动一次 VoxTrans 后：
adb push resources/models/VoxNexus-MT-0.6B-Q4_0.gguf /sdcard/Android/data/com.hytrans.vox/files/models/
adb push resources/models/SenseVoice/model.int8.onnx /sdcard/Android/data/com.hytrans.vox/files/asr/
adb push resources/models/SenseVoice/tokens.txt /sdcard/Android/data/com.hytrans.vox/files/asr/
```
VoxNexus 模型不支持术语表/翻译风格，界面会自动隐藏相关入口。

### 3.3 可选 Parakeet 外语语音模型（HyTrans / VoxTrans）
```bash
# 先启动一次 App 创建 files/parakeet 目录，再推送；也可在 App 设置页点击“下载外语模型”/“导入 GGUF（备用）”
adb push resources/models/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf /sdcard/Android/data/com.hytrans.app/files/parakeet/
adb push resources/models/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf /sdcard/Android/data/com.hytrans.vox/files/parakeet/
```
安装后设置页「外语语音识别」显示已就绪；默认「自动」路由：中/英/日/韩/粤走 SenseVoice，其他 Parakeet 支持的欧洲语言走 Parakeet。这是两个版本共用的 CPU 兜底模型。

### 3.4 Parakeet QNN 模型（仅 VoxTrans，骁龙 SM8650/SM8635/SM7675 HTP v75）
```bash
# PC 上获取模型到 resources/models/parakeet_qnn/（也可手动从 sherpa-onnx Release asr-models-qnn-2 下载）
./scripts/fetch-parakeet-qnn-model.sh
# 推送到手机 Download，然后在 VoxTrans 设置页「Parakeet QNN」→「导入 QNN」多选 4 个文件
adb push resources/models/parakeet_qnn/libencoder.so resources/models/parakeet_qnn/libdecoder.so \
         resources/models/parakeet_qnn/libjoiner.so resources/models/parakeet_qnn/tokens.txt /sdcard/Download/
```
- QNN 模型 `.so` 必须复制到 App 内部存储 `files/parakeet_qnn/`（Android linker namespace 禁止从外部存储 `dlopen`），只能通过 App 的「导入 QNN」写入；可在同页「删除」清理（二次确认）。
- 仅 `com.hytrans.vox` 且 SoC 为 SM8650/SM8635/SM7675（并打包 QNN v75 运行库）时显示入口；天玑及其他平台自动使用 CPU Parakeet，HyTrans 不显示/不启用 QNN。
- 首次加载会在 `files/parakeet_qnn/` 生成 `encoder.bin`/`decoder.bin`/`joiner.bin`（约 617 MB，约 15–30 秒，期间有提示），之后加载约 2 秒；模型 + 缓存共约 1.2 GB。
- 加载或识别失败会自动回退 CPU Parakeet GGUF（需已安装）；QNN 运行库分发需遵守 Qualcomm 许可（见 `licenses/qnn/`）。

### 3.5 PP-OCRv6 small OCR 模型（HyTrans / VoxTrans）
```bash
# 先启动一次 App 创建 files/ocr 目录，再推送；也可在 App 设置页点击“下载 OCR 模型”/“导入模型文件”
for pkg in com.hytrans.app com.hytrans.vox; do
  for f in PP-OCRv6_det_small.onnx PP-OCRv6_rec_small.onnx ppocrv6_dict.txt ch_ppocr_mobile_v2.0_cls_mobile.onnx; do
    adb push resources/models/ppocr/$f /sdcard/Android/data/$pkg/files/ocr/$f
  done
done
```
clsmobile 方向分类模型为可选；至少需要检测模型、识别模型与 `ppocrv6_dict.txt`（约 31 MB）。

### 3.6 可选翻译模型
`Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf` 可推入 HyTrans 的 `models/` 后在设置页切换加载；默认仍推荐 Hy-MT3-1.8B（功能与性能更均衡）。

## 4. 引擎资源用途
- `app/src/hymt/jniLibs/arm64-v8a/`：llama.cpp 官方 b13368 Snapdragon 包（去调试段、移除 OpenCL 链接）+ 自编 KleidiAI 7 个 CPU 变体 + sherpa-onnx/ORT；处理步骤见 `docs/NATIVE_LIBS.md`。
- `app/src/voxnexus/jniLibs/arm64-v8a/`：VoxNexus MT v0.1.3 官方 arm64 引擎包（CLI、libvoxnexus-mt、llama/ggml、CPU 变体）+ QNN 版 sherpa-onnx 2.0.2 JNI/ORT + QNN 运行库（`libQnnHtp.so`、`libQnnHtpPrepare.so`、`libQnnSystem.so`、`libQnnHtpV75Stub.so`、`libQnnHtpV75Skel.so`，约 86 MB，仅 HTP v75）。HyTrans 保持 CPU 版 sherpa-onnx，不打包 QNN 库。
- `engine/sherpa-onnx/sherpa-onnx.rn-2.0.2.tgz`：内含 `libsherpa-onnx-jni.so`、`libonnxruntime.so` 与 `com.k2fsa.sherpa.onnx` Kotlin 源码，留作升级对照。
- `libppocr_jni.so`（两个 flavor 的 `jniLibs/arm64-v8a/`）：RapidOCRLite v5.0.0a18 静态链接 + `third_party/ppocr_jni/` 包装，源码与重编脚本见 `scripts/build-ppocr-jni.sh`。
- `engine/termux-debs/` 与 `engine/backup/` 仅作历史存档/复现补丁用，**不要直接放入 `jniLibs`**。

## 5. 来源与许可
- Hy-MT3-1.8B GGUF：ModelScope `Tencent-Hunyuan/Hy-MT3-1.8B-GGUF`（Apache-2.0，据官方仓库）。
- VoxNexus-MT-0.6B：VoxNexus MT 0.6B（T5Gemma2，33 语言），**VoxNexus MT Community License 1.0 + Gemma Terms of Use**（非商业/评估免费；商业化需注册且年营收 ≤ 100 万美元并署名 “Powered by VoxNexus”，超过需企业许可；再分发与衍生模型受限），详见 `licenses/voxnexus-mt/`。
- Huihui-HY-MT1.5-1.8B-abliterated：huihui-ai / mradermacher GGUF，以模型上游仓库许可证为准。
- SenseVoice-Small：SenseVoiceSmall by FunAudioLLM / FunASR, Alibaba Group；ModelScope `iic/SenseVoiceSmall` 标注为 **FunASR Model License v1.1（`funasr-model-license-v1.1`）+ SenseVoiceSmall 商用说明**（允许商用/再分发，须注明出处与作者并保留模型名称），本工程使用 `pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue` 的 ONNX 导出；原文与署名说明见 `licenses/funasr-sensevoice/{MODEL_LICENSE,NOTICE}`。
- Parakeet TDT 0.6B v3 Q4_K_M：NVIDIA `nvidia/parakeet-tdt-0.6b-v3` 的 `handy-computer/parakeet-tdt-0.6b-v3-gguf` 量化版，**CC-BY-4.0**（可商用，需署名；许可文本见 `models/parakeet/LICENSE`）；运行库 transcribe.cpp v0.6.0（MIT）。
- Parakeet QNN 模型：sherpa-onnx Release `asr-models-qnn-2` 的 `sherpa-onnx-qnn-parakeet-tdt-0.6b-v3-10s-android-aarch64`（源自 NVIDIA Parakeet TDT 0.6B v3，**CC-BY-4.0**），`resources/models/parakeet_qnn/`；可用 `scripts/fetch-parakeet-qnn-model.sh` 重新下载。
- QNN 运行库（仅 voxnexus）：取自官方 sherpa-onnx 2.0.2 QNN 预编译 APK（Qualcomm AI Runtime/QNN 2.51.0，`libQnnHtp*`/`libQnnSystem`）；许可与 NOTICE 见 `licenses/qnn/NOTICE.txt`、`licenses/qnn/LICENSE.pdf`（来源于 `com.qualcomm.qti:qnn-runtime:2.51.0` AAR）。重新分发前请核对 Qualcomm 条款。
- PP-OCRv6 small 检测/识别/字典与 PP-OCRv4 mobile cls：RapidAI/RapidOCR ModelScope v3.10.0 / v3.9.2（上游 PaddleOCR，Apache-2.0）；运行库 RapidOCRLite v5.0.0a18（Apache-2.0，见 `licenses/rapidocrlite/`）。
- llama.cpp / ggml：MIT（b13368，官方 Snapdragon 包 + KleidiAI v1.32.0 Apache-2.0）；VoxNexus 引擎：MIT；sherpa-onnx：Apache-2.0；ONNX Runtime：MIT；OpenSSL：Apache-2.0；libc++：Apache-2.0 with LLVM Exceptions。
- 详见根目录 `THIRD_PARTY_NOTICES.md`。

## 6. 体积说明
- `models/` ≈ **3.94 GiB**（4.23 GB）：Hy-MT3 1286 MB + VoxNexus 346 MB + Huihui 1081 MB + SenseVoice 228 MB + Parakeet Q4 463 MB + Parakeet QNN 596 MB + PP-OCRv6 small 31.8 MB。
- `engine/` ≈ 57 MB；`licenses/` ≈ 0.33 MB；整个 `resources/` ≈ **4.3 GB**。
- 整个工程另含 `app/src/*/jniLibs`（约 220 MB：hymt 87 MiB + voxnexus 132 MiB）与 `dist/` 预构建 APK（`HyTrans-1.9.16-debug.apk` 约 90 MiB、`VoxTrans-1.4.12-debug.apk` 约 135 MiB（APK 不含模型）；模型包见 `packs/`：`HyTrans-FullPack-1.0.0.zip`（2.11 GB）、`VoxTrans-FullPack-1.0.0.zip`（1.74 GB））。
