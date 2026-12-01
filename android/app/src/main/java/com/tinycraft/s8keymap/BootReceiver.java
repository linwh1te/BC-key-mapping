package com.tinycraft.s8keymap;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        if (WatcherService.enabled(context)) {
            try { WatcherService.launch(context); }
            catch (RuntimeException e) {
                WatcherService.status = "后台启动被系统阻止；请打开应用恢复监听";
            }
        }
    }
}
