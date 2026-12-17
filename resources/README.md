# HyTrans / VoxTrans 本地资源包（模型 + 许可证 + 原始引擎文件）

本目录随开发工程一起整理，包含两个版本 App 的离线模型、许可证文本，以及构建/复现原生引擎的原始存档。拷贝整个 `HyTrans` 目录后无需重新下载；资源**不会打进 APK**。

## 1. 目录清单

```
resources/
├─ README.md                                  # 本文件
├─ SHA256SUMS                                 # 全部 27 个文件校验值
├─ models/
│   ├─ Hy-MT3-1.8B-Q4_K_M.gguf                # 1286 MB  HyTrans 主翻译模型（Apache-2.0）
│   ├─ VoxNexus-MT-0.6B-Q4_0.gguf             # 346 MB   VoxTrans 翻译模型（VoxNexus 社区许可）
│   ├─ Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf  # 1081 MB 可选无限制版模型
│   ├─ SenseVoice/
│   │   ├─ model.int8.onnx                    # 228 MB   SenseVoice-Small int8
│   │   └─ tokens.txt                         # 0.3 MB
│   ├─ parakeet/
│   │   ├─ parakeet-tdt-0.6b-v3-Q4_K_M.gguf   # 463 MB   Parakeet 外语语音识别（25 种欧洲语言，CC-BY-4.0）
│   │   └─ LICENSE / NOTICE                   # CC-BY-4.0 许可与来源说明
│   └─ ppocr/
│       ├─ PP-OCRv6_det_small.onnx            # 9.9 MB   PP-OCRv6 文本检测（Apache-2.0）
│       ├─ PP-OCRv6_rec_small.onnx            # 21.2 MB  PP-OCRv6 文本识别（Apache-2.0）
│       ├─ ppocrv6_dict.txt                   # 75 KB    识别字典
│       └─ ch_ppocr_mobile_v2.0_cls_mobile.onnx # 0.6 MB PP-OCRv4 文本行方向分类（可选）
├─ licenses/rapidocrlite/
│   ├─ LICENSE                                # Apache License 2.0（RapidOCRLite）
│   └─ NOTICE                                 # RapidOCRLite / PP-OCRv6 来源说明
├─ licenses/voxnexus-mt/
│   ├─ VoxNexus-LICENSE                       # VoxNexus MT Community License 1.0
│   ├─ VoxNexus-GEMMA_TERMS                   # Gemma Terms of Use
│   ├─ VoxNexus-NOTICE                        # NOTICE
│   └─ LICENSE / ENGINE-LICENSE               # 引擎 MIT License（内容相同）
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

当前正式原生库已分别放在 `app/src/hymt/jniLibs/arm64-v8a/`（30 个 `.so`）和 `app/src/voxnexus/jniLibs/arm64-v8a/`（18 个 `.so`），详见 `docs/NATIVE_LIBS.md`。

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

### 3.1 HyTrans（`com.hytrans.app`）
```bash
adb install -r dist/HyTrans-1.9.2-debug.apk
# 启动一次 HyTrans 后：
adb push resources/models/Hy-MT3-1.8B-Q4_K_M.gguf /sdcard/Android/data/com.hytrans.app/files/models/
adb push resources/models/SenseVoice/model.int8.onnx /sdcard/Android/data/com.hytrans.app/files/asr/
adb push resources/models/SenseVoice/tokens.txt /sdcard/Android/data/com.hytrans.app/files/asr/
```
也可以把模型推到 `/sdcard/Download/`，在 App：设置 → 模型 → 导入 GGUF；语音：设置 → 语音识别模型 → 导入模型文件（多选两个文件）。

### 3.2 VoxTrans（`com.hytrans.vox`）
```bash
adb install -r dist/VoxTrans-1.3.2-debug.apk
# 启动一次 VoxTrans 后：
adb push resources/models/VoxNexus-MT-0.6B-Q4_0.gguf /sdcard/Android/data/com.hytrans.vox/files/models/
adb push resources/models/SenseVoice/model.int8.onnx /sdcard/Android/data/com.hytrans.vox/files/asr/
adb push resources/models/SenseVoice/tokens.txt /sdcard/Android/data/com.hytrans.vox/files/asr/
```
VoxNexus 模型不支持术语表/翻译风格，界面会自动隐藏相关入口。

### 3.3 可选 Parakeet 外语语音模型（HyTrans / VoxTrans）
```bash
# 先启动一次 App 创建 files/parakeet 目录，再推送；也可在 App 设置页点击“下载外语模型”/“导入 GGUF”
adb push resources/models/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf /sdcard/Android/data/com.hytrans.app/files/parakeet/
adb push resources/models/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf /sdcard/Android/data/com.hytrans.vox/files/parakeet/
```
安装后设置页「外语语音识别」显示已就绪；默认「自动」路由：中/英/日/韩/粤走 SenseVoice，其他 Parakeet 支持的欧洲语言走 Parakeet。

### 3.4 PP-OCRv6 small OCR 模型（HyTrans / VoxTrans）
```bash
# 先启动一次 App 创建 files/ocr 目录，再推送；也可在 App 设置页点击“下载 OCR 模型”/“导入模型文件”
for pkg in com.hytrans.app com.hytrans.vox; do
  for f in PP-OCRv6_det_small.onnx PP-OCRv6_rec_small.onnx ppocrv6_dict.txt ch_ppocr_mobile_v2.0_cls_mobile.onnx; do
    adb push resources/models/ppocr/$f /sdcard/Android/data/$pkg/files/ocr/$f
  done
done
```
clsmobile 方向分类模型为可选；至少需要检测模型、识别模型与 `ppocrv6_dict.txt`（约 31 MB）。

### 3.5 可选翻译模型
`Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf` 可推入 HyTrans 的 `models/` 后在设置页切换加载；默认仍推荐 Hy-MT3-1.8B（功能与性能更均衡）。

## 4. 引擎资源用途
- `app/src/hymt/jniLibs/arm64-v8a/`：llama.cpp 官方 b13368 Snapdragon 包（去调试段、移除 OpenCL 链接）+ 自编 KleidiAI 7 个 CPU 变体 + sherpa-onnx/ORT；处理步骤见 `docs/NATIVE_LIBS.md`。
- `app/src/voxnexus/jniLibs/arm64-v8a/`：VoxNexus MT v0.1.3 官方 arm64 引擎包（CLI、libvoxnexus-mt、llama/ggml、CPU 变体）+ sherpa-onnx/ORT。
- `engine/sherpa-onnx/sherpa-onnx.rn-2.0.2.tgz`：内含 `libsherpa-onnx-jni.so`、`libonnxruntime.so` 与 `com.k2fsa.sherpa.onnx` Kotlin 源码，留作升级对照。
- `libppocr_jni.so`（两个 flavor 的 `jniLibs/arm64-v8a/`）：RapidOCRLite v5.0.0a18 静态链接 + `third_party/ppocr_jni/` 包装，源码与重编脚本见 `scripts/build-ppocr-jni.sh`。
- `engine/termux-debs/` 与 `engine/backup/` 仅作历史存档/复现补丁用，**不要直接放入 `jniLibs`**。

## 5. 来源与许可
- Hy-MT3-1.8B GGUF：ModelScope `Tencent-Hunyuan/Hy-MT3-1.8B-GGUF`（Apache-2.0，据官方仓库）。
- VoxNexus-MT-0.6B：VoxNexus MT 0.6B（T5Gemma2，33 语言），**VoxNexus MT Community License 1.0 + Gemma Terms of Use**（非商业/评估免费；商业化需注册且年营收 ≤ 100 万美元并署名 “Powered by VoxNexus”，超过需企业许可；再分发与衍生模型受限），详见 `licenses/voxnexus-mt/`。
- Huihui-HY-MT1.5-1.8B-abliterated：huihui-ai / mradermacher GGUF，以模型上游仓库许可证为准。
- SenseVoice-Small：ModelScope `pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue`，以 FunAudioLLM/SenseVoice 原仓库许可证为准。
- Parakeet TDT 0.6B v3 Q4_K_M：NVIDIA `nvidia/parakeet-tdt-0.6b-v3` 的 `handy-computer/parakeet-tdt-0.6b-v3-gguf` 量化版，**CC-BY-4.0**（可商用，需署名；许可文本见 `models/parakeet/LICENSE`）；运行库 transcribe.cpp v0.6.0（MIT）。
- PP-OCRv6 small 检测/识别/字典与 PP-OCRv4 mobile cls：RapidAI/RapidOCR ModelScope v3.10.0 / v3.9.2（上游 PaddleOCR，Apache-2.0）；运行库 RapidOCRLite v5.0.0a18（Apache-2.0，见 `licenses/rapidocrlite/`）。
- llama.cpp / ggml：MIT（b13368，官方 Snapdragon 包 + KleidiAI v1.32.0 Apache-2.0）；VoxNexus 引擎：MIT；sherpa-onnx：Apache-2.0；ONNX Runtime：MIT；OpenSSL：Apache-2.0；libc++：Apache-2.0 with LLVM Exceptions。
- 详见根目录 `THIRD_PARTY_NOTICES.md`。

## 6. 体积说明
- `models/` ≈ **3.35 GiB**（3.60 GB）：Hy-MT3 1286 MB + VoxNexus 346 MB + Huihui 1081 MB + SenseVoice 228 MB + Parakeet Q4 463 MB + PP-OCRv6 small 31.8 MB。
- `engine/` ≈ 56 MB；`licenses/` < 0.1 MB；整个 `resources/` ≈ **3.66 GB**。
- 整个工程另含 `app/src/*/jniLibs`（约 135 MB）与 `dist/` 预构建 APK。
