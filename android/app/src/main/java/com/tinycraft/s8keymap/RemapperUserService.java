package com.tinycraft.s8keymap;

import android.content.Context;
import android.os.Binder;
import android.os.IBinder;
import android.os.Process;
import java.io.InputStream;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Shizuku-created Binder, NOT an Android Service. No InputManager or ADB. */
public final class RemapperUserService extends IRemapper.Stub {
    private final int appUid;
    private java.lang.Process child;
    private IBinder owner;
    private IBinder.DeathRecipient ownerDeath;
    private volatile String current = "STOPPED";
    private volatile long generation;
    private boolean destroyed;
    private String appliedConfig;

    public RemapperUserService(Context context) {
        appUid = context.getApplicationInfo().uid;
    }
    private void checkCaller() {
        if (Binder.getCallingUid() != appUid) throw new SecurityException("仅允许客户端应用");
        if (Process.myUid() != 2000) throw new SecurityException("必须以 shell UID 2000 运行，拒绝 root");
    }
    @Override public int uid() { checkCaller(); return Process.myUid(); }
    @Override public synchronized String start(String sourceDir, IBinder client, String mappingConfig) {
        checkCaller();
        if (destroyed) throw new IllegalStateException("UserService 已销毁");
        if (client == null || !client.isBinderAlive()) throw new IllegalArgumentException("客户端已断开");
        // Validate before stopping the old mapper. Never execute arbitrary arguments.
        String canonical = MappingConfig.parse(mappingConfig).serialize();
        if (child != null && child.isAlive() && canonical.equals(appliedConfig)) return current;
        stopChild();
        try {
            owner = client;
            ownerDeath = () -> {
                // Also close the child if only the app process dies, independently of Shizuku cleanup.
                new Thread(this::shutdown, "client-death").start();
            };
            owner.linkToDeath(ownerDeath, 0);
            java.io.File executable = NativeAsset.extract(sourceDir);
            ProcessBuilder builder = new ProcessBuilder(executable.getPath(), "--map-config", canonical);
            // Native sets PR_SET_PDEATHSIG(SIGTERM) and validates its actual parent.
            builder.environment().put("S8_KEYMAP_PARENT_PID", Integer.toString(Process.myPid()));
            builder.redirectErrorStream(true);
            current = "STARTING";
            java.lang.Process launched = builder.start();
            child = launched;
            appliedConfig = canonical;
            launched.getOutputStream().close(); // No commands, key data, or shell protocol.
            long run = ++generation;
            Thread monitor = new Thread(() -> monitor(launched, run), "native-state");
            monitor.setDaemon(true);
            monitor.start();
            return current;
        } catch (Exception e) {
            stopChild();
            throw new IllegalStateException("原生启动/资产校验失败: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }
    private void monitor(java.lang.Process launched, long run) {
        try (InputStream input = launched.getInputStream()) {
            // Bounded control-line parser. Never log native output or typed keys.
            StringBuilder line = new StringBuilder();
            boolean overflow = false;
            for (int b; (b = input.read()) != -1;) {
                if (b == '\n') {
                    if (!overflow) update(run, line.toString(), false);
                    line.setLength(0);
                    overflow = false;
                } else if (line.length() < 512 && !overflow) {
                    line.append((char) b);
                } else { overflow = true; }
            }
            int exit = launched.waitFor();
            update(run, "EXIT_" + exit, true);
        } catch (IOException e) {
            update(run, "EXIT_MONITOR", true);
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
    private synchronized void update(long run, String message, boolean exited) {
        if (generation != run) return;
        if (exited) {
            if (!current.equals("LOCKED")) current = message;
        } else current = NativeProtocol.accept(current, message);
    }
    @Override public synchronized String state() {
        checkCaller();
        // The monitor drains stderr before publishing exit, preserving LOCKED diagnostics.
        return current;
    }
    @Override public synchronized void stop() { checkCaller(); stopChild(); }
    private void stopChild() {
        generation++;
        if (owner != null && ownerDeath != null) {
            // A dead client, or linkToDeath failing during startup, can already
            // have removed this recipient. Cleanup must still stop our child.
            try { owner.unlinkToDeath(ownerDeath, 0); }
            catch (java.util.NoSuchElementException ignored) { }
        }
        owner = null;
        ownerDeath = null;
        java.lang.Process owned = child;
        child = null;
        appliedConfig = null;
        current = "STOPPED";
        if (owned == null) return;
        // Only the Process we created; never look up PIDs or touch the shared flock.
        owned.destroy(); // SIGTERM lets native release EVIOCGRAB and destroy uinput.
        try {
            if (!owned.waitFor(3, TimeUnit.SECONDS)) {
                owned.destroyForcibly();
                owned.waitFor(1, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) { owned.destroyForcibly(); Thread.currentThread().interrupt(); }
        try { owned.getInputStream().close(); } catch (IOException ignored) { }
    }
    private synchronized void shutdown() {
        destroyed = true;
        stopChild();
        System.exit(0);
    }
    @Override public void destroy() {
        int caller = Binder.getCallingUid();
        if (caller != appUid && caller != 2000) throw new SecurityException("拒绝销毁请求");
        shutdown();
    }
}
