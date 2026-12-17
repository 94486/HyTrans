# 原生库清单、来源与 16 KB 对齐说明（定版）

原生库按 flavor 分目录存放：

- `app/src/hymt/jniLibs/arm64-v8a/`：**30 个 `.so`**（约 88 MB），供 HyTrans 使用。
- `app/src/voxnexus/jniLibs/arm64-v8a/`：**18 个 `.so`**（约 47 MB），供 VoxTrans 使用。

两个目录中的 arm64 库均对齐到 16 KB（ELF `PT_LOAD p_align = 0x4000`），并全部以 STORED 方式打入 APK。**升级原生库前请先读完本文。**

## 1. HyTrans（hymt）：30 个 `.so`

### 1.1 llama.cpp（v1.6.0 起：llama.cpp 官方 Snapdragon 构建）
来源：GitHub `ggml-org/llama.cpp` Release **b13368** 的 `llama-b13368-bin-android-arm64-snapdragon.tar.gz`（SHA-256 `dcce19413c25b302410848bd38c3ca2af44839f4fb72933778870e914fdd83af`，MIT License），包含 CPU + Adreno OpenCL + Hexagon NPU 官方后端。

| 文件 | 说明 |
|---|---|
| `libllama_server.so` | 官方 `bin/llama-server` 改名（可执行入口） |
| `libllama-server-impl.so`、`libllama-common.so`、`libllama.so`、`libmtmd.so` | llama-server 实现与运行时 |
| `libggml.so`、`libggml-base.so`、`libggml-cpu.so`、`libggml-rpc.so`、`libggml-hexagon.so` | ggml 运行时、CPU 后端、RPC 与 Hexagon 后端 |
| `libggml-htp-v73/v75/v79/v81/v85.so` | Hexagon HTP 内核库（v73=8 Gen 2、**v75=8 Gen 3**、v79=8 Elite、v81=8 Elite Gen 5、v85） |

对官方包做的处理（v1.6.0）：
1. **去除调试段**：删除 `.debug*` / `.symtab` / `.strtab` 等，保留所有 `PT_LOAD` 与动态段；体积降至约 29 MB。
2. **移除 OpenCL 依赖链接**：Adreno OpenCL 对 Q4_K_M 输出乱码且更慢，未采用；将相关库 `DT_NEEDED` 中的 `libggml-opencl.so` 替换为 `libggml-base.so`，并把 `libggml.so` 对 `ggml_backend_opencl_reg` 的引用改为 `ggml_backend_rpc_reg`，从 APK 移除 `libggml-opencl.so`。
3. 保留防回退：库升级后确认 `--list-devices` 只剩 `HTP0`（无 `GPUOpenCL`）。

### 1.2 CPU 变体库（KleidiAI，v1.6.1 新增）
官方 Snapdragon 包只带通用 `libggml-cpu.so`（无 KleidiAI/armv9.2 优化，天玑实测仅 52/15.3 t/s）。用 llama.cpp b13368 源码 + NDK r29 + KleidiAI v1.32.0 编译 7 个 Android CPU 变体：
`libggml-cpu-android_armv8.0_1 / armv8.2_1 / armv8.2_2 / armv8.6_1 / armv9.0_1 / armv9.2_1 / armv9.2_2.so`（`-DGGML_BACKEND_DL=ON -DGGML_CPU_ALL_VARIANTS=ON -DGGML_CPU_KLEIDIAI=ON`，去调试段后约 1.7 MB/个）。
`libggml.so` 启动时扫描 nativeLibraryDir 中 `libggml-cpu-*.so`，按 CPU 特性自动选择最佳变体，无匹配时回退官方 `libggml-cpu.so`。实测：天玑 9400+ 自动选 armv9.2（prefill 78–97 / decode 20–22 t/s）；骁龙 8 Gen 3 自动选兼容变体（120 / 28.3 t/s，无 SIGILL）。

### 1.3 语音识别与运行库
| 文件 | 说明 |
|---|---|
| `libsherpa-onnx-jni.so` | sherpa-onnx 2.0.2 JNI（npm `@siteed/sherpa-onnx.rn@2.0.2`，Apache-2.0） |
| `libonnxruntime.so` | ONNX Runtime（同包提供，MIT） |
| `libc++_shared.so` | libc++ 运行时（Termux libc++ 30） |
| `libssl.so`、`libcrypto.so` | OpenSSL 3.6.5（Termux，已修正依赖名） |
| `libparakeet_jni.so` | Parakeet JNI **ARMv8.2 优化版**：transcribe.cpp v0.6.0 + ggml 静态链接，`-march=armv8.2-a+dotprod+i8mm+fp16`（约 3.28 MB，源码在 `third_party/parakeet_jni/`） |
| `libparakeet_jni_base.so` | Parakeet JNI **ARMv8-A 基线兜底版**（约 3.35 MB，供不支持 dotprod/i8mm/fp16 的旧设备，由 `ParakeetEngine` 按 `/proc/cpuinfo` 自动选择） |
| `libppocr_jni.so` | OCR JNI（v1.9.0 新增）：静态链接 RapidOCRLite v5.0.0a18（纯 C++20，Apache-2.0）+ `third_party/ppocr_jni/` 包装，strip 后约 1.7 MB |

## 2. VoxTrans（voxnexus）：18 个 `.so`

来源：VoxNexus MT 官方发布包 `voxnexus-mt-v0.1.3-android-arm64-v8a`（引擎 MIT License）+ 与 HyTrans 相同的 sherpa-onnx/ONNX Runtime。

| 文件 | 说明 |
|---|---|
| `libvoxnexus_cli.so` | 官方 `bin/voxnexus-mt-cli` 改名（可执行入口，常驻 worker） |
| `libvoxnexus-mt.so` | VoxNexus 引擎实现 |
| `libllama.so`、`libggml.so`、`libggml-base.so` | 运行时 |
| `libggml-cpu-android_armv8.0_1 / armv8.2_1 / armv8.2_2 / armv8.6_1 / armv9.0_1 / armv9.2_1 / armv9.2_2.so` | 官方引擎包附带的 CPU 变体（共 7 个） |
| `libc++_shared.so` | 官方引擎包附带的 libc++ 运行时 |
| `libsherpa-onnx-jni.so`、`libonnxruntime.so` | SenseVoice 语音识别（与 HyTrans 相同） |
| `libparakeet_jni.so` / `libparakeet_jni_base.so` | 可选 Parakeet 外语语音识别（与 HyTrans 相同的 ARMv8.2 优化版 + 基线兜底版） |
| `libppocr_jni.so` | OCR 引擎（与 HyTrans 相同，RapidOCRLite 静态链接，约 1.7 MB） |

- 依赖检查：`libvoxnexus_cli.so` 的 `DT_NEEDED` 为 `libvoxnexus-mt.so`、`libllama.so`、`libggml.so`、`libggml-base.so`、`libc++_shared.so`、`libm/libc/libdl` 等，不依赖 OpenSSL/OpenCL/Hexagon。
- VoxNexus 引擎不支持 Hexagon NPU，固定 CPU 运行；无 `libmtmd`/`libllama-server-impl`，不需要 `--mmproj`。
- 许可与模型限制见 `resources/licenses/voxnexus-mt/` 与 `THIRD_PARTY_NOTICES.md`。

### 2.1 Parakeet 外语语音 JNI（v1.7.0 新增，两个 flavor 共用）
- 源码：`handy-computer/transcribe.cpp` **v0.6.0**（MIT）+ 本工程 `third_party/parakeet_jni/` 包装。
- 构建：NDK r29 + CMake/Ninja，静态编译 `transcribe` + `ggml`（CPU 后端，关闭 Metal/Vulkan/CUDA/OpenMP/System BLAS），生成两个变体：
  - `libparakeet_jni.so`：`-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+i8mm+fp16`（配置日志确认 DOTPROD / MATMUL_INT8 / FP16_VECTOR_ARITHMETIC 全部通过）；
  - `libparakeet_jni_base.so`：不指定 `GGML_CPU_ARM_ARCH`（ARMv8-A 基线）。
  - 两者均以 `-Wl,-z,max-page-size=16384` 链接（ELF `p_align = 0x4000`）并 strip。
- 重编：`scripts/build-parakeet-jni.sh`（需设置 `ANDROID_HOME`/`ANDROID_NDK_HOME`，脚本会按需克隆 transcribe.cpp v0.6.0 到 `third_party/transcribe.cpp` 并同时产出上述两个库）。
- 依赖：`libc++_shared.so`、`liblog.so`、`libdl.so`、`libm.so`、`libc.so`；不依赖 OpenSSL/OpenCL/Hexagon。
- 模型：`resources/models/parakeet/parakeet-tdt-0.6b-v3-Q4_K_M.gguf`（485,425,504 字节，CC-BY-4.0）。

### 2.2 OCR JNI（PP-OCRv6 small / RapidOCRLite，v1.9.0 新增）
- 源码：`RapidAI/RapidOCRLite`（纯 C++20，无 ONNX Runtime/OpenCV，Apache-2.0）+ 本工程 `third_party/ppocr_jni/ppocr_jni.cpp`。
- 构建：`scripts/build-ppocr-jni.sh`（NDK r29 + CMake/Ninja）固定克隆 RapidOCRLite 提交 `3ee105a`（可通过 `RAPIDOCRLITE_REF` 覆盖，保证可复现），先静态编译 `librapidocrlite.a`（`PPOCR_BUILD_SHARED=OFF`、`PPOCR_BUILD_STATIC=ON`、关闭 Vulkan/Metal/examples/tests），再链接 `ppocr_jni`（`-Wl,-z,max-page-size=16384`），strip 后复制到两个 flavor 的 `jniLibs/arm64-v8a/libppocr_jni.so`（1,744,488 字节）。
- JNI 接口：`nativeInit(det,rec,dict,cls,threads)`、`nativeRecognize(rgb,w,h)`、`nativeRelease`；CPU 后端，`rec_parallelism = clamp(cores/2, 2, 4)`。
- 模型：`resources/models/ppocr/`（PP-OCRv6 det 9.9 MB / rec 21.2 MB / dict 75 KB + PP-OCRv4 cls 0.6 MB，Apache-2.0）。

## 3. 16 KB 页大小兼容

- `app/build.gradle`：`packaging { jniLibs { useLegacyPackaging = true } }`、`androidResources { noCompress += ["so"] }`、Manifest `android:extractNativeLibs="true"`；构建后必须 `zipalign -f -P 16 4` + `apksigner`（`scripts/build-and-sign.sh` / `.ps1` 已封装，两个 flavor 都执行）。
- 当前所有 arm64 `.so` 的 ELF `PT_LOAD p_align = 0x4000`，ZIP 中 `.so` 为 STORED 且数据偏移 16 KB 对齐（`zipalign -c -P 16 4` 通过）。
- `libggml-htp-v*.so` 为 Hexagon ELF32（`p_align=0x1000`），由 FastRPC/DSP 加载，不走 Android 64 位 linker；仍按 16 KB 做 ZIP 对齐。
- `resources/engine/termux-debs/` 与 `resources/engine/backup/` 为 v1.4 时代存档，v1.6.0 起不再打入 APK。

## 4. 真机测试记录（定版）

- 天玑 9400+（MT6991，Android 17）：CPU KleidiAI armv9.2 变体 prefill 78–97 / decode 20–22 t/s（App 内 21–22 tok/s）；Vulkan 实验对比 16.6/19.5 t/s 且更慢，已移除；Hexagon 不可用并禁用按钮。
- 骁龙 8 Gen 3（SM8650Q，Lenovo TB710FU，Android 16）：CPU 115.8/28.3 t/s；**Hexagon NPU HTP0 1083.6/36.3 t/s**（App 内 36 tok/s），Q4_K_M 译文正常。
- 注意：App 内 `LD_LIBRARY_PATH` 仅 Hexagon 模式追加 `/vendor/lib64`（FastRPC 需要）；CPU 模式不加，避免天玑厂商目录旧 `libc++.so` 干扰平台 `liblog.so` 解析。

## 5. 升级原生库建议

1. 下载新的 `llama-b<build>-bin-android-arm64-snapdragon.tar.gz` 并核对 HTP arch；
2. 去调试段（NDK `llvm-strip --strip-debug` 或 ELF 截断脚本）并回归 16 KB 对齐；
3. 如仍不用 OpenCL，按第 1.1 节第 2 步去掉 `libggml-opencl.so` 依赖；
4. 替换 `app/src/hymt/jniLibs/arm64-v8a/`（VoxNexus 升级同理替换 `app/src/voxnexus/jniLibs/arm64-v8a/` 中对应 Vox 文件），执行 `./scripts/build-and-sign.sh`；
5. 真机验证：HyTrans 骁龙 Hexagon NPU 翻译、回切 CPU；天玑 CPU；VoxTrans 中↔英；两版本均无 16 KB 弹窗。

## 6. 许可证
见根目录 `THIRD_PARTY_NOTICES.md`。
