# 骁龙 Hexagon NPU 后端（llama.cpp 官方 Snapdragon 原生包）

> 状态（v1.6.0）：**已集成并真机验证**。使用 llama.cpp 官方发布的 Android Snapdragon 预编译包（`llama-b13368-bin-android-arm64-snapdragon.tar.gz`），通过 `ggml-hexagon` + `HTP0` 在骁龙 Hexagon NPU 上运行。
>
> 实测设备：Lenovo TB710FU（骁龙 8 Gen 3 / SM8650Q / Hexagon v75 / Android 16）。
> Hy-MT3-1.8B **Q4_K_M 可直接运行**，无需转换模型。

## 1. 实测数据（Hy-MT3-1.8B-Q4_K_M，同 prompt）

| 后端 | prefill (t/s) | decode (t/s) | 说明 |
|---|---:|---:|---|
| CPU 通用（4 线程） | 115.8 | 28.3 | 默认兜底 |
| **Hexagon NPU（HTP0）** | **1083.6（约 9.4×）** | **36.3（+28%）** | 中↔英译文正确，App 端到端 `ready\|hexagon` |

- 启动参数：`-ngl 99 --device HTP0 -b 512 -ub 512`；
- 环境变量：`GGML_HEXAGON_DEVICES=HTP0`、`GGML_HEXAGON_LIBHTP_DIR=<nativeLibraryDir>`、`LD_LIBRARY_PATH=<nativeLibraryDir>:/vendor/lib64`（后者只在 Hexagon 模式追加）；
- App 内实测：译文 `0.6s · 37.0 tok/s`（端到端含网络回环、提示词模板与采样）。

## 2. 代码接入位置

| 位置 | 作用 |
|---|---|
| `HexagonBackend.java` | 判定条件（骁龙 + 打包了 `libggml-hexagon.so` 与 `libggml-htp-v*.so`）与不可用原因 |
| `EngineCapabilities.java` | 上报 `hexagon:{available,packaged,htpLib,reason}` 与 `backends:[cpu, hexagon]` |
| `MainActivity.startServer` | `backend="hexagon"` 时传 `-ngl 99 --device HTP0` 与 Hexagon 环境变量；失败或进程退出上报 error，JS 自动回退 CPU |
| `app.js` / `index.html` | 设置页「加速后端」：CPU 通用 / Hexagon NPU（非骁龙设备禁用并显示原因） |
| `app/src/hymt/jniLibs/arm64-v8a/` | llama.cpp b13368 官方 Snapdragon 包官方库（去调试段、去除 OpenCL 依赖链接）+ `libggml-htp-v73/v75/v79/v81/v85.so`（覆盖骁龙 8 Gen 2~8 Elite Gen 5）；仅 HyTrans 变体使用 |

> VoxTrans（`voxnexus` flavor）只打包 VoxNexus CPU 引擎，不包含 `libggml-hexagon.so` / `libggml-htp-v*.so`，设置页也隐藏加速后端卡片。VoxTrans 1.4.0 起额外仅打包 Qualcomm QNN v75 运行库，用于可选的 Parakeet TDT QNN 语音识别（Hexagon HTP v75，CPU 自动兜底），不用于翻译引擎；HyTrans 不启用 QNN，保持原方案。SenseVoice QNN 与 RapidOCRLite Vulkan 暂不落地。

## 3. 已排除的方案

- **Adreno OpenCL GPU**：官方包 `GPUOpenCL` 可加载，但 Q4_K_M 输出乱码（`新增兮兮兮…`），decode 也低于 CPU（22.3 vs 28.3 t/s），不可用，未纳入。相关库已从 APK 移除（`libggml-opencl.so` 及对 `libOpenCL.so` 的依赖链接）。
- **Vulkan（用于天玑）**：天玑 9400+ 实测 Vulkan 16.6/19.5 t/s，明显弱于 CPU 86–89/23–24 t/s，已移除。
- **MediaTek NPU**：天玑 NPU 需 NeuroPilot SDK + 专用编译模型（不兼容 GGUF，迭代不便），暂不接入；天玑使用调优 CPU 通用。
- **GenieX/QAIRT**：官方 Android 仅验证 SM8750/SM8850；当前用 llama.cpp 官方 Hexagon 后端即可覆盖 SM8650（v75），无需额外 AAR。

## 4. 已知限制

- 仅限高通骁龙设备；非骁龙设备按钮禁用并回退 CPU。
- HyTrans 的 Hexagon 翻译引擎切到后台时不会自动停止（`libllama_server.so` 子进程仍占用 HTP 与内存）；v1.9.6/1.4.2 起 VoxTrans 在加载 Parakeet QNN 前会自动发送广播请求 HyTrans 停止 Hexagon 引擎，HyTrans 启动 Hexagon 前也会请求 VoxTrans 释放 QNN（v1.9.7 修复 loading 阶段停不干净的竞态）；旧版本 App 仍需手动先在 HyTrans 停止翻译引擎。
- 首次加载模型/首个请求包含 HTP 初始化与 kernel 缓存建立；持续高负载可能受散热影响（`GGML_HEXAGON_POWER_MODE` 默认 burst）。
- `libggml-htp-v*.so` 为 Hexagon ELF32（`p_align=0x1000`，由 FastRPC 加载，不走 Android 64 位 linker）；其余 arm64 库均 `p_align=0x4000`。
- `uses-native-library` 声明了 `libcdsprpc.so` / `libadsprpc.so`；子进程仍需 `LD_LIBRARY_PATH` 追加 `/vendor/lib64`（仅 Hexagon 模式，避免影响其他平台）。

## 5. 升级 llama.cpp 原生库

1. 从 llama.cpp Releases 获取新的 `llama-b<build>-bin-android-arm64-snapdragon.tar.gz`；
2. 用 `docs/NATIVE_LIBS.md` 第 4 节步骤去除调试段（当前各库 75–12 MB → 1.1–7.9 MB），并对 server-impl/llama-common/llama/mtmd/ggml 与 `llama-server` 去掉 `libggml-opencl.so` 依赖（当前版本未使用 OpenCL）；
3. 更新 `app/src/hymt/jniLibs/arm64-v8a/` 与 `libggml-htp-v*.so`，`./scripts/build-and-sign.sh` 重建并做 16 KB 对齐校验；
4. 真机验证：设置 → 加速后端切 Hexagon NPU，翻译页中↔英各测一次，并回切 CPU 确认兜底。
