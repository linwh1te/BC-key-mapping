package com.tinycraft.s8keymap;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/** Immutable, validated mapping configuration shared by UI and the shell bridge. */
final class MappingConfig {
    static final int MAX_RULES = 64;
    static final int[] MODIFIERS = {29, 97, 42, 54, 56, 100, 125, 126};

    static final class Rule {
        final int source, tap, hold;
        final boolean dual;
        private Rule(int source, boolean dual, int tap, int hold) {
            requireKey(source); requireKey(tap);
            if (dual && !isModifier(hold)) throw new IllegalArgumentException("按住动作必须是修饰键");
            this.source = source; this.dual = dual; this.tap = tap; this.hold = dual ? hold : 0;
        }
        static Rule single(int source, int output) { return new Rule(source, false, output, 0); }
        static Rule dual(int source, int tap, int hold) { return new Rule(source, true, tap, hold); }
    }

    private final Map<Integer, Rule> rules;
    private MappingConfig(Map<Integer, Rule> rules) {
        this.rules = Collections.unmodifiableMap(new TreeMap<>(rules));
    }
    Map<Integer, Rule> rules() { return rules; }
    Rule get(int source) { return rules.get(source); }
    int size() { return rules.size(); }
    MappingConfig with(Rule rule) {
        TreeMap<Integer, Rule> next = new TreeMap<>(rules);
        next.put(rule.source, rule);
        if (next.size() > MAX_RULES) throw new IllegalArgumentException("最多支持 64 条规则");
        return new MappingConfig(next);
    }
    MappingConfig without(int source) {
        TreeMap<Integer, Rule> next = new TreeMap<>(rules);
        next.remove(source);
        return new MappingConfig(next);
    }
    String serialize() {
        StringBuilder text = new StringBuilder("v1");
        for (Rule rule : rules.values()) {
            text.append(';').append(rule.source).append(rule.dual ? ",d," : ",s,").append(rule.tap);
            if (rule.dual) text.append(',').append(rule.hold);
        }
        return text.toString();
    }
    static MappingConfig parse(String input) {
        if (input == null || input.length() > 4096) throw new IllegalArgumentException("配置为空或过长");
        String[] parts = input.split(";", -1);
        if (parts.length < 1 || !"v1".equals(parts[0]) || parts.length - 1 > MAX_RULES)
            throw new IllegalArgumentException("配置版本或规则数量无效");
        TreeMap<Integer, Rule> parsed = new TreeMap<>();
        for (int i = 1; i < parts.length; i++) {
            String[] fields = parts[i].split(",", -1);
            if (fields.length < 3) throw new IllegalArgumentException("规则格式无效");
            int source = parseKey(fields[0]);
            Rule rule;
            if (fields.length == 3 && "s".equals(fields[1])) {
                rule = Rule.single(source, parseKey(fields[2]));
            } else if (fields.length == 4 && "d".equals(fields[1])) {
                rule = Rule.dual(source, parseKey(fields[2]), parseKey(fields[3]));
            } else throw new IllegalArgumentException("映射方式无效");
            if (parsed.put(source, rule) != null) throw new IllegalArgumentException("同一个按键配置了多条规则");
        }
        return new MappingConfig(parsed);
    }
    static boolean isModifier(int code) {
        for (int value : MODIFIERS) if (value == code) return true;
        return false;
    }
    private static int parseKey(String value) {
        if (!value.matches("[1-9][0-9]{0,2}")) throw new IllegalArgumentException("按键代码格式无效");
        int code = Integer.parseInt(value);
        requireKey(code);
        return code;
    }
    static void requireKey(int code) {
        if (code < 1 || code > 767) throw new IllegalArgumentException("Linux 按键代码须在 1–767 之间");
    }
}
