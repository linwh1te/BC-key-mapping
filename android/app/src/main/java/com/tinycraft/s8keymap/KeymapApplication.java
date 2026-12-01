package com.tinycraft.s8keymap;

import android.app.Application;
import android.content.Context;
import rikka.shizuku.ShizukuProvider;

public final class KeymapApplication extends Application {
    @Override protected void attachBaseContext(Context base) {
        // Root/Sui is deliberately unsupported. Do this before providers initialize.
        ShizukuProvider.disableAutomaticSuiInitialization();
        super.attachBaseContext(base);
    }
}
