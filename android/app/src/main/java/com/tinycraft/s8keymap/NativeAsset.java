package com.tinycraft.s8keymap;

import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class NativeAsset {
    private NativeAsset() {}
    static File extract(String sourceDir) throws Exception {
        if (Os.getuid() != 2000) throw new SecurityException("仅允许 shell UID 2000");
        if (sourceDir == null) throw new IOException("缺少 APK 路径");
        File apk = new File(sourceDir);
        if (!sourceDir.equals(apk.getCanonicalPath()) || !sourceDir.startsWith("/data/app/") ||
                !sourceDir.endsWith("/base.apk") || !apk.isFile()) {
            throw new SecurityException("APK 路径不是已安装的 /data/app/.../base.apk");
        }
        // A private shell-owned directory, never the native shared lock file.
        File dir = new File("/data/local/tmp/s8-keymap-shizuku");
        try { Os.mkdir(dir.getPath(), 0700); }
        catch (ErrnoException e) { if (e.errno != OsConstants.EEXIST) throw e; }
        StructStat stat = Os.lstat(dir.getPath());
        if (!OsConstants.S_ISDIR(stat.st_mode) || stat.st_uid != 2000 || (stat.st_mode & 0777) != 0700) {
            throw new SecurityException("提取目录必须为 shell 所有、0700、非符号链接");
        }
        File temp = File.createTempFile("keymap-", ".tmp", dir);
        try {
            try (ZipFile zip = new ZipFile(apk)) {
                ZipEntry asset = null;
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry e = entries.nextElement();
                    if (e.getName().equals("assets/keymap/keymap")) {
                        if (asset != null) throw new SecurityException("重复的原生资产");
                        asset = e;
                    }
                }
                if (asset == null || asset.isDirectory() || asset.getSize() != NativeIdentity.SIZE) {
                    throw new SecurityException("原生资产不存在或长度不符");
                }
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long count = 0;
                try (InputStream in = zip.getInputStream(asset); FileOutputStream out = new FileOutputStream(temp)) {
                    byte[] buffer = new byte[16384];
                    for (int n; (n = in.read(buffer)) != -1;) {
                        count += n;
                        if (count > NativeIdentity.SIZE) throw new SecurityException("原生资产超长");
                        digest.update(buffer, 0, n);
                        out.write(buffer, 0, n);
                    }
                    out.getFD().sync();
                }
                StringBuilder hex = new StringBuilder();
                for (byte b : digest.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
                if (count != NativeIdentity.SIZE || !hex.toString().equals(NativeIdentity.SHA256)) {
                    throw new SecurityException("原生资产 SHA-256 校验失败");
                }
            }
            Os.chmod(temp.getPath(), 0700);
            File executable = new File(dir, "keymap-" + NativeIdentity.SHA256);
            Os.rename(temp.getPath(), executable.getPath());
            return executable;
        } finally {
            // This name is our unique temporary file, not an existing launcher's file.
            if (temp.exists()) temp.delete();
        }
    }
}
