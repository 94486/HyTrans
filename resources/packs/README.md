# 模型压缩包（每 App 一个离线完整包）

本目录由 `scripts/build-model-packs.py` 自动生成，采用“**每个 App 一个离线完整模型包，导入一次即可**”的策略；当前 App（HyTrans 1.9.16 / VoxTrans 1.4.12）在设置页顶部「导入离线模型包」选择对应 zip 一次安装（旧版 1.9.9+ / 1.4.5+ 为模型卡内「导入模型包」）：

- **HyTrans**：`HyTrans-FullPack-1.0.0.zip` = Hy-MT3-1.8B + SenseVoice + PP-OCRv6 small + Parakeet CPU
- **VoxTrans**：`VoxTrans-FullPack-1.0.0.zip` = VoxNexus-MT-0.6B + SenseVoice + PP-OCRv6 small + Parakeet CPU + Parakeet QNN（v75 条件文件）

> 说明：模型文件（GGUF/ONNX/QNN .so）本身已是高熵数据，zip 使用 `ZIP_STORED`（不压缩）仅作为统一容器与完整性单元，包体积不会明显小于原始模型；优势是一个包一次导入、清单统一、逐文件 SHA-256 校验、未来在线下载可复用同一安装器。

## 1. 模型包列表

| 文件 | packId | 适用 App | 内容 | 包体积 | SHA-256 |
|---|---|---|---|---:|---|
| `HyTrans-FullPack-1.0.0.zip` | `hymt-full` | hymt | translation + asr_model + asr_tokens + ocr_det + ocr_rec + ocr_dict + ocr_cls + asr_parakeet_cpu（安装约 2007.7 MiB） | 2007.7 MiB | `6a4f4c20c3f58502a5884df79d2842c3dcc2812f933ce4ff0278e192af25f341` |
| `VoxTrans-FullPack-1.0.0.zip` | `vox-full` | voxnexus | translation + asr_model + asr_tokens + ocr_det + ocr_rec + ocr_dict + ocr_cls + asr_parakeet_cpu + qnn_encoder + qnn_decoder + qnn_joiner + qnn_tokens（安装约 1663.2 MiB） | 1663.2 MiB | `228b7cc6bf54e471129be8c8d8d01d10fa6fed63d1e8c342d5ffd72eb947bd3a` |

**注意事项**：
- **HyTrans 包**包含 Parakeet CPU（约 463 MiB）；导入后翻译、语音、OCR、欧洲语音全部就绪。
- **VoxTrans 包**包含 Parakeet QNN 4 文件（约 596 MiB，manifest 中带 `deviceConstraints`: Qualcomm + SM8650/SM8635/SM7675 + HTP v75）：
  - 支持的骁龙 HTP v75 设备：安装到内部 `files/parakeet_qnn/`；首次加载 QNN 时生成约 617 MB context 缓存（约 12–28 秒，仅首次），之后复用约 1.7–2.4 秒；Parakeet CPU 包内自带，可自动兜底。
  - 不支持的设备（天玑/其他骁龙）：安装器应跳过带 `deviceConstraints` 的 QNN 文件（不报错、不占内部存储），CPU 翻译/SenseVoice/OCR/Parakeet CPU 全部正常。
- 不再单独提供 Huihui 备用模型包；如需要可手动导入 GGUF。

## 2. 压缩包内部结构

```
manifest.json
models/...        # Hy-MT3 / VoxNexus
asr/...           # SenseVoice model.int8.onnx + tokens.txt
ocr/...           # PP-OCRv6 det/rec/dict + cls
parakeet/...      # Parakeet CPU GGUF
parakeet_qnn/...  # 仅 VoxTrans：QNN libencoder/libdecoder/libjoiner/tokens.txt
```

`manifest.json` 字段：`schema`、`packId`、`packVersion`、`appVariants`、`estimatedInstallBytes`、`files[]`（`path/kind/target/required/size/sha256`，QNN 文件附加 `deviceConstraints/extraRequiredBytes`）。

App 导入流程要求：检查 App 变体（`appVariants`）→ 检查可用空间（`estimatedInstallBytes + 需要安装文件的 extraRequiredBytes + 余量`）→ 解压到临时目录并逐文件校验大小/SHA-256（防 Zip Slip，拒绝未知/越界路径）→ 全部通过后原子替换到目标目录 → 刷新模型/ASR/OCR/引擎状态；QNN 文件更新后清理旧 context。

## 3. 目标目录映射

- `models` → `Android/data/<包名>/files/models/`
- `asr` → `Android/data/<包名>/files/asr/`
- `ocr` → `Android/data/<包名>/files/ocr/`
- `parakeet` → `Android/data/<包名>/files/parakeet/`
- `parakeet_qnn_internal` → `内部 files/parakeet_qnn/（Android linker 要求内部存储）`

## 4. 导入后说明

- 两个完整包内均包含对应 App 的翻译、SenseVoice 语音、OCR 与 Parakeet CPU 模型；VoxTrans 骁龙 HTP v75 还包含 Parakeet QNN；模型列表按当前使用/已加载显示；手动导入完整包覆盖/补齐同文件时校验 SHA-256 后原子替换。
- QNN 模型必须位于 App 内部存储 `files/parakeet_qnn/`，不能放外部存储。
- 压缩包不改变模型许可证：见根目录 `THIRD_PARTY_NOTICES.md` 与 `resources/licenses/`；分发模型包/APK 前请随附对应许可文本。

## 5. 未来在线下载复用

- `index.json` 可直接作为远端模型包索引（file/size/sha256/appVariants/estimatedInstallBytes）。
- 下载 `.part`（支持 Range 断点续传）→ 校验整包 SHA-256 → 交给与本地导入相同的安装器。

## 6. 重新生成与校验

```bash
python scripts/build-model-packs.py
cd resources/packs && sha256sum -c SHA256SUMS
```
