package com.hytrans.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 局域网翻译服务前台服务：App 切后台/息屏后保持引擎与网关运行。
 * 每个 App 独立启动自己的服务，不依赖另一个 App 是否存在。
 */
public class LanServerService extends Service {
    private static final String TAG = "HyTrans";
    public static final String ACTION_START = "com.hytrans.app.action.LAN_SERVER_START";
    public static final String ACTION_STOP = "com.hytrans.app.action.LAN_SERVER_STOP";
    private static final String CHANNEL_ID = "lan_server";
    private static final int NOTIF_ID = 4201;

    private static volatile boolean running = false;
    private static volatile boolean starting = false;
    private static volatile String lastError = "";
    private static volatile LanServerService instance;
    private static volatile Runnable uiListener;

    public static void setUiListener(Runnable r) {
        uiListener = r;
    }

    public static void clearUiListener(Runnable r) {
        if (uiListener == r) uiListener = null;
    }

    public static boolean isRunning() {
        return running || starting;
    }

    /** 配置变更（如修改端口）后清除上一次启动失败提示。 */
    public static void clearLastError() {
        lastError = "";
    }

    public static void start(Context ctx) {
        try {
            Intent i = new Intent(ctx, LanServerService.class);
            i.setAction(ACTION_START);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Throwable t) {
            lastError = "启动服务失败：" + t.getMessage();
            notifyUi();
        }
    }

    public static void stop(Context ctx) {
        try {
            LanServerService inst = instance;
            if (inst != null) {
                inst.requestStop(null);
            } else {
                ctx.stopService(new Intent(ctx, LanServerService.class));
            }
        } catch (Throwable ignored) {
        }
    }

    /** 供 MainActivity 的 EngineHost 监听调用：带进度节流地刷新通知/状态。 */
    public static void onEngineStatusChanged(Context ctx) {
        LanServerService inst = instance;
        if (inst != null && inst.running) {
            inst.postEngineUpdate();
        }
    }

    private static void notifyUi() {
        Runnable r = uiListener;
        if (r != null) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    private EngineHost host;
    private LanConfig config;
    private volatile LanGateway gateway;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;
    private ScheduledExecutorService scheduler;
    private ScheduledFuture<?> tickFuture;
    private volatile int activePort = 0;
    private volatile long startedAt = 0;
    private volatile String lastAddressKey = "";
    private volatile long lastUiNotifyAt = 0;
    private final Object stateLock = new Object();
    private volatile boolean stopping = false;

    private final EngineHost.Listener hostListener = new EngineHost.Listener() {
        @Override
        public void onServerStatus(JSONObject snapshot) {
            if (running) postEngineUpdate();
        }

        @Override
        public void onBusyChanged() {
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        host = EngineHost.get(this);
        host.addListener(hostListener);
        config = new LanConfig(this);
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "lan-service");
            t.setDaemon(true);
            return t;
        });
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            if (running || starting) requestStop(null);
            else {
                stopForegroundSafe();
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        // 每次 startForegroundService 后必须尽快 startForeground
        startForegroundCompat(buildNotification(running ? "运行中 · 端口 " + activePort : "正在启动…"));
        boolean already = running || starting;
        if (!already) {
            starting = true;
            lastError = "";
            scheduler.execute(this::startInternal);
        } else {
            notifyUi();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            if (host != null) host.removeListener(hostListener);
            if (scheduler != null) scheduler.shutdownNow();
            if (gateway != null) {
                try {
                    gateway.stop();
                } catch (Throwable ignored) {
                }
                gateway = null;
            }
            releaseLocks();
            if (running) {
                running = false;
                host.setLanBusy(false);
            }
        } catch (Throwable ignored) {
        }
        starting = false;
        instance = null;
        super.onDestroy();
        notifyUi();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------------- lifecycle ----------------

    private void startInternal() {
        try {
            if (stopping) return;
            if (!host.isReady()) {
                failStart("翻译引擎未就绪，请先在 App 中加载模型");
                return;
            }
            final int port = config.getPort();
            activePort = port;
            LanGateway gw;
            try {
                gw = new LanGateway(this, config, host, versionName(), port);
                gw.start();
            } catch (Exception e) {
                String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                boolean bindErr = e instanceof java.net.BindException
                        || e.getCause() instanceof java.net.BindException
                        || msg.toLowerCase().contains("bind")
                        || msg.contains("EADDRINUSE")
                        || msg.contains("Address already in use");
                failStart(bindErr ? "端口 " + port + " 被占用，请更换端口后重试" : "启动服务失败：" + msg);
                return;
            }
            synchronized (stateLock) {
                if (stopping) {
                    try {
                        gw.stop();
                    } catch (Throwable ignored) {
                    }
                    return;
                }
                gateway = gw;
                running = true;
                starting = false;
                startedAt = System.currentTimeMillis();
                lastError = "";
                lastUiNotifyAt = 0;
                acquireLocks();
                updateNotification();
                startTick();
            }
            notifyUi();
            Log.i(TAG, "LAN server started on port " + port);
        } catch (Throwable t) {
            failStart("启动服务失败：" + t.getMessage());
        }
    }

    private void failStart(String msg) {
        lastError = msg == null ? "启动服务失败" : msg;
        starting = false;
        running = false;
        Log.w(TAG, "LAN server start failed: " + lastError);
        stopForegroundSafe();
        stopSelf();
        notifyUi();
    }

    private void requestStop(String reason) {
        synchronized (stateLock) {
            if (stopping) return;
            stopping = true;
            starting = false;
            if (tickFuture != null) {
                tickFuture.cancel(false);
                tickFuture = null;
            }
        }
        try {
            if (scheduler != null) scheduler.execute(() -> finishStop(reason));
            else finishStop(reason);
        } catch (Throwable t) {
            finishStop(reason);
        }
    }

    private void finishStop(String reason) {
        LanGateway gw;
        synchronized (stateLock) {
            gw = gateway;
            gateway = null;
            running = false;
            starting = false;
        }
        if (gw != null) {
            try {
                gw.stop();
            } catch (Throwable ignored) {
            }
        }
        if (host != null) host.setLanBusy(false);
        releaseLocks();
        if (!"engine".equals(reason)) lastError = "";
        stopForegroundSafe();
        stopSelf();
        notifyUi();
        Log.i(TAG, "LAN server stopped" + (reason == null ? "" : " (" + reason + ")"));
    }

    private void startTick() {
        if (tickFuture != null) tickFuture.cancel(false);
        tickFuture = scheduler.scheduleWithFixedDelay(this::tick, 2, 2, TimeUnit.SECONDS);
    }

    private void tick() {
        try {
            if (!running || gateway == null) return;
            boolean changed = false;
            String key = addressesKey();
            if (!key.equals(lastAddressKey)) {
                lastAddressKey = key;
                changed = true;
            }
            // 引擎状态变化检测
            String newErr = host.isReady() ? "" : "翻译引擎未就绪";
            if (!newErr.equals(lastError)) {
                lastError = newErr;
                updateNotification();
                changed = true;
            }
            // 空闲自动停止
            int idleMin = config.getIdleStopMin();
            if (idleMin > 0) {
                long last = Math.max(gateway.getLastActivityAt(), startedAt);
                if (System.currentTimeMillis() - last > idleMin * 60_000L) {
                    requestStop("idle");
                    return;
                }
            }
            if (changed) notifyUi();
            else if (gateway.activeCount() > 0 || gateway.queuedCount() > 0) {
                // 有请求在跑时周期性刷新统计（节流）
                notifyUiThrottled();
            }
        } catch (Throwable ignored) {
        }
    }

    private String addressesKey() {
        StringBuilder sb = new StringBuilder();
        for (NetworkAddresses.Addr a : NetworkAddresses.list()) {
            sb.append(a.iface).append('=').append(a.ip).append(';');
        }
        return sb.toString();
    }

    private void postEngineUpdate() {
        try {
            if (scheduler == null || scheduler.isShutdown()) return;
            scheduler.execute(() -> {
                if (!running) return;
                String newErr = host.isReady() ? "" : "翻译引擎未就绪";
                if (!newErr.equals(lastError)) {
                    lastError = newErr;
                    updateNotification();
                    notifyUi();
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private void notifyUiThrottled() {
        long now = System.currentTimeMillis();
        if (now - lastUiNotifyAt < 1000) return;
        lastUiNotifyAt = now;
        notifyUi();
    }

    // ---------------- locks / notification ----------------

    private void acquireLocks() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HyTrans:lan");
                wakeLock.setReferenceCounted(false);
            }
            wakeLock.acquire();
        } catch (Throwable t) {
            Log.w(TAG, "acquire LAN wake lock failed", t);
        }
        try {
            if (wifiLock == null) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "HyTrans:lan");
                    wifiLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) wifiLock.acquire();
        } catch (Throwable t) {
            Log.w(TAG, "acquire LAN wifi lock failed", t);
        }
    }

    private void releaseLocks() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {
        }
        try {
            if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        } catch (Throwable ignored) {
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "局域网翻译服务", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("局域网翻译服务运行状态与停止按钮");
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, LanServerService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopIntent = PendingIntent.getService(this, 2, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle("局域网翻译服务")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(contentIntent)
                .addAction(0, "停止服务", stopIntent);
        return b.build();
    }

    private void updateNotification() {
        try {
            String text;
            if (!running) text = "正在启动…";
            else if (!host.isReady()) text = "运行中 · 引擎未就绪";
            else text = "运行中 · 端口 " + activePort;
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification(text));
        } catch (Throwable ignored) {
        }
    }

    private void startForegroundCompat(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Throwable t) {
            Log.w(TAG, "startForeground failed", t);
        }
    }

    private void stopForegroundSafe() {
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (Throwable ignored) {
        }
    }

    private String versionName() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Throwable ignored) {
            return "";
        }
    }

    // ---------------- status snapshot ----------------

    public static JSONObject statusSnapshot(Context ctx) {
        JSONObject o = new JSONObject();
        LanConfig cfg = new LanConfig(ctx);
        boolean isVox = cfg.isVoxVariant();
        int port = cfg.getPort();
        LanServerService inst = instance;
        boolean run = running && inst != null;
        boolean startingNow = starting && inst != null;
        if (inst != null && (inst.activePort > 0) && (run || startingNow)) port = inst.activePort;
        try {
            o.put("enabled", run || startingNow);
            o.put("running", run);
            o.put("starting", startingNow);
            o.put("port", port);
            o.put("variant", isVox ? "voxnexus" : "hymt");
            o.put("idleStopMin", cfg.getIdleStopMin());
            boolean apiKeyEnabled = cfg.isApiKeyEnabled();
            o.put("apiKeyEnabled", apiKeyEnabled);
            // 仅通过本机 WebView 桥接返回给 App 设置页显示/复制，不随 HTTP 接口泄露
            o.put("apiKey", cfg.getApiKey());
            JSONArray addrs = new JSONArray();
            String firstWeb = "";
            String firstApi = "";
            List<NetworkAddresses.Addr> list = NetworkAddresses.list();
            for (NetworkAddresses.Addr a : list) {
                JSONObject ao = new JSONObject();
                String web = "http://" + a.ip + ":" + port + "/";
                String api = "http://" + a.ip + ":" + port + "/v1";
                ao.put("iface", a.iface);
                ao.put("label", a.label);
                ao.put("ip", a.ip);
                ao.put("webui", web);
                ao.put("apiBase", api);
                addrs.put(ao);
                if (firstWeb.isEmpty()) {
                    firstWeb = web;
                    firstApi = api;
                }
            }
            o.put("addresses", addrs);
            o.put("webui", firstWeb);
            o.put("apiBase", firstApi);
            boolean engineReady = false;
            try {
                engineReady = EngineHost.get(ctx).isReady();
            } catch (Throwable ignored) {
            }
            o.put("engineReady", engineReady);
            o.put("error", lastError == null ? "" : lastError);
            JSONObject stats = new JSONObject();
            long reqs = 0;
            int active = 0, queued = 0, clients = 0;
            if (inst != null && inst.gateway != null) {
                reqs = inst.gateway.totalRequests();
                active = inst.gateway.activeCount();
                queued = inst.gateway.queuedCount();
                clients = inst.gateway.clientCount();
            }
            stats.put("requests", reqs);
            stats.put("active", active);
            stats.put("queued", queued);
            stats.put("clients", clients);
            o.put("stats", stats);
            o.put("startedAt", inst == null ? 0 : inst.startedAt);
        } catch (Exception ignored) {
        }
        return o;
    }
}
