#!/usr/bin/env python3
# Build two app-specific offline model packs (one zip per app, one import action):
#   HyTrans-FullPack-1.0.0.zip  = Hy-MT3 + SenseVoice + PP-OCRv6 small + Parakeet CPU
#   VoxTrans-FullPack-1.0.0.zip = VoxNexus + SenseVoice + PP-OCRv6 small + Parakeet CPU + Parakeet QNN v75
# Each zip contains manifest.json (first entry), models, per-file SHA-256, pack SHA-256 in SHA256SUMS/index.json.
# Usage: python scripts/build-model-packs.py
import hashlib
import json
import os
import sys
import datetime
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PACK_VERSION = "1.0.0"
QNN_CONSTRAINTS = {
    "qualcomm": True,
    "socModels": ["SM8650", "SM8635", "SM7675"],
    "htp": "v75"
}
QNN_EXTRA_BYTES = 650000000

# (src relative to project root, path inside zip, kind, target, required, extra meta dict or None)
ASR_FILES = [
    ("resources/models/SenseVoice/model.int8.onnx", "asr/model.int8.onnx", "asr_model", "asr", True, None),
    ("resources/models/SenseVoice/tokens.txt", "asr/tokens.txt", "asr_tokens", "asr", True, None),
]
OCR_FILES = [
    ("resources/models/ppocr/PP-OCRv6_det_small.onnx", "ocr/PP-OCRv6_det_small.onnx", "ocr_det", "ocr", True, None),
    ("resources/models/ppocr/PP-OCRv6_rec_small.onnx", "ocr/PP-OCRv6_rec_small.onnx", "ocr_rec", "ocr", True, None),
    ("resources/models/ppocr/ppocrv6_dict.txt", "ocr/ppocrv6_dict.txt", "ocr_dict", "ocr", True, None),
    ("resources/models/ppocr/ch_ppocr_mobile_v2.0_cls_mobile.onnx", "ocr/ch_ppocr_mobile_v2.0_cls_mobile.onnx", "ocr_cls", "ocr", True, None),
]
HYMT3_FILES = [
    ("resources/models/Hy-MT3-1.8B-Q4_K_M.gguf", "models/Hy-MT3-1.8B-Q4_K_M.gguf", "translation", "models", True, None),
]
VOX_FILES = [
    ("resources/models/VoxNexus-MT-0.6B-Q4_0.gguf", "models/VoxNexus-MT-0.6B-Q4_0.gguf", "translation", "models", True, None),
]
PARAKEET_CPU_FILES = [
    ("resources/models/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf",
     "parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf", "asr_parakeet_cpu", "parakeet", True, None),
]
PARAKEET_QNN_FILES = [
    ("resources/models/parakeet_qnn/libencoder.so", "parakeet_qnn/libencoder.so", "qnn_encoder", "parakeet_qnn_internal", True,
     {"deviceConstraints": QNN_CONSTRAINTS, "extraRequiredBytes": QNN_EXTRA_BYTES}),
    ("resources/models/parakeet_qnn/libdecoder.so", "parakeet_qnn/libdecoder.so", "qnn_decoder", "parakeet_qnn_internal", True,
     {"deviceConstraints": QNN_CONSTRAINTS}),
    ("resources/models/parakeet_qnn/libjoiner.so", "parakeet_qnn/libjoiner.so", "qnn_joiner", "parakeet_qnn_internal", True,
     {"deviceConstraints": QNN_CONSTRAINTS}),
    ("resources/models/parakeet_qnn/tokens.txt", "parakeet_qnn/tokens.txt", "qnn_tokens", "parakeet_qnn_internal", True,
     {"deviceConstraints": QNN_CONSTRAINTS}),
]

PACKS = [
    {
        "packId": "hymt-full",
        "displayName": "HyTrans 完整离线模型包",
        "description": "HyTrans 一包导入全部模型：Hy-MT3-1.8B 翻译 + SenseVoice 语音识别 + PP-OCRv6 small OCR + Parakeet 0.6B CPU 外语语音（25 种欧洲语言）",
        "appVariants": ["hymt"],
        "filename": "HyTrans-FullPack-1.0.0.zip",
        "files": HYMT3_FILES + ASR_FILES + OCR_FILES + PARAKEET_CPU_FILES,
        "notes": "Parakeet CPU 为可选增强但已包含在本包内；语音引擎默认自动路由（中/英/日韩粤 SenseVoice，其他欧洲语言 Parakeet）。",
    },
    {
        "packId": "vox-full",
        "displayName": "VoxTrans 完整离线模型包",
        "description": "VoxTrans 一包导入全部模型：VoxNexus-MT-0.6B 翻译 + SenseVoice 语音识别 + PP-OCRv6 small OCR + Parakeet 0.6B CPU + Parakeet QNN 模型（仅骁龙 HTP v75 生效）",
        "appVariants": ["voxnexus"],
        "filename": "VoxTrans-FullPack-1.0.0.zip",
        "files": VOX_FILES + ASR_FILES + OCR_FILES + PARAKEET_CPU_FILES + PARAKEET_QNN_FILES,
        "notes": "Parakeet QNN 文件带 deviceConstraints（骁龙 SM8650/SM8635/SM7675、HTP v75）：支持设备安装到内部 files/parakeet_qnn 并可在首次加载时生成约 617MB NPU 缓存（约 12–28 秒，仅首次）；不支持的设备导入时可跳过这些文件，CPU 翻译/SenseVoice/OCR/Parakeet CPU 不受影响。",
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


def build_manifest(p, created):
    files = []
    total = 0
    for src_rel, arc, kind, target, required, extra in p["files"]:
        src = os.path.join(ROOT, src_rel)
        if not os.path.isfile(src):
            raise SystemExit("missing source file: " + src)
        size = os.path.getsize(src)
        total += size
        fm = {
            "path": arc,
            "kind": kind,
            "target": target,
            "required": required,
            "size": size,
            "sha256": sha256_file(src),
        }
        if extra:
            fm.update(extra)
        files.append(fm)
    manifest = {
        "schema": 1,
        "packId": p["packId"],
        "displayName": p["displayName"],
        "packVersion": PACK_VERSION,
        "createdAt": created,
        "appVariants": p["appVariants"],
        "description": p["description"],
        "notes": p.get("notes", ""),
        "estimatedInstallBytes": total,
        "files": files,
    }
    return manifest, total


def main():
    out = os.path.join(ROOT, "resources", "packs")
    if "--out" in sys.argv:
        out = os.path.abspath(sys.argv[sys.argv.index("--out") + 1])
    manifests_dir = os.path.join(out, "manifests")
    os.makedirs(manifests_dir, exist_ok=True)
    created = datetime.date.today().isoformat()
    index_packs = []
    pack_results = []
    for p in PACKS:
        manifest, total = build_manifest(p, created)
        manifest_bytes = (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
        with open(os.path.join(manifests_dir, p["packId"] + ".json"), "wb") as f:
            f.write(manifest_bytes)
        out_zip = os.path.join(out, p["filename"])
        tmp_zip = out_zip + ".part"
        if os.path.exists(tmp_zip):
            os.remove(tmp_zip)
        with zipfile.ZipFile(tmp_zip, "w", allowZip64=True) as zf:
            zi = zipfile.ZipInfo("manifest.json", date_time=(2026, 12, 17, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zf.writestr(zi, manifest_bytes)
            for (src_rel, arc, _, _, _, _) in p["files"]:
                src = os.path.join(ROOT, src_rel)
                zf.write(src, arc, compress_type=zipfile.ZIP_STORED)
                if zf.getinfo(arc).file_size != os.path.getsize(src):
                    raise SystemExit("zip size mismatch: " + arc)
        os.replace(tmp_zip, out_zip)
        zip_size = os.path.getsize(out_zip)
        zip_sha = sha256_file(out_zip)
        index_packs.append({
            "packId": p["packId"],
            "displayName": p["displayName"],
            "packVersion": PACK_VERSION,
            "file": p["filename"],
            "size": zip_size,
            "sha256": zip_sha,
            "appVariants": p["appVariants"],
            "description": p["description"],
            "estimatedInstallBytes": total,
        })
        pack_results.append((p, manifest, zip_size, zip_sha, total))
        print("built", p["filename"], zip_size, zip_sha)

    index = {
        "schema": 1,
        "generatedAt": created,
        "format": "zip（ZIP_STORED，manifest.json 在根目录；每 App 仅一个离线模型包）",
        "packs": index_packs,
    }
    index_path = os.path.join(out, "index.json")
    with open(index_path, "w", encoding="utf-8") as f:
        json.dump(index, f, ensure_ascii=False, indent=2)
        f.write("\n")

    # Remove obsolete packs/manifests from earlier per-model layout
    keep = set(p["filename"] for p in PACKS) | {"README.md", "SHA256SUMS", "index.json"}
    keep_manifests = set(p["packId"] + ".json" for p in PACKS)
    for name in os.listdir(out):
        if name.endswith(".zip") and name not in keep:
            os.remove(os.path.join(out, name))
            print("removed obsolete", name)
    for name in os.listdir(manifests_dir):
        if name.endswith(".json") and name not in keep_manifests:
            os.remove(os.path.join(manifests_dir, name))
            print("removed obsolete manifest", name)

    sums = []
    for p, _, _, zip_sha, _ in pack_results:
        sums.append((zip_sha, p["filename"]))
    for p in PACKS:
        rel = "manifests/" + p["packId"] + ".json"
        sums.append((sha256_file(os.path.join(out, rel)), rel))
    sums.append((sha256_file(index_path), "index.json"))
    with open(os.path.join(out, "SHA256SUMS"), "w", encoding="utf-8", newline="\n") as f:
        for h, name in sums:
            f.write("%s *%s\n" % (h, name))

    def mb(n):
        return "%.1f MiB" % (n / 1048576.0)

    lines = []
    lines.append("# 模型压缩包（每 App 一个离线完整包）\n\n")
    lines.append("本目录由 `scripts/build-model-packs.py` 自动生成，采用“**每个 App 一个离线完整模型包，导入一次即可**”的策略（当前 App 在设置页顶部「导入离线模型包」导入；旧版 1.9.9+ / 1.4.5+ 为模型卡内「导入模型包」）：\n\n")
    lines.append("- **HyTrans**：`HyTrans-FullPack-1.0.0.zip` = Hy-MT3-1.8B + SenseVoice + PP-OCRv6 small + Parakeet CPU\n")
    lines.append("- **VoxTrans**：`VoxTrans-FullPack-1.0.0.zip` = VoxNexus-MT-0.6B + SenseVoice + PP-OCRv6 small + Parakeet CPU + Parakeet QNN（v75 条件文件）\n\n")
    lines.append("> 说明：模型文件（GGUF/ONNX/QNN .so）本身已是高熵数据，zip 使用 `ZIP_STORED`（不压缩）仅作为统一容器与完整性单元，包体积不会明显小于原始模型；优势是一个包一次导入、清单统一、逐文件 SHA-256 校验、未来在线下载可复用同一安装器。\n\n")
    lines.append("## 1. 模型包列表\n\n")
    lines.append("| 文件 | packId | 适用 App | 内容 | 包体积 | SHA-256 |\n|---|---|---|---|---:|---|\n")
    for p, manifest, zsize, zsha, total in pack_results:
        kinds = []
        for fm in manifest["files"]:
            k = fm["kind"]
            if k not in kinds:
                kinds.append(k)
        apps = ", ".join(p["appVariants"])
        lines.append("| `%s` | `%s` | %s | %s（安装约 %s） | %s | `%s` |\n" % (
            p["filename"], p["packId"], apps, " + ".join(kinds), mb(total), mb(zsize), zsha))
    lines.append("\n**注意事项**：\n")
    lines.append("- **HyTrans 包**包含 Parakeet CPU（约 463 MiB）；导入后翻译、语音、OCR、欧洲语音全部就绪。\n")
    lines.append("- **VoxTrans 包**包含 Parakeet QNN 4 文件（约 596 MiB，manifest 中带 `deviceConstraints`: Qualcomm + SM8650/SM8635/SM7675 + HTP v75）：\n")
    lines.append("  - 支持的骁龙 HTP v75 设备：安装到内部 `files/parakeet_qnn/`；首次加载 QNN 时生成约 617 MB context 缓存（约 12–28 秒，仅首次），之后复用约 1.7–2.4 秒；Parakeet CPU 包内自带，可自动兜底。\n")
    lines.append("  - 不支持的设备（天玑/其他骁龙）：安装器应跳过带 `deviceConstraints` 的 QNN 文件（不报错、不占内部存储），CPU 翻译/SenseVoice/OCR/Parakeet CPU 全部正常。\n")
    lines.append("- 不再单独提供 Huihui 备用模型包；如需要可手动导入 GGUF。\n\n")
    lines.append("## 2. 压缩包内部结构\n\n")
    lines.append("```\nmanifest.json\nmodels/...        # Hy-MT3 / VoxNexus\nasr/...           # SenseVoice model.int8.onnx + tokens.txt\nocr/...           # PP-OCRv6 det/rec/dict + cls\nparakeet/...      # Parakeet CPU GGUF\nparakeet_qnn/...  # 仅 VoxTrans：QNN libencoder/libdecoder/libjoiner/tokens.txt\n```\n\n")
    lines.append("`manifest.json` 字段：`schema`、`packId`、`packVersion`、`appVariants`、`estimatedInstallBytes`、`files[]`（`path/kind/target/required/size/sha256`，QNN 文件附加 `deviceConstraints/extraRequiredBytes`）。\n\n")
    lines.append("App 导入流程要求：检查 App 变体（`appVariants`）→ 检查可用空间（`estimatedInstallBytes + 需要安装文件的 extraRequiredBytes + 余量`）→ 解压到临时目录并逐文件校验大小/SHA-256（防 Zip Slip，拒绝未知/越界路径）→ 全部通过后原子替换到目标目录 → 刷新模型/ASR/OCR/引擎状态；QNN 文件更新后清理旧 context。\n\n")
    lines.append("## 3. 目标目录映射\n\n")
    for k, v in TARGET_HELP.items():
        lines.append("- `%s` → `%s`\n" % (k, v))
    lines.append("\n## 4. 导入后说明\n\n")
    lines.append("- 两个完整包内均包含对应 App 的翻译、SenseVoice 语音、OCR 与 Parakeet CPU 模型；VoxTrans 骁龙 HTP v75 还包含 Parakeet QNN；模型列表按当前使用/已加载显示；手动导入完整包覆盖/补齐同文件时校验 SHA-256 后原子替换。\n")
    lines.append("- QNN 模型必须位于 App 内部存储 `files/parakeet_qnn/`，不能放外部存储。\n")
    lines.append("- 压缩包不改变模型许可证：见根目录 `THIRD_PARTY_NOTICES.md` 与 `resources/licenses/`；分发模型包/APK 前请随附对应许可文本。\n\n")
    lines.append("## 5. 未来在线下载复用\n\n")
    lines.append("- `index.json` 可直接作为远端模型包索引（file/size/sha256/appVariants/estimatedInstallBytes）。\n")
    lines.append("- 下载 `.part`（支持 Range 断点续传）→ 校验整包 SHA-256 → 交给与本地导入相同的安装器。\n\n")
    lines.append("## 6. 重新生成与校验\n\n")
    lines.append("```bash\npython scripts/build-model-packs.py\ncd resources/packs && sha256sum -c SHA256SUMS\n```\n")
    with open(os.path.join(out, "README.md"), "w", encoding="utf-8", newline="\n") as f:
        f.write("".join(lines))
    print("wrote index.json, manifests, SHA256SUMS, README.md ->", out)


if __name__ == "__main__":
    main()
