# 模型压缩包（Model Packs）
本目录由 `scripts/build-model-packs.py` 从 `resources/models/` 自动生成，用于“下载对应 App 模型包 → 一键导入全部模型”的交付方式。
> 说明：模型文件（GGUF/ONNX/QNN .so）本身已是高熵数据，zip 使用 `ZIP_STORED`（不压缩）仅作为容器与完整性单元，包体积不会明显小于原始模型；优势是清单统一、一次导入、逐文件 SHA-256 校验、未来在线下载复用同一安装器。
## 1. 模型包列表
| 文件 | packId | 适用 App | 内容 | 包体积 | SHA-256 |
|---|---|---|---|---:|---|
| `HyTrans-FullPack-1.0.0.zip` | `hymt-full` | hymt | translation + asr_model + asr_tokens + ocr_det + ocr_rec + ocr_dict + ocr_cls（安装约 1544.8 MiB） | 1544.8 MiB | `3a40cab81c800dffe9f1ebd8de59a88b63a7051759105beea2d0657080710263` |
| `VoxTrans-FullPack-1.0.0.zip` | `vox-full` | voxnexus | translation + asr_model + asr_tokens + ocr_det + ocr_rec + ocr_dict + ocr_cls（安装约 604.8 MiB） | 604.8 MiB | `0dbc58d92bb75e1122c9df9a030ac85c5b297ca83316926a14920e49990bf3df` |
| `Parakeet-CPU-Pack-1.0.0.zip` | `parakeet-cpu` | hymt, voxnexus | asr_parakeet_cpu（安装约 462.9 MiB） | 462.9 MiB | `6e82f0efa982006ba55295bb6ebdc900ea406d0ea8232c5807cd61d705211116` |
| `Parakeet-QNN-v75-Pack-1.0.0.zip` | `parakeet-qnn-v75` | voxnexus | qnn_encoder + qnn_decoder + qnn_joiner + qnn_tokens（安装约 595.4 MiB） | 595.4 MiB | `4b5f26ab0071311ec467259bbd2ed615946cc080e161c4491bc8787123682677` |
| `Huihui-HY-MT1.5-1.8B-Pack-1.0.0.zip` | `huihui-1.8b` | hymt | translation_optional（安装约 1080.6 MiB） | 1080.6 MiB | `51bccd31e4504a5cc9e8fe50e6796c2b9d3375c069ef3252375c63c84025e5eb` |

**完整包说明**：
- `HyTrans-FullPack-1.0.0.zip`：HyTrans 一包搞定（HY-MT3-1.8B + SenseVoice + PP-OCRv6 small）。
- `VoxTrans-FullPack-1.0.0.zip`：VoxTrans 一包搞定（VoxNexus-MT-0.6B + SenseVoice + PP-OCRv6 small）。
- `Parakeet-CPU-Pack-1.0.0.zip`：可选外语语音 CPU 模型，两版本通用，也是 QNN 的 CPU 兜底。
- `Parakeet-QNN-v75-Pack-1.0.0.zip`：仅 VoxTrans + 骁龙 SM8650/SM8635/SM7675（HTP v75）；仅含 QNN 模型 4 文件，**不含**首次生成的约 617 MB NPU context 缓存（首次加载生成约 12–28 秒，仅首次，之后复用）；建议同时导入 CPU 兜底包。
- `Huihui-HY-MT1.5-1.8B-Pack-1.0.0.zip`：可选 HyTrans 备用翻译模型。

## 2. 压缩包内部结构
```
manifest.json
models/...      # 翻译模型（Hy-MT3 / VoxNexus / Huihui）
asr/...        # SenseVoice model.int8.onnx + tokens.txt
ocr/...        # PP-OCRv6 det/rec/dict + cls
parakeet/...   # Parakeet CPU GGUF
parakeet_qnn/  # Parakeet QNN libencoder/libdecoder/libjoiner/tokens.txt
```
每个 zip 根目录包含 `manifest.json`（schema、packId、packVersion、appVariants、deviceConstraints、files[路径/类型/目标目录/size/sha256]），App 导入时应：检查 App 变体/设备约束 → 检查可用空间（`estimatedInstallBytes + extraRequiredBytes + 余量`）→ 解压到临时目录并逐文件校验 size/SHA-256（防 Zip Slip）→ 全部通过后原子替换 → 清理旧 QNN context（如有）→ 刷新引擎/ASR/OCR 状态。
## 3. 目标目录映射
- `models` → `Android/data/<包名>/files/models/`
- `asr` → `Android/data/<包名>/files/asr/`
- `ocr` → `Android/data/<包名>/files/ocr/`
- `parakeet` → `Android/data/<包名>/files/parakeet/`
- `parakeet_qnn_internal` → `内部 files/parakeet_qnn/（Android linker 要求内部存储）`

## 4. 导入后说明
- 完整包含翻译模型后，HyTrans/VoxTrans 会在模型列表自动显示并可直接「加载」；VoxNexus 模型为内置模型时标记「内置」不可删除，手动导入包覆盖同模型时保留文件有效性。
- QNN 模型必须位于 App 内部存储 `files/parakeet_qnn/`，不能放在外部存储；`Parakeet-QNN-v75-Pack` 已按 `parakeet_qnn_internal` 标注。
- 压缩包不改变模型许可证：见根目录 `THIRD_PARTY_NOTICES.md` 与 `resources/licenses/`；分发模型包/内置模型的 APK 前请随附对应许可文本。

## 5. 未来在线下载复用
- `index.json` 可直接作为远端模型包索引（file/size/sha256/appVariants/deviceConstraints/estimatedInstallBytes/extraRequiredBytes）。
- 下载 `.part`（支持 Range 断点续传）→ 校验整包 SHA-256 → 交给与本地导入相同的安装器（manifest 校验 + 原子释放）。

## 6. 重新生成
```bash
python scripts/build-model-packs.py
# 校验
cd resources/packs && sha256sum -c SHA256SUMS
```
