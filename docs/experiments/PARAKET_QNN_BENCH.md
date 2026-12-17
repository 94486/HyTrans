# Parakeet TDT QNN / Hexagon NPU 对比测试报告

- 测试日期：2026-12-17
- 测试设备：Lenovo TB710FU（SM8650Q / 骁龙 8 Gen 3 / Hexagon HTP v75 / Android 16 / 7.6 GB RAM）
- 测试对象：Parakeet TDT 0.6B v3
  - 基线：当前项目 `transcribe.cpp v0.6.0 + ggml CPU`，模型 `parakeet-tdt-0.6b-v3-Q4_K_M.gguf`（463 MB）
  - 实验：`sherpa-onnx 2.0.2`（官方 QNN 预编译 JNI）+ `provider=qnn`、`model_type=nemo_transducer`、`htpPerfMode=true`
    - QNN 模型：`sherpa-onnx-qnn-parakeet-tdt-0.6b-v3-10s-android-aarch64`（`libencoder.so` 566 MB、`libdecoder.so` 23 MB、`libjoiner.so` 6.4 MB、`tokens.txt`；10 秒固定输入窗口）
    - QNN 运行库：官方 QNN 预编译 APK 内 `libQnnHtp.so` / `libQnnHtpPrepare.so` / `libQnnSystem.so` / `libQnnHtpV75Stub.so` / `libQnnHtpV75Skel.so`
- 测试音频：QNN 模型发布包 `test_wavs/{0,1,2}.wav`（16 kHz 单声道 16-bit，6.625s / 16.715s / 7.435s）
- 测试方式：应用内基准方法；先加载引擎并预热 1 次，再重复计时；CPU 4 线程，QNN 模型固定 10 秒窗口（超过 10 秒输入被截断，短于 10 秒补齐到 10 秒）。

## 1. 测试结果（热态，单位 ms）

| 音频 | 时长 | CPU (transcribe.cpp Q4_K_M) | CPU RTF | QNN (HTP v75) | QNN RTF* | 加速比 |
|---|---:|---:|---:|---:|---:|---:|
| `0.wav` | 6.625 s | 875 / 904 / 905 / 920（均值 901） | 0.132–0.139 | 249 / 255 / 264 / 254 / 256（均值 256） | 0.0386 | **约 3.5×** |
| `1.wav` | 16.715 s | 2405 / 2418 / 2441 / 2444（均值 2427） | 0.144–0.146 | 255 / 252 / 254 / 263 / 250（均值 255，截断为 10s） | 0.0255（按 10s） | 按 10s 分段约 **4–5×** |
| `2.wav` | 7.435 s | 1087 / 1083 / 1116 / 1094（均值 1095） | 0.146–0.150 | 258 / 254 / 257 / 248 / 242（均值 252） | 0.034 | **约 4.3×** |

\* QNN 10 秒窗口会固定处理 10 秒；RTF 对短于 10 秒的音频按实际时长计算，`1.wav` 按有效 10 秒计算。

补充数据：
- CPU 模型加载：约 367–394 ms。
- QNN 首次加载（无 context 缓存，需要 `libQnnHtpPrepare.so` 运行时生成 context）：**27.825 s**；生成 context binary 后再次加载：**1.7–2.4 s**。
- QNN 首次生成 context binary 约 617 MB（`encoder.bin` 588 MB、`decoder.bin` 23 MB、`joiner.bin` 6.2 MB），加上模型 `.so` 596 MB，内部存储共约 1.2 GB；QNN 运行库（仅 v75，含 71 MB `libQnnHtpPrepare.so`）约 86 MB，实验 APK 从约 94 MB 增至约 176 MB。
- 准确度：`0.wav`、`2.wav` 与 CPU 输出逐字一致；`1.wav`（16.7s）被 10 秒窗口截断，输出缺少后半句（属固定窗口预期行为，接入时需沿用现有 ≤10 秒分块流式框架）。
- `htpPerfMode=false` 时 QNN 耗时明显不稳定且更慢（0.wav 668–692 ms、2.wav 1513–2188 ms）；启用 `htpPerfMode=true` 后才稳定到约 250 ms/10s。

## 2. 关键约束与踩坑

1. **QNN 模型 `.so` 必须放在应用内部存储**（`getFilesDir()`/`/data/data/<pkg>/files`）。Android linker namespace 禁止从 `/storage/emulated/0/Android/data/...` `dlopen` 模型库，会报 `library ... is not accessible for the namespace`。
2. **不能与 Hexagon 翻译引擎并发使用 HTP**：当 HyTrans 的 `llama-server` 以 `-ngl 99 --device HTP0` 运行时启动 QNN Parakeet，应用被系统杀死（首次 context 生成阶段以及已缓存 context 阶段均复现，并伴随系统服务/内存异常）；先停止翻译引擎后再运行 QNN 则稳定完成全部测试。也就是说，在 8 GB 内存的 SM8650 上，当前方案不能同时占用 Hexagon 运行 Hy-MT3 与 Parakeet QNN。
3. **需要首次初始化时间窗**：无 context 文件时首次加载约 28 秒；需要生成并持久化约 617 MB context binary，之后启动约 2 秒。
4. **固定 10 秒窗口**：QNN 不支持动态输入形状，短音频补齐、长音频截断；需要与现有 5s+静音/10s 硬切分段框架配合使用。
5. **包体与存储膨胀**：QNN 运行库（仅单代 HTP）+ 模型 + context 约 1.3 GB；若支持多代骁龙需再带入各版本 Stub/Skel 库。QNN 运行库分发需遵守 Qualcomm 许可条款。

## 3. 结论与建议

- **纯性能结论（独占 HTP 时）**：Parakeet TDT 迁移到 sherpa-onnx QNN/HTP 收益显著，热态每 10 秒音频约 250 ms，相比 CPU 的约 1.4 s/10s 提升约 4 倍，准确度一致；`htpPerfMode=true` 是关键。
- **集成可行性**：
  - 对 **VoxTrans**（翻译在 CPU，不使用 Hexagon）或 HyTrans 切换到 CPU 翻译后端时，QNN Parakeet 没有 HTP 冲突，最适合优先落地。
  - 对 **HyTrans 默认 Hexagon NPU 翻译**，每次语音识别若需卸载翻译引擎再重载（约 3.5 s），会抵消 ASR 节省的时间；除非做成“连续听写/长语音模式”独占 HTP，否则不建议直接替换当前 CPU Parakeet。
- **建议下一步（如确认推进）**：
  1. 在 VoxTrans（或 HyTrans CPU 后端）实现可选 Parakeet QNN 引擎，模型下载到内部存储并展示首次 28 秒 context 编译进度；
  2. 验证生成 context 后删除 `lib*.so` 是否仍可加载（可把约 1.2 GB 降到约 617 MB），以及是否可省略 `libQnnHtpPrepare.so` 的发布；
  3. 评估当前 `libmodel.so + context` 方式在 12/16 GB 骁龙设备上能否与 Hexagon 翻译共存（本机 8 GB 不可行）；
  4. SenseVoice QNN：因同样占用 HTP 且当前 CPU RTF 已约 0.02–0.03，优先级低于 Parakeet QNN；RapidOCRLite Vulkan：仅建议作为大图 OCR 实验，需另建 Vulkan 编译产物并做 A/B 对比。

> 本报告记录 2026-12-17 的临时分支对比实验。后续确认落地：VoxTrans 1.4.0 已集成可选 Parakeet QNN（仅 voxnexus，骁龙 SM8650/SM8635/SM7675 HTP v75，CPU GGUF 自动兜底；模型导入到内部存储 `files/parakeet_qnn/`），HyTrans 1.9.4 保持原方案不启用 QNN；SenseVoice QNN 与 RapidOCRLite Vulkan 暂不落地。实现细节与最终验收见 `docs/CHANGELOG.md`、`docs/FINAL_REPORT.md` 与 `docs/ARCHITECTURE.md`。
