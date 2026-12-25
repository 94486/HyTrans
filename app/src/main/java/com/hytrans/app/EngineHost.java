package com.hytrans.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 进程内唯一翻译引擎管理者：HyTrans llama-server 进程 或 VoxTrans CLI worker 池。
 * 从 MainActivity 迁出，使前台服务在 Activity 销毁后仍可拥有引擎。
 * 每个 App 进程独立，互不共享。
 */
public class EngineHost {
    private static final String TAG = "HyTrans";
    private static EngineHost instance;

    public interface Listener {
        void onServerStatus(JSONObject snapshot);
        void onBusyChanged();
    }

    public static synchronized EngineHost get(Context context) {
        if (instance == null) instance = new EngineHost(context.getApplicationContext());
        return instance;
    }

    private final Context app;
    private final boolean voxVariant;
    private final File serverLog;
    private final File voxLog;
    private final ExecutorService engineExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "hytrans-engine");
        t.setDaemon(true);
        return t;
    });

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private volatile Process serverProcess;
    private volatile String serverState = "stopped";
    private volatile String activeBackend = EngineCapabilities.BACKEND_CPU;
    private volatile int serverPort = 0;
    private volatile String serverError = "";
    private volatile String activeModelPath = "";
    private volatile int activeThreads = 4;
    private volatile int activeCtx = 2048;
    private final AtomicInteger serverGen = new AtomicInteger(0);

    private final Object vxLock = new Object();
    private final LinkedHashMap<String, VxWorker> vxWorkers = new LinkedHashMap<>(8, 0.75f, true);
    private final ConcurrentHashMap<String, Object> voxCreateLocks = new ConcurrentHashMap<>();
    private volatile long voxPieceTimeoutMs = 20_000L;

    private volatile boolean localBusy = false;
    private volatile boolean lanBusy = false;

    private static final Object VOX_EOF = new Object();

    private static class VxWorker {
        Process process;
        BufferedWriter stdin;
        final ArrayBlockingQueue<Object> lines = new ArrayBlockingQueue<>(4);
        volatile String lastError = "";
        final Object lock = new Object();
        volatile boolean closed = false;
    }

    private EngineHost(Context ctx) {
        this.app = ctx;
        this.voxVariant = "voxnexus".equals(app.getString(R.string.variant_mode));
        this.serverLog = new File(app.getFilesDir(), "llama-server.log");
        this.voxLog = new File(app.getFilesDir(), "voxnexus.log");
    }

    // ---------------- listeners / status ----------------

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyStatus() {
        JSONObject snap = statusJson();
        for (Listener l : listeners) {
            try {
                l.onServerStatus(snap);
            } catch (Throwable ignored) {
            }
        }
    }

    public JSONObject statusJson() {
        JSONObject o = new JSONObject();
        try {
            Process p = serverProcess;
            o.put("status", serverState);
            o.put("backend", activeBackend);
            o.put("port", serverPort);
            o.put("error", serverError);
            o.put("model", activeModelPath);
            o.put("threads", activeThreads);
            o.put("ctx", activeCtx);
            o.put("alive", p != null && p.isAlive());
            o.put("pid", p == null ? -1 : 0);
            o.put("log", serverLog == null ? "" : serverLog.getAbsolutePath());
            o.put("busy", localBusy || lanBusy);
        } catch (Exception ignored) {
        }
        return o;
    }

    public boolean isVoxVariant() {
        return voxVariant;
    }

    public boolean isReady() {
        return "ready".equals(serverState);
    }

    public String getState() {
        return serverState;
    }

    public String getBackend() {
        return activeBackend;
    }

    public int getPort() {
        return serverPort;
    }

    public int getThreads() {
        return activeThreads;
    }

    public int getContextSize() {
        return activeCtx;
    }

    public String getModelPath() {
        return activeModelPath;
    }

    public File getServerLogFile() {
        return serverLog;
    }

    public File getVoxLogFile() {
        return voxLog;
    }

    public boolean isModelActive(String path) {
        return path != null && path.equals(activeModelPath)
                && ("ready".equals(serverState) || "loading".equals(serverState));
    }

    // ---------------- busy sources ----------------

    public void setLocalBusy(boolean busy) {
        boolean before = localBusy || lanBusy;
        localBusy = busy;
        boolean after = localBusy || lanBusy;
        if (before != after) notifyBusy();
    }

    public void setLanBusy(boolean busy) {
        boolean before = localBusy || lanBusy;
        lanBusy = busy;
        boolean after = localBusy || lanBusy;
        if (before != after) notifyBusy();
    }

    private void notifyBusy() {
        for (Listener l : listeners) {
            try {
                l.onBusyChanged();
            } catch (Throwable ignored) {
            }
        }
    }

    public boolean isLocalBusy() {
        return localBusy;
    }

    public boolean isLanBusy() {
        return lanBusy;
    }

    public boolean isAnyBusy() {
        return localBusy || lanBusy;
    }

    // ---------------- server lifecycle ----------------

    public void startServer(String modelPath, int threads, int ctx, String optionsJson) {
        String reqBackend = EngineCapabilities.BACKEND_CPU;
        String reqRaw = EngineCapabilities.BACKEND_CPU;
        boolean backendUnknown = false;
        if (optionsJson != null && !optionsJson.isEmpty()) {
            try {
                reqRaw = new JSONObject(optionsJson).optString("backend", "cpu").toLowerCase(Locale.ROOT);
                if (EngineCapabilities.BACKEND_HEXAGON.equals(reqRaw) || EngineCapabilities.BACKEND_CPU.equals(reqRaw)) {
                    reqBackend = reqRaw;
                } else {
                    backendUnknown = true;
                }
            } catch (Exception ignored) {
            }
        }
        if (modelPath == null || modelPath.isEmpty()) {
            serverState = "error";
            serverError = "未选择模型文件";
            notifyStatus();
            return;
        }
        File mf = new File(modelPath);
        if (!mf.isFile()) {
            serverState = "error";
            serverError = "模型文件不存在：" + modelPath;
            notifyStatus();
            return;
        }
        if (voxVariant) {
            serverGen.incrementAndGet();
            stopInternal(true);
            activeModelPath = modelPath;
            activeThreads = 1;
            activeCtx = 512;
            activeBackend = "voxnexus";
            File voxBin = new File(app.getApplicationInfo().nativeLibraryDir, "libvoxnexus_cli.so");
            if (!voxBin.isFile()) {
                serverState = "error";
                serverError = "内置 VoxNexus 引擎缺失：" + voxBin.getAbsolutePath();
                serverPort = 0;
            } else {
                serverState = "ready";
                serverError = "";
                serverPort = 1;
            }
            notifyStatus();
            return;
        }
        if (backendUnknown) {
            activeBackend = reqRaw;
            serverState = "error";
            serverError = "不支持的加速后端：" + reqRaw + "，请使用 CPU 通用或 Hexagon NPU";
            notifyStatus();
            return;
        }
        final boolean useHexagon = EngineCapabilities.BACKEND_HEXAGON.equals(reqBackend);
        if (useHexagon && !HexagonBackend.isAvailable(app)) {
            activeBackend = reqBackend;
            serverState = "error";
            serverError = "Hexagon NPU 不可用：" + HexagonBackend.unavailableReason(app);
            notifyStatus();
            return;
        }
        final File bin = new File(app.getApplicationInfo().nativeLibraryDir, "libllama_server.so");
        if (!bin.isFile()) {
            serverState = "error";
            serverError = "内置推理引擎缺失：" + bin.getAbsolutePath();
            notifyStatus();
            return;
        }
        serverGen.incrementAndGet();
        // 启动前同步停掉旧进程/worker，避免旧 llama-server 与新进程短暂并存抢占 NPU/内存
        stopInternal(true);
        final int gen = serverGen.incrementAndGet();
        final int th = Math.max(1, Math.min(8, threads));
        final int cx = Math.max(512, Math.min(8192, ctx));
        activeModelPath = modelPath;
        activeThreads = th;
        activeCtx = cx;
        activeBackend = reqBackend;
        localBusy = false;
        lanBusy = false;
        serverState = "loading";
        serverError = "";
        final int port = pickPort();
        serverPort = port;
        notifyStatus();

        Thread serverStarter = new Thread(() -> {
            Process p = null;
            try {
                if (useHexagon) {
                    boolean peer = false;
                    try {
                        peer = requestReleaseVoxQnn();
                    } catch (Throwable ignored) {
                    }
                    if (peer) {
                        try {
                            Thread.sleep(350);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                        }
                    }
                }
                if (gen != serverGen.get()) return;
                List<String> cmd = new ArrayList<>();
                cmd.add(bin.getAbsolutePath());
                cmd.add("-m");
                cmd.add(modelPath);
                cmd.add("--host");
                cmd.add("127.0.0.1");
                cmd.add("--port");
                cmd.add(String.valueOf(port));
                cmd.add("-c");
                cmd.add(String.valueOf(cx));
                cmd.add("-t");
                cmd.add(String.valueOf(th));
                cmd.add("-ngl");
                cmd.add(useHexagon ? "99" : "0");
                // CPU 模式必须显式排除 GPU 设备：-ngl 0 仍可能把部分算子调度到已加载的其他后端
                cmd.add("--device");
                cmd.add(useHexagon ? "HTP0" : "none");
                cmd.add("--jinja");
                cmd.add("--alias");
                cmd.add("hy-mt3");
                cmd.add("-b");
                cmd.add("512");
                cmd.add("-ub");
                cmd.add("512");
                ProcessBuilder pb = new ProcessBuilder(cmd);
                String libDir = app.getApplicationInfo().nativeLibraryDir;
                // Hexagon 后端经 FastRPC 载入系统 libcdsprpc.so；仅在骁龙 NPU 模式追加 /vendor/lib64，
                // 避免其他机型（如天玑）因厂商目录中的旧 libc++.so 干扰平台库解析。
                String ldPath = useHexagon ? (libDir + ":/vendor/lib64") : libDir;
                pb.environment().put("LD_LIBRARY_PATH", ldPath);
                pb.environment().put("GGML_BACKEND_PATH", libDir);
                if (useHexagon) {
                    pb.environment().put("GGML_HEXAGON_DEVICES", "HTP0");
                    pb.environment().put("GGML_HEXAGON_LIBHTP_DIR", libDir);
                }
                pb.redirectErrorStream(true);
                p = pb.start();
                if (gen != serverGen.get()) {
                    p.destroyForcibly();
                    return;
                }
                serverProcess = p;
                final Process proc = p;
                Thread logThread = new Thread(() -> {
                    try (InputStream is = proc.getInputStream(); FileOutputStream fos = new FileOutputStream(serverLog)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = is.read(buf)) > 0) {
                            fos.write(buf, 0, n);
                            fos.flush();
                        }
                    } catch (Exception ignored) {
                    }
                }, "llama-log");
                logThread.setDaemon(true);
                logThread.start();

                boolean ready = false;
                for (int i = 0; i < 240; i++) {
                    if (gen != serverGen.get()) return;
                    if (!proc.isAlive()) {
                        serverState = "error";
                        serverError = "引擎进程已退出（" + proc.exitValue() + "）：" + tailLog(serverLog);
                        notifyStatus();
                        return;
                    }
                    if (health(port)) {
                        ready = true;
                        break;
                    }
                    Thread.sleep(500);
                }
                if (gen != serverGen.get()) return;
                if (ready) {
                    serverState = "ready";
                    serverError = "";
                    notifyStatus();
                    // 运行期监控：进程若崩溃/被杀则上报 error，前端（GPU 等后端）会自动回退 CPU 并重启。
                    int exitCode = proc.waitFor();
                    if (gen == serverGen.get() && "ready".equals(serverState)) {
                        serverState = "error";
                        serverError = "引擎进程运行中退出（" + exitCode + "）：" + tailLog(serverLog);
                        notifyStatus();
                    }
                } else {
                    serverState = "error";
                    serverError = "模型加载超时：" + tailLog(serverLog);
                    notifyStatus();
                    proc.destroy();
                }
            } catch (Exception e) {
                if (gen == serverGen.get()) {
                    serverState = "error";
                    serverError = "启动引擎失败：" + e;
                    notifyStatus();
                }
                if (p != null) try {
                    p.destroyForcibly();
                } catch (Exception ignored) {
                }
            }
        }, "llama-start");
        serverStarter.setDaemon(true);
        serverStarter.start();
    }

    /** 异步停止，不阻塞调用线程（主线程/JS 桥/服务都可调用）。 */
    public void stopAsync() {
        serverGen.incrementAndGet();
        stopInternal(false);
    }

    /** 阻塞停止（需在后台线程调用，如模型包导入线程）。 */
    public void stopBlocking() {
        serverGen.incrementAndGet();
        stopInternal(true);
    }

    private void stopInternal(boolean waitProcess) {
        boolean wasBusy = localBusy || lanBusy;
        localBusy = false;
        lanBusy = false;
        if (wasBusy) notifyBusy();
        stopVoxWorkers();
        Process p = serverProcess;
        serverProcess = null;
        serverState = "stopped";
        serverPort = 0;
        serverError = "";
        activeModelPath = "";
        notifyStatus();
        if (p != null) {
            if (waitProcess) {
                destroyProcess(p);
            } else {
                try {
                    engineExecutor.execute(() -> destroyProcess(p));
                } catch (Throwable ignored) {
                    destroyProcess(p);
                }
            }
        }
    }

    private void destroyProcess(Process p) {
        try {
            p.destroy();
            if (!p.waitFor(1500, TimeUnit.MILLISECONDS)) p.destroyForcibly();
        } catch (Exception e) {
            try {
                p.destroyForcibly();
            } catch (Exception ignored) {
            }
        }
    }

    /** 仅当同机恰好安装并存在 VoxTrans 时请求释放 QNN；未安装对端直接跳过（不依赖对端）。 */
    private boolean requestReleaseVoxQnn() {
        if (voxVariant) return false;
        try {
            app.getPackageManager().getPackageInfo("com.hytrans.vox", 0);
        } catch (Throwable t) {
            return false;
        }
        try {
            android.content.Intent i = new android.content.Intent("com.hytrans.vox.action.RELEASE_QNN");
            i.setPackage("com.hytrans.vox");
            app.sendBroadcast(i);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private int pickPort() {
        try (ServerSocket ss = new ServerSocket(0)) {
            ss.setReuseAddress(true);
            return ss.getLocalPort();
        } catch (Exception e) {
            return 18081;
        }
    }

    private boolean health(int port) {
        HttpURLConnection conn = null;
        try {
            URL u = new URL("http://127.0.0.1:" + port + "/health");
            conn = (HttpURLConnection) u.openConnection();
            conn.setConnectTimeout(500);
            conn.setReadTimeout(800);
            int code = conn.getResponseCode();
            return code == 200;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private String tailLog(File f) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            long len = in.getChannel().size();
            long skip = Math.max(0, len - 600);
            in.skip(skip);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            String s = bos.toString("UTF-8").trim();
            return s.length() > 500 ? s.substring(s.length() - 500) : s;
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------- VoxNexus workers ----------------

    public long getVoxPieceTimeoutMs() {
        return voxPieceTimeoutMs;
    }

    public void setVoxPieceTimeoutMs(long ms) {
        if (ms >= 1000) voxPieceTimeoutMs = ms;
    }

    private VxWorker startVoxWorker(String src, String tgt) throws Exception {
        String libDir = app.getApplicationInfo().nativeLibraryDir;
        File bin = new File(libDir, "libvoxnexus_cli.so");
        if (!bin.isFile()) throw new IOException("内置 VoxNexus 引擎缺失");
        String model = activeModelPath;
        if (model == null || model.isEmpty() || !new File(model).isFile()) {
            throw new IOException("未选择 VoxNexus 模型文件");
        }
        ProcessBuilder pb = new ProcessBuilder(bin.getAbsolutePath(), "-m", model, "-s", src, "-t", tgt,
                "--max-input-tokens", "512", "--max-output-tokens", "512");
        pb.environment().put("LD_LIBRARY_PATH", libDir);
        pb.environment().put("GGML_BACKEND_PATH", libDir);
        Process p = pb.start();
        final VxWorker w = new VxWorker();
        w.process = p;
        w.stdin = new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8));
        final BufferedReader stdout = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
        final InputStream errStream = p.getErrorStream();

        Thread reader = new Thread(() -> {
            try {
                String line;
                while ((line = stdout.readLine()) != null) {
                    if (!w.lines.offer(line)) {
                        // 队列满：丢弃最旧以保证不阻塞读取（异常场景）
                        w.lines.poll();
                        w.lines.offer(line);
                    }
                }
            } catch (Exception ignored) {
            } finally {
                // 清空残留结果再放 EOF，避免队列满时 EOF 被丢弃导致调用方一直等到超时
                w.lines.clear();
                w.lines.offer(VOX_EOF);
            }
        }, "vox-out");
        reader.setDaemon(true);
        reader.start();

        Thread et = new Thread(() -> {
            try {
                if (voxLog.length() > 2L * 1024 * 1024) voxLog.delete();
            } catch (Exception ignored) {
            }
            try (BufferedReader er = new BufferedReader(new InputStreamReader(errStream, StandardCharsets.UTF_8));
                 FileOutputStream fos = new FileOutputStream(voxLog, true)) {
                String line;
                while ((line = er.readLine()) != null) {
                    if (line.contains("error")) w.lastError = line;
                    fos.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
            } catch (Exception ignored) {
            }
        }, "vox-err");
        et.setDaemon(true);
        et.start();
        return w;
    }

    private void destroyVoxWorker(VxWorker w) {
        if (w == null) return;
        w.closed = true;
        try {
            w.lines.offer(VOX_EOF);
        } catch (Throwable ignored) {
        }
        try {
            if (w.stdin != null) w.stdin.close();
        } catch (Exception ignored) {
        }
        try {
            if (w.process != null) w.process.destroyForcibly();
        } catch (Exception ignored) {
        }
    }

    private void stopVoxWorkers() {
        List<VxWorker> victims;
        synchronized (vxLock) {
            victims = new ArrayList<>(vxWorkers.values());
            vxWorkers.clear();
        }
        for (VxWorker w : victims) destroyVoxWorker(w);
    }

    /** 取/建对应语言对的 worker；超限时按 LRU 移出映射并在锁外销毁被驱逐者。 */
    private VxWorker acquireVoxWorker(String key, String src, String tgt) throws Exception {
        List<VxWorker> victims = new ArrayList<>();
        VxWorker w = null;
        synchronized (vxLock) {
            w = vxWorkers.get(key);
            if (w != null && (!w.process.isAlive() || w.closed)) {
                vxWorkers.remove(key);
                victims.add(w);
                w = null;
            }
        }
        for (VxWorker v : victims) destroyVoxWorker(v);
        if (w != null) return w;

        Object createLock = voxCreateLocks.computeIfAbsent(key, k -> new Object());
        synchronized (createLock) {
            List<VxWorker> evict = new ArrayList<>();
            synchronized (vxLock) {
                w = vxWorkers.get(key);
                if (w != null && (!w.process.isAlive() || w.closed)) {
                    vxWorkers.remove(key);
                    evict.add(w);
                    w = null;
                }
                if (w == null) {
                    while (vxWorkers.size() >= 4) {
                        Iterator<Map.Entry<String, VxWorker>> it = vxWorkers.entrySet().iterator();
                        if (!it.hasNext()) break;
                        Map.Entry<String, VxWorker> e = it.next();
                        evict.add(e.getValue());
                        it.remove();
                    }
                    w = startVoxWorker(src, tgt);
                    vxWorkers.put(key, w);
                }
            }
            for (VxWorker v : evict) destroyVoxWorker(v);
            return w;
        }
    }

    private void removeVoxWorker(String key, VxWorker w) {
        synchronized (vxLock) {
            vxWorkers.remove(key, w);
        }
        destroyVoxWorker(w);
    }

    /**
     * VoxNexus 单行同步翻译，返回 JSON {"ok":true,"text":"..."} 或 {"ok":false,"error":"..."}。
     * 带读超时：worker 卡死时销毁并可重建，避免永久阻塞。
     */
    public String voxTranslate(String text, String src, String tgt) {
        JSONObject o = new JSONObject();
        try {
            String line = text == null ? "" : text.replace('\r', ' ').replace('\n', ' ').trim();
            if (line.isEmpty()) {
                o.put("ok", true);
                o.put("text", "");
                return o.toString();
            }
            if (!voxVariant) {
                o.put("ok", false);
                o.put("error", "VoxNexus 引擎不可用");
                return o.toString();
            }
            String key = src + "->" + tgt;
            for (int attempt = 0; attempt < 2; attempt++) {
                VxWorker w = acquireVoxWorker(key, src, tgt);
                synchronized (w.lock) {
                    if (w.closed) continue;
                    try {
                        w.lastError = "";
                        // 清掉上次残留（正常情况下队列为空）
                        w.lines.clear();
                        w.stdin.write(line);
                        w.stdin.write('\n');
                        w.stdin.flush();
                        Object out = w.lines.poll(voxPieceTimeoutMs, TimeUnit.MILLISECONDS);
                        if (out == null) {
                            removeVoxWorker(key, w);
                            o.put("ok", false);
                            o.put("error", "VoxNexus 翻译超时（" + voxPieceTimeoutMs + "ms）");
                            return o.toString();
                        }
                        if (out == VOX_EOF) {
                            String err = w.lastError == null ? "" : w.lastError;
                            removeVoxWorker(key, w);
                            if (attempt == 0) continue; // 进程意外退出，重建重试一次
                            o.put("ok", false);
                            o.put("error", err.isEmpty() ? "VoxNexus 引擎已退出" : err);
                            return o.toString();
                        }
                        String result = (String) out;
                        if (result.isEmpty() && !line.isEmpty()) {
                            String err = w.lastError == null ? "" : w.lastError;
                            removeVoxWorker(key, w);
                            if (attempt == 0) continue;
                            o.put("ok", false);
                            o.put("error", err.isEmpty() ? "VoxNexus 翻译失败" : err);
                            return o.toString();
                        }
                        o.put("ok", true);
                        o.put("text", result);
                        return o.toString();
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        o.put("ok", false);
                        o.put("error", "VoxNexus 翻译被中断");
                        return o.toString();
                    } catch (Exception ioe) {
                        removeVoxWorker(key, w);
                        if (attempt == 0) continue;
                        o.put("ok", false);
                        o.put("error", String.valueOf(ioe));
                        return o.toString();
                    }
                }
            }
            o.put("ok", false);
            o.put("error", "VoxNexus 引擎正在重启，请重试");
            return o.toString();
        } catch (Exception e) {
            try {
                o.put("ok", false);
                o.put("error", String.valueOf(e));
            } catch (Exception ignored) {
            }
            return o.toString();
        }
    }

    /** 只保留最近使用的 keep 个 worker（供内存压力驱逐，与现有行为一致）。 */
    public void trimVoxWorkers(int keep) {
        int k = Math.max(0, keep);
        List<VxWorker> victims = new ArrayList<>();
        synchronized (vxLock) {
            while (vxWorkers.size() > k) {
                Iterator<Map.Entry<String, VxWorker>> it = vxWorkers.entrySet().iterator();
                if (!it.hasNext()) break;
                Map.Entry<String, VxWorker> e = it.next();
                victims.add(e.getValue());
                it.remove();
            }
        }
        for (VxWorker w : victims) destroyVoxWorker(w);
    }

    /** 供诊断/测试：当前 worker 数。 */
    public int voxWorkerCount() {
        synchronized (vxLock) {
            return vxWorkers.size();
        }
    }
}
