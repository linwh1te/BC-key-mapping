package com.tinycraft.s8keymap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Linux evdev key identities; labels are presentation, stable KEY_* names are stored in JSON. */
final class KeyCatalog {
    static final class Key {
        final int code;
        final String token, label;
        Key(int code, String token, String label) { this.code = code; this.token = token; this.label = label; }
        @Override public String toString() { return label; }
    }
    private static final Map<Integer, Key> BY_CODE = new LinkedHashMap<>();
    private static final Map<String, Key> BY_TOKEN = new LinkedHashMap<>();
    private static void add(int code, String token, String label) {
        Key key = new Key(code, "KEY_" + token, label);
        if (BY_CODE.put(code, key) != null || BY_TOKEN.put(key.token, key) != null)
            throw new IllegalStateException("duplicate key " + token);
    }
    static {
        add(1,"ESC","Esc");
        String[] digits = {"1","2","3","4","5","6","7","8","9","0"};
        for (int i = 0; i < digits.length; i++) add(2+i,digits[i],digits[i]);
        add(12,"MINUS","−"); add(13,"EQUAL","="); add(14,"BACKSPACE","⌫"); add(15,"TAB","Tab");
        String[] qrow = {"Q","W","E","R","T","Y","U","I","O","P"};
        for (int i = 0; i < qrow.length; i++) add(16+i,qrow[i],qrow[i]);
        add(26,"LEFTBRACE","["); add(27,"RIGHTBRACE","]"); add(28,"ENTER","Enter"); add(29,"LEFTCTRL","左 Ctrl");
        String[] arow = {"A","S","D","F","G","H","J","K","L"};
        for (int i = 0; i < arow.length; i++) add(30+i,arow[i],arow[i]);
        add(39,"SEMICOLON",";"); add(40,"APOSTROPHE","'"); add(41,"GRAVE","`"); add(42,"LEFTSHIFT","左 Shift"); add(43,"BACKSLASH","\\");
        String[] zrow = {"Z","X","C","V","B","N","M"};
        for (int i = 0; i < zrow.length; i++) add(44+i,zrow[i],zrow[i]);
        add(51,"COMMA",","); add(52,"DOT","."); add(53,"SLASH","/"); add(54,"RIGHTSHIFT","右 Shift");
        add(56,"LEFTALT","左 Alt"); add(57,"SPACE","Space"); add(58,"CAPSLOCK","Caps Lock");
        for (int i = 1; i <= 10; i++) add(58+i,"F"+i,"F"+i);
        add(86,"102ND","Intl \\"); add(87,"F11","F11"); add(88,"F12","F12");
        add(97,"RIGHTCTRL","右 Ctrl"); add(99,"SYSRQ","Print Screen"); add(100,"RIGHTALT","右 Alt");
        add(102,"HOME","Home"); add(103,"UP","↑"); add(104,"PAGEUP","Page Up");
        add(105,"LEFT","←"); add(106,"RIGHT","→"); add(107,"END","End"); add(108,"DOWN","↓");
        add(109,"PAGEDOWN","Page Down"); add(111,"DELETE","Delete"); add(113,"MUTE","静音");
        add(114,"VOLUMEDOWN","音量 −"); add(115,"VOLUMEUP","音量 +"); add(122,"HANGEUL","语言切换");
        add(125,"LEFTMETA","左 Meta"); add(126,"RIGHTMETA","右 Meta"); add(139,"MENU","Menu");
        add(163,"NEXTSONG","下一曲"); add(164,"PLAYPAUSE","播放 / 暂停"); add(165,"PREVIOUSSONG","上一曲");
        add(224,"BRIGHTNESSDOWN","亮度 −"); add(225,"BRIGHTNESSUP","亮度 +"); add(464,"FN","Fn");
    }
    private KeyCatalog() {}
    static Key key(int code) {
        Key known = BY_CODE.get(code);
        return known != null ? known : new Key(code, "KEY_CODE_" + code, "按键 " + code);
    }
    static String label(int code) { return key(code).label; }
    static String token(int code) { return key(code).token; }
    static List<Key> all() { return Collections.unmodifiableList(new ArrayList<>(BY_CODE.values())); }
    static int code(Object value) {
        if (value instanceof Number) {
            double raw = ((Number) value).doubleValue();
            int code = ((Number) value).intValue();
            if (Double.isNaN(raw) || Double.isInfinite(raw) || raw != code)
                throw new IllegalArgumentException("按键代码必须是整数");
            MappingConfig.requireKey(code);
            return code;
        }
        if (!(value instanceof String)) throw new IllegalArgumentException("按键必须是 KEY_* 名称或数字代码");
        String text = (String) value;
        Key known = BY_TOKEN.get(text);
        if (known != null) return known.code;
        if (text.matches("KEY_CODE_[1-9][0-9]{0,2}")) {
            int code = Integer.parseInt(text.substring("KEY_CODE_".length()));
            MappingConfig.requireKey(code);
            return code;
        }
        throw new IllegalArgumentException("未知按键：" + text);
    }
}
