package com.tinycraft.s8keymap;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

/** Single local, human-readable source of truth. Writes are atomic and never include keystrokes. */
final class MappingStore {
    static final String FILE_NAME = "keymap.json";
    static final int MAX_BYTES = 65536;
    private static final Object LOCK = new Object();
    private MappingStore() {}
    static File file(Context context) { return new File(context.getFilesDir(), FILE_NAME); }

    static MappingConfig load(Context context) {
        synchronized (LOCK) {
            AtomicFile atomic = new AtomicFile(file(context));
            try (InputStream input = atomic.openRead()) {
                return fromJson(readText(input));
            } catch (FileNotFoundException e) {
                if (atomic.getBaseFile().exists() || new File(atomic.getBaseFile().getPath() + ".bak").exists())
                    throw new IllegalStateException("无法读取本地 keymap.json", e);
                MappingConfig defaults = defaults(context);
                writeLocked(atomic, defaults);
                return defaults;
            } catch (IOException e) {
                throw new IllegalStateException("无法读取本地 keymap.json", e);
            }
        }
    }
    static String raw(Context context) {
        synchronized (LOCK) {
            AtomicFile atomic = new AtomicFile(file(context));
            try (InputStream input = atomic.openRead()) { return readText(input); }
            catch (FileNotFoundException e) {
                // The first visit creates defaults; an existing invalid file is never replaced.
                return toJson(load(context));
            } catch (IOException e) { throw new IllegalStateException("无法读取本地 keymap.json", e); }
        }
    }
    static MappingConfig defaults(Context context) {
        try (InputStream input = context.getAssets().open("default-keymap.json")) {
            return fromJson(readText(input));
        } catch (IOException e) { throw new IllegalStateException("无法读取内置默认配置", e); }
    }
    static void save(Context context, MappingConfig config) {
        synchronized (LOCK) { writeLocked(new AtomicFile(file(context)), config); }
        WatcherService.mappingChanged();
    }
    private static void writeLocked(AtomicFile atomic, MappingConfig config) {
        byte[] bytes = toJson(config).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("配置文件过大");
        FileOutputStream out = null;
        try {
            out = atomic.startWrite();
            out.write(bytes);
            atomic.finishWrite(out);
        } catch (IOException e) {
            if (out != null) atomic.failWrite(out);
            throw new IllegalStateException("无法保存本地 keymap.json", e);
        }
    }
    static String readText(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        for (int n; (n = input.read(buffer)) != -1;) {
            if (bytes.size() + n > MAX_BYTES) throw new IOException("配置文件超过 64 KB");
            bytes.write(buffer, 0, n);
        }
        return bytes.toString(StandardCharsets.UTF_8.name());
    }
    static String toJson(MappingConfig config) {
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            JSONArray rules = new JSONArray();
            for (MappingConfig.Rule rule : config.rules().values()) {
                JSONObject item = new JSONObject();
                item.put("from", KeyCatalog.token(rule.source));
                item.put("type", rule.dual ? "tap_hold" : "key");
                if (rule.dual) {
                    item.put("tap", KeyCatalog.token(rule.tap));
                    item.put("hold", KeyCatalog.token(rule.hold));
                } else item.put("to", KeyCatalog.token(rule.tap));
                rules.put(item);
            }
            root.put("rules", rules);
            return root.toString(2) + "\n";
        } catch (JSONException e) { throw new IllegalStateException("无法生成 JSON", e); }
    }
    static MappingConfig fromJson(String text) {
        try {
            JSONTokener parser = new JSONTokener(text);
            Object parsed = parser.nextValue();
            if (!(parsed instanceof JSONObject) || parser.nextClean() != 0)
                throw new IllegalArgumentException("JSON 根节点无效或存在多余内容");
            JSONObject root = (JSONObject) parsed;
            requireFields(root, "version", "rules");
            Object version = root.get("version");
            if (!(version instanceof Number) || ((Number) version).doubleValue() != 1d)
                throw new IllegalArgumentException("不支持的配置版本");
            JSONArray rules = root.getJSONArray("rules");
            if (rules.length() > MappingConfig.MAX_RULES) throw new IllegalArgumentException("最多支持 64 条规则");
            MappingConfig result = MappingConfig.parse("v1");
            Set<Integer> seen = new HashSet<>();
            for (int i = 0; i < rules.length(); i++) {
                JSONObject item = rules.getJSONObject(i);
                String type = item.getString("type");
                MappingConfig.Rule rule;
                if ("key".equals(type)) {
                    requireFields(item, "from", "type", "to");
                    rule = MappingConfig.Rule.single(KeyCatalog.code(item.get("from")), KeyCatalog.code(item.get("to")));
                } else if ("tap_hold".equals(type)) {
                    requireFields(item, "from", "type", "tap", "hold");
                    rule = MappingConfig.Rule.dual(KeyCatalog.code(item.get("from")), KeyCatalog.code(item.get("tap")), KeyCatalog.code(item.get("hold")));
                } else throw new IllegalArgumentException("未知映射方式：" + type);
                if (!seen.add(rule.source)) throw new IllegalArgumentException("同一个按键配置了多条规则：" + KeyCatalog.token(rule.source));
                result = result.with(rule);
            }
            return result;
        } catch (JSONException e) { throw new IllegalArgumentException("JSON 格式无效：" + e.getMessage(), e); }
    }
    private static void requireFields(JSONObject object, String... names) {
        Set<String> expected = new HashSet<>(Arrays.asList(names));
        for (Iterator<String> it = object.keys(); it.hasNext();) {
            String name = it.next();
            if (!expected.contains(name)) throw new IllegalArgumentException("未知字段：" + name);
        }
        for (String name : expected) if (!object.has(name)) throw new IllegalArgumentException("缺少字段：" + name);
    }
}
