package com.tinycraft.s8keymap;

import android.os.Process;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/** Debug-only shell probe; runs without an Android component or real keyboard. */
public final class NativeSmoke {
    public static void main(String[] args) throws Exception {
        if (args.length != 1 || Process.myUid() != 2000) throw new IllegalArgumentException("shell UID and APK path required");
        try {
            NativeAsset.extract("/data/local/tmp/untrusted.apk");
            throw new AssertionError("untrusted APK path accepted");
        } catch (SecurityException expected) {
            // Only installed APK paths are accepted.
        }
        java.io.File executable = NativeAsset.extract(args[0]);
        ProcessBuilder builder = new ProcessBuilder(executable.getPath(), "--test-name", "s8-nonexistent-smoke-keyboard");
        builder.environment().put("S8_KEYMAP_PARENT_PID", Integer.toString(Process.myPid()));
        builder.redirectErrorStream(true);
        java.lang.Process child = builder.start();
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(child.getInputStream()));
            String first = reader.readLine();
            if (!"waiting for keyboard: s8-nonexistent-smoke-keyboard".equals(first) || !child.isAlive()) {
                throw new AssertionError("native start failed: " + first);
            }
            System.out.println("PASS: installed APK asset verified, extracted and executed as shell with parent-death guard");
        } finally {
            child.destroy();
            if (!child.waitFor(3, TimeUnit.SECONDS)) {
                child.destroyForcibly();
                child.waitFor(1, TimeUnit.SECONDS);
            }
        }
    }
}
