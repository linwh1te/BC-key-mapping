package com.tinycraft.s8keymap;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import rikka.shizuku.Shizuku;

/** One retained non-daemon connection, serialized lifecycle and capped crash backoff. */
public final class WatcherService extends Service {
    static final String STOP = "com.tinycraft.s8keymap.STOP";
    static volatile String status = "已停用";
    static volatile boolean running;
    private static volatile WatcherService currentInstance;
    private static final String CHANNEL = "keyboard-remapper";
    private static final int NOTIFICATION = 1;
    private HandlerThread workerThread;
    private Handler work;
    private volatile boolean closing;
    private IRemapper remote;
    private String appliedConfig;
    private Link link;
    private long bindDeadline, retryAt, stableSince;
    private int failures;
    private final Binder owner = new Binder();
    private final Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
            new ComponentName(BuildConfig.APPLICATION_ID, RemapperUserService.class.getName()))
            .daemon(false).processNameSuffix("keymap_shell").debuggable(false)
            .version(BuildConfig.VERSION_CODE);
    private final Shizuku.OnBinderReceivedListener received = () -> post(() -> { retryAt = 0; tick(); });
    private final Shizuku.OnBinderDeadListener dead = () -> post(() -> {
        drop(true);
        show("等待 Shizuku：连接已断开，映射未确认运行；请先重新启动 Shizuku");
    });
    private final Shizuku.OnRequestPermissionResultListener permission = (request, result) -> post(() -> {
        retryAt = 0;
        tick(); // Never request permission here. Only an explicit Activity button does that.
    });
    static SharedPreferences prefs(Context context) { return context.getSharedPreferences("settings", MODE_PRIVATE); }
    static boolean enabled(Context context) { return prefs(context).getBoolean("enabled", false); }
    static void launch(Context context) { context.startForegroundService(new Intent(context, WatcherService.class)); }
    static void mappingChanged() {
        WatcherService instance = currentInstance;
        if (instance != null && !instance.closing) {
            instance.post(() -> {
                instance.show("映射已保存，正在应用；尚未确认生效");
                instance.retryAt = 0;
                instance.tick();
            });
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        currentInstance = this;
        running = true;
        status = "正在启动监听；尚未生效";
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "键盘映射状态", NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTIFICATION, notification(status), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        workerThread = new HandlerThread("keymap-watcher");
        workerThread.start();
        work = new Handler(workerThread.getLooper());
        Shizuku.addBinderReceivedListenerSticky(received);
        Shizuku.addBinderDeadListener(dead);
        Shizuku.addRequestPermissionResultListener(permission);
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) prefs(this).edit().putBoolean("enabled", false).commit();
        if (!enabled(this)) { stopSelf(); return START_NOT_STICKY; }
        post(this::tick);
        return START_STICKY;
    }
    private void post(Runnable task) {
        Handler handler = work;
        if (!closing && handler != null) handler.post(() -> { if (!closing) task.run(); });
    }
    private final Runnable loop = this::tick;
    private void tick() {
        work.removeCallbacks(loop);
        if (closing) return;
        if (!enabled(this)) { stopSelf(); return; }
        try {
            boolean alive = Shizuku.pingBinder();
            if (!alive) {
                drop(true);
                show("等待 Shizuku：未安装、未启动或连接已断开；本应用不会启动 ADB");
                return;
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                drop(true);
                show("等待授权：请打开应用，点击「请求 Shizuku 授权」");
                return;
            }
            if (Shizuku.getUid() != 2000) {
                drop(true);
                show("错误：只接受 shell UID 2000 的 Shizuku，不支持 root / Sui");
                return;
            }
            String desired;
            try { desired = MappingStore.load(this).serialize(); }
            catch (RuntimeException e) {
                show("配置文件错误：" + e.getMessage() + "；请在设置中导入或恢复默认，修改尚未应用");
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (remote != null) {
                if (!desired.equals(appliedConfig)) {
                    show("映射已保存，正在应用；尚未确认生效");
                    remote.start(getApplicationInfo().sourceDir, owner, desired);
                    appliedConfig = desired;
                    stableSince = 0;
                }
                String state = remote.state();
                if (state.startsWith("EXIT_") || state.equals("LOCKED") || state.equals("STOPPED")) {
                    retry(NativeProtocol.describe(state), state.equals("LOCKED"));
                } else {
                    if (stableSince == 0) stableSince = now;
                    if (now - stableSince >= 60_000) failures = 0;
                    show(NativeProtocol.describe(state));
                }
            } else if (link != null) {
                if (now >= bindDeadline) retry("UserService 连接超时", false);
            } else if (now >= retryAt) {
                show("正在连接 shell UserService；尚未生效");
                Link next = new Link();
                link = next;
                bindDeadline = now + 35_000;
                Shizuku.bindUserService(args, next);
            }
        } catch (Exception e) {
            retry("连接/启动错误：" + e.getClass().getSimpleName() + ": " + e.getMessage(), false);
        } finally {
            if (!closing) work.postDelayed(loop, 2_000);
        }
    }
    private final class Link implements ServiceConnection {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            post(() -> {
                if (link != this || !enabled(WatcherService.this)) return;
                try {
                    IRemapper service = IRemapper.Stub.asInterface(binder);
                    if (service.uid() != 2000) throw new SecurityException("UserService 不是 shell UID 2000");
                    binder.linkToDeath(() -> post(() -> {
                        if (link == this) retry("UserService Binder 已断开；尚未生效", false);
                    }), 0);
                    remote = service;
                    String desired = MappingStore.load(WatcherService.this).serialize();
                    String initial = service.start(getApplicationInfo().sourceDir, owner, desired);
                    appliedConfig = desired;
                    stableSince = 0;
                    show(NativeProtocol.describe(initial));
                    tick();
                } catch (Exception e) { retry("UserService 启动失败：" + e.getMessage(), false); }
            });
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            post(() -> { if (link == this) retry("UserService 连接中断；尚未生效", false); });
        }
    }
    private void retry(String message, boolean lock) {
        drop(true);
        failures = Math.min(failures + 1, 20);
        long delay = NativeProtocol.retryMillis(failures, lock);
        retryAt = SystemClock.elapsedRealtime() + delay;
        show(message + "；" + (delay / 1000) + " 秒后重试（最长间隔 300 秒）");
    }
    private void drop(boolean stop) {
        IRemapper previous = remote;
        Link previousLink = link;
        remote = null;
        appliedConfig = null;
        link = null;
        stableSince = 0;
        if (stop && previous != null) { try { previous.stop(); } catch (Exception ignored) { } }
        if (previousLink != null) {
            try { Shizuku.unbindUserService(args, previousLink, true); } catch (Exception ignored) { }
            // remove=true destroys remotely, remove=false clears the local API connection cache.
            try { Shizuku.unbindUserService(args, previousLink, false); } catch (Exception ignored) { }
        }
    }
    private void show(String text) {
        if (closing || text.equals(status)) return;
        status = text;
        getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(text));
    }
    private Notification notification(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent disable = PendingIntent.getService(this, 1, new Intent(this, WatcherService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_keymap_notification)
                .setContentTitle("Book Cover 按键映射").setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setOngoing(true)
                .setContentIntent(open).addAction(new Notification.Action.Builder(null, "停用", disable).build()).build();
    }
    @Override public void onDestroy() {
        closing = true;
        Shizuku.removeBinderReceivedListener(received);
        Shizuku.removeBinderDeadListener(dead);
        Shizuku.removeRequestPermissionResultListener(permission);
        work.removeCallbacksAndMessages(null);
        work.post(() -> {
            drop(true);
            if (currentInstance == this) {
                status = enabled(this) ? "监听已停止；打开应用恢复（系统可能限制了后台运行）" : "已停用：本应用的原生进程已停止";
                running = false;
                currentInstance = null;
            }
            workerThread.quitSafely();
        });
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
