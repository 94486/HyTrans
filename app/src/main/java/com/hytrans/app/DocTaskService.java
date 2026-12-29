package com.hytrans.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * 文档翻译前台任务服务：大文档逐段翻译期间保持进程与 WebView 活跃，
 * 切到后台/锁屏时继续执行，并在通知栏展示进度。
 */
public class DocTaskService extends Service {
    private static final String TAG = "HyTrans";
    private static final String CHANNEL_ID = "doc_translate";
    private static final int NOTIF_ID = 4211;
    private static final String EXTRA_PROGRESS = "progress";
    private static volatile DocTaskService instance;
    private static volatile String lastProgress = "正在翻译文档…";

    public static void start(Context ctx, String progress) {
        lastProgress = progress == null ? "" : progress;
        Intent i = new Intent(ctx, DocTaskService.class);
        i.putExtra(EXTRA_PROGRESS, lastProgress);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    public static void update(Context ctx, String progress) {
        lastProgress = progress == null ? "" : progress;
        DocTaskService inst = instance;
        if (inst != null) {
            inst.notifyProgress();
        } else {
            // 服务尚未创建时用同一个 Intent 重新触发，onStartCommand 会读取 EXTRA_PROGRESS
            try {
                Intent i = new Intent(ctx, DocTaskService.class);
                i.putExtra(EXTRA_PROGRESS, lastProgress);
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
                else ctx.startService(i);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void stop(Context ctx) {
        DocTaskService inst = instance;
        if (inst != null) {
            try {
                inst.stopForegroundSafe();
                inst.stopSelf();
            } catch (Throwable ignored) {
            }
        } else {
            try {
                ctx.stopService(new Intent(ctx, DocTaskService.class));
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "文档翻译", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("大文档逐段翻译进度");
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.hasExtra(EXTRA_PROGRESS)) {
            String p = intent.getStringExtra(EXTRA_PROGRESS);
            if (p != null) lastProgress = p;
        }
        startForegroundCompat(buildNotification(lastProgress));
        return START_NOT_STICKY;
    }

    private void notifyProgress() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification(lastProgress));
        } catch (Throwable ignored) {
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra("openTab", "doc");
        PendingIntent contentIntent = PendingIntent.getActivity(this, 3, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle("文档翻译")
                .setContentText(text == null || text.isEmpty() ? "正在翻译文档…" : text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(contentIntent);
        return b.build();
    }

    private void startForegroundCompat(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Throwable t) {
            Log.w(TAG, "doc startForeground failed", t);
        }
    }

    private void stopForegroundSafe() {
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}