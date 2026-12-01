package com.tinycraft.s8keymap;

interface IRemapper {
    int uid() = 1;
    String start(String apkSourceDir, IBinder owner, String mappingConfig) = 2;
    String state() = 3;
    void stop() = 4;
    void destroy() = 16777114;
}
