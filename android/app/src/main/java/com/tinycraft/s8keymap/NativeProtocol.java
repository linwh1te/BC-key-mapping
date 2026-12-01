package com.tinycraft.s8keymap;

final class NativeProtocol {
    private NativeProtocol() {}
    // Only control messages from the existing native program; never record input events.
    static String accept(String previous, String line) {
        if (line.equals("keyboard grabbed; mapping active")) return "ACTIVE";
        if (line.startsWith("waiting for keyboard:")) return "WAITING_KEYBOARD";
        if (line.equals("keyboard released")) return previous.equals("ERROR_IO") ? previous : "WAITING_KEYBOARD";
        if (line.equals("another s8-keymap instance is running, or lock unavailable")) return "LOCKED";
        if (line.startsWith("open /dev/uinput:") || line.startsWith("create uinput keyboard:") ||
            line.startsWith("read input capabilities:") || line.startsWith("grab keyboard:") ||
            line.startsWith("write uinput:") || line.startsWith("poll input:") ||
            line.equals("virtual keyboard did not appear") || line.startsWith("input overflow;")) return "ERROR_IO";
        return previous;
    }
    static long retryMillis(int failures, boolean lock) {
        return Math.max(lock ? 60_000L : 0L, Math.min(300_000L, 5_000L << Math.min(6, Math.max(0, failures - 1))));
    }
    static String describe(String state) {
        if (state.equals("ACTIVE")) return "映射生效：键盘已独占，原生透传与双角色逻辑运行中";
        if (state.equals("WAITING_KEYBOARD")) return "等待键盘：已启动原生进程，尚未确认抓取键盘（可能未连接或正等待按键全部松开）";
        if (state.equals("STARTING")) return "正在准备键盘；尚未生效";
        if (state.equals("LOCKED")) return "锁冲突或锁不可用：可能有旧启动器占用；不会删除锁或杀死其他进程";
        if (state.equals("ERROR_IO")) return "原生输入设备错误：请检查键盘、设备权限及 SELinux；尚未确认生效";
        return "原生进程已退出（" + state + "）";
    }
}
