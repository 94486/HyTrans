#!/usr/bin/env python3
# Build one-click model packs (zip + manifest.json + SHA256SUMS + index.json) from resources/models.
# Usage: python scripts/build-model-packs.py [--out resources/packs]
import hashlib
import json
import os
import sys
import datetime
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PACK_VERSION = "1.0.0"

ASR_FILES = [
    ("resources/models/SenseVoice/model.int8.onnx", "asr/model.int8.onnx", "asr_model", "asr", True),
    ("resources/models/SenseVoice/tokens.txt", "asr/tokens.txt", "asr_tokens", "asr", True),
]
OCR_FILES = [
    ("resources/models/ppocr/PP-OCRv6_det_small.onnx", "ocr/PP-OCRv6_det_small.onnx", "ocr_det", "ocr", True),
    ("resources/models/ppocr/PP-OCRv6_rec_small.onnx", "ocr/PP-OCRv6_rec_small.onnx", "ocr_rec", "ocr", True),
    ("resources/models/ppocr/ppocrv6_dict.txt", "ocr/ppocrv6_dict.txt", "ocr_dict", "ocr", True),
    ("resources/models/ppocr/ch_ppocr_mobile_v2.0_cls_mobile.onnx", "ocr/ch_ppocr_mobile_v2.0_cls_mobile.onnx", "ocr_cls", "ocr", True),
]
HYMT3_FILES = [
    ("resources/models/Hy-MT3-1.8B-Q4_K_M.gguf", "models/Hy-MT3-1.8B-Q4_K_M.gguf", "translation", "models", True),
]
VOX_FILES = [
    ("resources/models/VoxNexus-MT-0.6B-Q4_0.gguf", "models/VoxNexus-MT-0.6B-Q4_0.gguf", "translation", "models", True),
]
HUHUI_FILES = [
    ("resources/models/Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf",
     "models/Huihui-HY-MT1.5-1.8B-abliterated.Q4_K_M.gguf", "translation_optional", "models", True),
]
PARAKEET_CPU_FILES = [
    ("resources/models/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf",
     "parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf", "asr_parakeet_cpu", "parakeet", True),
]
PARAKEET_QNN_FILES = [
    ("resources/models/parakeet_qnn/libencoder.so", "parakeet_qnn/libencoder.so", "qnn_encoder", "parakeet_qnn_internal", True),
    ("resources/models/parakeet_qnn/libdecoder.so", "parakeet_qnn/libdecoder.so", "qnn_decoder", "parakeet_qnn_internal", True),
    ("resources/models/parakeet_qnn/libjoiner.so", "parakeet_qnn/libjoiner.so", "qnn_joiner", "parakeet_qnn_internal", True),
    ("resources/models/parakeet_qnn/tokens.txt", "parakeet_qnn/tokens.txt", "qnn_tokens", "parakeet_qnn_internal", True),
]

PACKS = [
    {
        "packId": "hymt-full",
        "displayName": "HyTrans 完整模型包",
        "description": "HyTrans 离线翻译所需全部模型：Hy-MT3-1.8B 翻译 + SenseVoice 语音识别 + PP-OCRv6 small OCR",
        "appVariants": ["hymt"],
        "filename": "HyTrans-FullPack-1.0.0.zip",
        "files": HYMT3_FILES + ASR_FILES + OCR_FILES,
    },
    {
        "packId": "vox-full",
        "displayName": "VoxTrans 完整模型包",
        "description": "VoxTrans 离线翻译所需全部模型：VoxNexus-MT-0.6B 翻译 + SenseVoice 语音识别 + PP-OCRv6 small OCR",
        "appVariants": ["voxnexus"],
        "filename": "VoxTrans-FullPack-1.0.0.zip",
        "files": VOX_FILES + ASR_FILES + OCR_FILES,
    },
    {
        "packId": "parakeet-cpu",
        "displayName": "Parakeet 外语语音模型包（CPU）",
        "description": "可选：Parakeet TDT 0.6B v3 Q4_K_M（25 种欧洲语言），两版本通用 CPU 模型，也是 QNN 的兜底模型",
        "appVariants": ["hymt", "voxnexus"],
        "filename": "Parakeet-CPU-Pack-1.0.0.zip",
        "files": PARAKEET_CPU_FILES,
    },
    {
        "packId": "parakeet-qnn-v75",
        "displayName": "Parakeet QNN 模型包（骁龙 HTP v75）",
        "description": "可选：VoxTrans Parakeet QNN 模型 4 文件；仅骁龙 SM8650/SM8635/SM7675（HTP v75），需导入应用内部存储；首次加载生成约 617MB NPU 缓存（约 12–28 秒，仅首次）",
        "appVariants": ["voxnexus"],
        "filename": "Parakeet-QNN-v75-Pack-1.0.0.zip",
        "files": PARAKEET_QNN_FILES,
        "deviceConstraints": {
            "qualcomm": True,
            "socModels": ["SM8650", "SM8635", "SM7675"],
            "htp": "v75"
        },
        "extraRequiredBytes": 650000000,
        "recommendedPacks": ["parakeet-cpu"],
    },
    {
        "packId": "huihui-1.8b",
        "displayName": "Huihui HY-MT1.5 1.8B 可选翻译模型包",
        "description": "可选：HyTrans 备用无限制版翻译模型（1.08 GB）",
        "appVariants": ["hymt"],
        "filename": "Huihui-HY-MT1.5-1.8B-Pack-1.0.0.zip",
        "files": HUHUI_FILES,
    },
]

TARGET_HELP = {
    "models": "Android/data/<包名>/files/models/",
    "asr": "Android/data/<包名>/files/asr/",
    "ocr": "Android/data/<包名>/files/ocr/",
    "parakeet": "Android/data/<包名>/files/parakeet/",
    "parakeet_qnn_internal": "内部 files/parakeet_qnn/（Android linker 要求内部存储）",
}


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while True:
            b = f.read(1024 * 1024)
            if not b:
                break
            h.update(b)
    return h.hexdigest()


def main():
    out = os.path.join(ROOT, "resources", "packs")
    if "--out" in sys.argv:
        out = os.path.abspath(sys.argv[sys.argv.index("--out") + 1])
    manifests_dir = os.path.join(out, "manifests")
    os.makedirs(manifests_dir, exist_ok=True)
    created = datetime.date.today().isoformat()
    index_packs = []
    pack_manifests = []
    for p in PACKS:
        files = []
        total = 0
        for src_rel, arc, kind, target, required in p["files"]:
            src = os.path.join(ROOT, src_rel)
            if not os.path.isfile(src):
                raise SystemExit("missing source file: " + src)
            size = os.path.getsize(src)
            total += size
            files.append({
                "path": arc,
                "kind": kind,
                "target": target,
                "required": required,
                "size": size,
                "sha256": sha256_file(src),
            })
        manifest = {
            "schema": 1,
            "packId": p["packId"],
            "displayName": p["displayName"],
            "packVersion": PACK_VERSION,
            "createdAt": created,
            "appVariants": p["appVariants"],
            "description": p["description"],
            "estimatedInstallBytes": total,
            "files": files,
        }
        for key in ("deviceConstraints", "extraRequiredBytes", "recommendedPacks"):
            if key in p:
                manifest[key] = p[key]
        manifest_bytes = (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
        manifest_sidecar = os.path.join(manifests_dir, p["packId"] + ".json")
        with open(manifest_sidecar, "wb") as f:
            f.write(manifest_bytes)
        out_zip = os.path.join(out, p["filename"])
        tmp_zip = out_zip + ".part"
        if os.path.exists(tmp_zip):
            os.remove(tmp_zip)
        with zipfile.ZipFile(tmp_zip, "w", allowZip64=True) as zf:
            zi = zipfile.ZipInfo("manifest.json", date_time=(2026, 12, 17, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zf.writestr(zi, manifest_bytes)
            for (src_rel, arc, _, _, _), fmeta in zip(p["files"], files):
                src = os.path.join(ROOT, src_rel)
                zf.write(src, arc, compress_type=zipfile.ZIP_STORED)
                info = zf.getinfo(arc)
                if info.file_size != fmeta["size"]:
                    raise SystemExit("zip size mismatch: " + arc)
        os.replace(tmp_zip, out_zip)
        zip_size = os.path.getsize(out_zip)
        zip_sha = sha256_file(out_zip)
        entry = {
            "packId": p["packId"],
            "displayName": p["displayName"],
            "packVersion": PACK_VERSION,
            "file": p["filename"],
            "size": zip_size,
            "sha256": zip_sha,
            "appVariants": p["appVariants"],
            "description": p["description"],
            "estimatedInstallBytes": total,
        }
        for key in ("deviceConstraints", "extraRequiredBytes", "recommendedPacks"):
            if key in p:
                entry[key] = p[key]
        index_packs.append(entry)
        pack_manifests.append((p, manifest, zip_size, zip_sha, total))
        print("built", p["filename"], zip_size, zip_sha)

    index = {
        "schema": 1,
        "generatedAt": created,
        "format": "zip（ZIP_STORED，manifest.json 在根目录）",
        "packs": index_packs,
    }
    index_path = os.path.join(out, "index.json")
    with open(index_path, "w", encoding="utf-8") as f:
        json.dump(index, f, ensure_ascii=False, indent=2)
        f.write("\n")

    # SHA256SUMS for zips + manifests + index
    sums = []
    for p, _, _, zip_sha, _ in pack_manifests:
        sums.append((zip_sha, p["filename"]))
    for p in PACKS:
        rel = os.path.join("manifests", p["packId"] + ".json")
        sums.append((sha256_file(os.path.join(out, rel)), rel.replace(os.sep, "/")))
    sums.append((sha256_file(index_path), "index.json"))
    with open(os.path.join(out, "SHA256SUMS"), "w", encoding="utf-8", newline="\n") as f:
        for h, name in sums:
            f.write("%s *%s\n" % (h, name))

    # README
    def mb(n):
        return "%.1f MiB" % (n / 1048576.0)
    lines = []
    lines.append("# 模型压缩包（Model Packs）\n")
    lines.append("本目录由 `scripts/build-model-packs.py` 从 `resources/models/` 自动生成，用于“下载对应 App 模型包 → 一键导入全部模型”的交付方式。\n")
    lines.append("> 说明：模型文件（GGUF/ONNX/QNN .so）本身已是高熵数据，zip 使用 `ZIP_STORED`（不压缩）仅作为容器与完整性单元，包体积不会明显小于原始模型；优势是清单统一、一次导入、逐文件 SHA-256 校验、未来在线下载复用同一安装器。\n")
    lines.append("## 1. 模型包列表\n")
    lines.append("| 文件 | packId | 适用 App | 内容 | 包体积 | SHA-256 |\n|---|---|---|---|---:|---|\n")
    for p, manifest, zsize, zsha, total in pack_manifests:
        contents = " + ".join(x["kind"] for x in manifest["files"])
        apps = ", ".join(p["appVariants"])
        lines.append("| `%s` | `%s` | %s | %s（安装约 %s） | %s | `%s` |\n" % (
            p["filename"], p["packId"], apps, contents, mb(total), mb(zsize), zsha))
    lines.append("\n**完整包说明**：\n")
    lines.append("- `HyTrans-FullPack-1.0.0.zip`：HyTrans 一包搞定（HY-MT3-1.8B + SenseVoice + PP-OCRv6 small）。\n")
    lines.append("- `VoxTrans-FullPack-1.0.0.zip`：VoxTrans 一包搞定（VoxNexus-MT-0.6B + SenseVoice + PP-OCRv6 small）。\n")
    lines.append("- `Parakeet-CPU-Pack-1.0.0.zip`：可选外语语音 CPU 模型，两版本通用，也是 QNN 的 CPU 兜底。\n")
    lines.append("- `Parakeet-QNN-v75-Pack-1.0.0.zip`：仅 VoxTrans + 骁龙 SM8650/SM8635/SM7675（HTP v75）；仅含 QNN 模型 4 文件，**不含**首次生成的约 617 MB NPU context 缓存（首次加载生成约 12–28 秒，仅首次，之后复用）；建议同时导入 CPU 兜底包。\n")
    lines.append("- `Huihui-HY-MT1.5-1.8B-Pack-1.0.0.zip`：可选 HyTrans 备用翻译模型。\n")
    lines.append("\n## 2. 压缩包内部结构\n")
    lines.append("```\nmanifest.json\nmodels/...      # 翻译模型（Hy-MT3 / VoxNexus / Huihui）\nasr/...        # SenseVoice model.int8.onnx + tokens.txt\nocr/...        # PP-OCRv6 det/rec/dict + cls\nparakeet/...   # Parakeet CPU GGUF\nparakeet_qnn/  # Parakeet QNN libencoder/libdecoder/libjoiner/tokens.txt\n```\n")
    lines.append("每个 zip 根目录包含 `manifest.json`（schema、packId、packVersion、appVariants、deviceConstraints、files[路径/类型/目标目录/size/sha256]），App 导入时应：检查 App 变体/设备约束 → 检查可用空间（`estimatedInstallBytes + extraRequiredBytes + 余量`）→ 解压到临时目录并逐文件校验 size/SHA-256（防 Zip Slip）→ 全部通过后原子替换 → 清理旧 QNN context（如有）→ 刷新引擎/ASR/OCR 状态。\n")
    lines.append("## 3. 目标目录映射\n")
    for k, v in TARGET_HELP.items():
        lines.append("- `%s` → `%s`\n" % (k, v))
    lines.append("\n## 4. 导入后说明\n")
    lines.append("- 完整包含翻译模型后，HyTrans/VoxTrans 会在模型列表自动显示并可直接「加载」；VoxNexus 模型为内置模型时标记「内置」不可删除，手动导入包覆盖同模型时保留文件有效性。\n")
    lines.append("- QNN 模型必须位于 App 内部存储 `files/parakeet_qnn/`，不能放在外部存储；`Parakeet-QNN-v75-Pack` 已按 `parakeet_qnn_internal` 标注。\n")
    lines.append("- 压缩包不改变模型许可证：见根目录 `THIRD_PARTY_NOTICES.md` 与 `resources/licenses/`；分发模型包/内置模型的 APK 前请随附对应许可文本。\n")
    lines.append("\n## 5. 未来在线下载复用\n")
    lines.append("- `index.json` 可直接作为远端模型包索引（file/size/sha256/appVariants/deviceConstraints/estimatedInstallBytes/extraRequiredBytes）。\n")
    lines.append("- 下载 `.part`（支持 Range 断点续传）→ 校验整包 SHA-256 → 交给与本地导入相同的安装器（manifest 校验 + 原子释放）。\n")
    lines.append("\n## 6. 重新生成\n")
    lines.append("```bash\npython scripts/build-model-packs.py\n# 校验\ncd resources/packs && sha256sum -c SHA256SUMS\n```\n")
    with open(os.path.join(out, "README.md"), "w", encoding="utf-8", newline="\n") as f:
        f.write("".join(lines))
    print("wrote index.json, manifests, SHA256SUMS, README.md ->", out)


if __name__ == "__main__":
    main()
