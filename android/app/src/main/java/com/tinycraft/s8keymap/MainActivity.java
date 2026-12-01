package com.tinycraft.s8keymap;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.FileObserver;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** User-facing keyboard driver: the page edits the same local JSON used by the mapper. */
public final class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout page;
    private TextView statusLabel, statusDot;
    private MappingConfig config;
    private FileObserver configObserver;
    private final Runnable refreshStatus = new Runnable() {
        @Override public void run() {
            updateStatus();
            handler.postDelayed(this, 1000);
        }
    };

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        android.widget.FrameLayout center = new android.widget.FrameLayout(this);
        page = Ui.vertical(this);
        int pad = Ui.dp(this, 26);
        page.setPadding(pad, Ui.dp(this,30), pad, Ui.dp(this,48));
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                Math.min(Ui.windowWidth(this), Ui.dp(this, 1320)),
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        center.addView(page, lp);
        scroll.addView(center);
        setContentView(scroll);
        configObserver = new FileObserver(getFilesDir(), FileObserver.CLOSE_WRITE | FileObserver.MOVED_TO | FileObserver.CREATE | FileObserver.DELETE) {
            @Override public void onEvent(int event, String path) {
                if (MappingStore.FILE_NAME.equals(path)) handler.post(MainActivity.this::rebuild);
            }
        };
        configObserver.startWatching();
    }
    @Override protected void onDestroy() {
        if (configObserver != null) configObserver.stopWatching();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
    @Override protected void onResume() {
        super.onResume();
        rebuild();
        handler.post(refreshStatus);
    }
    @Override protected void onPause() { handler.removeCallbacks(refreshStatus); super.onPause(); }

    private void rebuild() {
        page.removeAllViews();
        LinearLayout header = Ui.horizontal(this);
        LinearLayout titleColumn = Ui.vertical(this);
        TextView eyebrow = Ui.text(this, "TINY CRAFT  /  BOOK COVER", 11, Ui.ACCENT, true);
        eyebrow.setLetterSpacing(.12f);
        titleColumn.addView(eyebrow);
        Ui.gap(titleColumn, 8);
        titleColumn.addView(Ui.text(this, "让每个按键，恰到好处。", 29, Ui.INK, true));
        Ui.gap(titleColumn, 7);
        titleColumn.addView(Ui.text(this, "在键盘上选择一个键，定义它的另一种用法。", 14, Ui.MUTED, false));
        header.addView(titleColumn, Ui.widthWeight(1));
        TextView settings = Ui.button(this, "⚙  设置", false, v -> openSettings());
        header.addView(settings);
        page.addView(header);
        Ui.gap(page, 24);

        LinearLayout statusCard = Ui.horizontal(this);
        statusCard.setPadding(Ui.dp(this,18),Ui.dp(this,14),Ui.dp(this,18),Ui.dp(this,14));
        statusCard.setBackground(Ui.shape(this, Ui.SURFACE, 16, Ui.LINE));
        statusDot = Ui.text(this, "●", 13, Ui.MUTED, true);
        statusCard.addView(statusDot);
        TextView device = Ui.text(this, "  Book Cover Keyboard Slim", 14, Ui.INK, true);
        statusCard.addView(device);
        View space = new View(this);
        statusCard.addView(space, Ui.widthWeight(1));
        statusLabel = Ui.text(this, "等待配置", 12, Ui.MUTED, true);
        statusCard.addView(statusLabel);
        statusCard.setOnClickListener(v -> openSettings());
        page.addView(statusCard);
        Ui.gap(page, 28);
        try { config = MappingStore.load(this); }
        catch (RuntimeException e) {
            config = null;
            LinearLayout error = Ui.card(this,22);
            error.addView(Ui.text(this, "配置文件无法读取", 18, Ui.INK, true));
            Ui.gap(error,8);
            error.addView(Ui.text(this, e.getMessage() + "\n文件没有被覆盖。请到设置中导入配置或恢复默认。", 14, Ui.MUTED, false));
            Ui.gap(error,15);
            error.addView(Ui.button(this, "打开设置", true, v -> openSettings()));
            page.addView(error);
            updateStatus();
            return;
        }

        LinearLayout section = Ui.horizontal(this);
        LinearLayout left = Ui.vertical(this);
        left.addView(Ui.text(this, "键盘布局", 20, Ui.INK, true));
        Ui.gap(left,5);
        left.addView(Ui.text(this, "点击键帽编辑 · 绿色表示已映射 · 窄屏可左右滑动", 13, Ui.MUTED, false));
        section.addView(left, Ui.widthWeight(1));
        TextView count = Ui.text(this, config.size() + "  条映射", 13, Ui.ACCENT, true);
        count.setPadding(Ui.dp(this,13), Ui.dp(this,7), Ui.dp(this,13), Ui.dp(this,7));
        count.setBackground(Ui.shape(this, Ui.SOFT, 20, 0));
        section.addView(count);
        page.addView(section);
        Ui.gap(page,14);
        page.addView(keyboard());
        Ui.gap(page,10);
        page.addView(Ui.text(this, "布局为示意；Fn 和部分特殊键是否可用取决于键盘是否向系统上报。", 12, Ui.MUTED, false));
        Ui.gap(page,30);

        LinearLayout rulesHeader = Ui.horizontal(this);
        LinearLayout headings = Ui.vertical(this);
        headings.addView(Ui.text(this, "映射规则", 20, Ui.INK, true));
        Ui.gap(headings,5);
        headings.addView(Ui.text(this, "保存在平板本地，服务连接后自动应用。", 13, Ui.MUTED, false));
        rulesHeader.addView(headings, Ui.widthWeight(1));
        rulesHeader.addView(Ui.button(this, "+  新增映射", true, v -> chooseSource()));
        page.addView(rulesHeader);
        Ui.gap(page,14);
        if (config.size() == 0) {
            LinearLayout empty = Ui.card(this,24);
            empty.addView(Ui.text(this, "还没有映射", 16, Ui.INK, true));
            Ui.gap(empty,6);
            empty.addView(Ui.text(this, "选择上方键帽或点击「新增映射」。未设置的键保持原样。", 13, Ui.MUTED, false));
            page.addView(empty);
        } else {
            LinearLayout list = Ui.card(this, 0);
            int index = 0;
            for (MappingConfig.Rule rule : config.rules().values()) {
                if (index++ > 0) {
                    View divider = new View(this); divider.setBackgroundColor(Ui.LINE);
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Ui.dp(this,1));
                    dlp.leftMargin = dlp.rightMargin = Ui.dp(this,18);
                    list.addView(divider, dlp);
                }
                list.addView(ruleRow(rule));
            }
            page.addView(list);
        }
        updateStatus();
    }

    private void openSettings() { startActivity(new Intent(this, SettingsActivity.class)); }
    private void updateStatus() {
        if (statusLabel == null || statusDot == null) return;
        boolean enabled = WatcherService.enabled(this);
        String state = WatcherService.status;
        boolean active = enabled && WatcherService.running && state.startsWith("映射生效");
        boolean applying = enabled && (state.contains("正在") || state.contains("已保存"));
        boolean error = enabled && (state.contains("错误") || state.contains("锁冲突") || state.contains("失败"));
        String label = active ? "映射已生效" : !enabled ? "映射未启用" : applying ? "正在应用" : error ? "需要检查" : "等待连接";
        int color = active ? Ui.ACCENT : (applying || error) ? Ui.GOLD : Ui.MUTED;
        statusDot.setTextColor(color); statusLabel.setTextColor(color); statusLabel.setText(label);
        statusLabel.setContentDescription(label + "，点击查看设置");
    }

    private View keyboard() {
        LinearLayout shell = Ui.vertical(this);
        shell.setPadding(Ui.dp(this,12),Ui.dp(this,12),Ui.dp(this,12),Ui.dp(this,12));
        shell.setBackground(Ui.shape(this, Ui.BOARD, 22, 0));
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setFillViewport(true);
        scroller.setHorizontalScrollBarEnabled(true);
        LinearLayout board = Ui.vertical(this);
        // HorizontalScrollView measures its child with UNSPECIFIED width; a
        // minimum width prevents weighted rows collapsing to their text widths.
        board.setMinimumWidth(Ui.dp(this, 760));
        scroller.addView(board, new android.widget.FrameLayout.LayoutParams(-1, -2));
        shell.addView(scroller);
        addKeyRow(board, new int[]{1,59,60,61,62,63,64,65,66,67,68,87,88,111}, new float[]{1.2f,1,1,1,1,1,1,1,1,1,1,1,1,1.3f});
        addKeyRow(board, new int[]{41,2,3,4,5,6,7,8,9,10,11,12,13,14}, new float[]{1,1,1,1,1,1,1,1,1,1,1,1,1,1.8f});
        addKeyRow(board, new int[]{15,16,17,18,19,20,21,22,23,24,25,26,27,43}, new float[]{1.5f,1,1,1,1,1,1,1,1,1,1,1,1,1.3f});
        addKeyRow(board, new int[]{58,30,31,32,33,34,35,36,37,38,39,40,28}, new float[]{1.8f,1,1,1,1,1,1,1,1,1,1,1,2});
        addKeyRow(board, new int[]{42,44,45,46,47,48,49,50,51,52,53,54,103}, new float[]{2.1f,1,1,1,1,1,1,1,1,1,1,1.9f,1});
        addKeyRow(board, new int[]{464,29,125,56,57,100,105,108,106}, new float[]{1,1.2f,1.2f,1.2f,5.2f,1.2f,1,1,1});
        return shell;
    }
    private void addKeyRow(LinearLayout board, int[] codes, float[] weights) {
        LinearLayout row = Ui.horizontal(this);
        for (int i = 0; i < codes.length; i++) {
            int code = codes[i];
            MappingConfig.Rule rule = config.get(code);
            LinearLayout key = Ui.vertical(this);
            key.setGravity(Gravity.CENTER);
            key.setPadding(Ui.dp(this,3),Ui.dp(this,3),Ui.dp(this,3),Ui.dp(this,3));
            key.setBackground(Ui.ripple(this, rule == null ? Ui.SURFACE : Ui.SOFT, 10, rule == null ? Ui.LINE : 0xffa9d5c5));
            TextView label = Ui.text(this, shortLabel(code), 13, Ui.INK, true);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(1);
            key.addView(label);
            if (rule != null) {
                TextView map = Ui.text(this, compact(rule), 9, Ui.ACCENT, true);
                map.setGravity(Gravity.CENTER); map.setMaxLines(1);
                key.addView(map);
            }
            String description = KeyCatalog.label(code) + (rule == null ? "，未映射" : "，" + detail(rule));
            key.setContentDescription(description + "，点击编辑");
            key.setFocusable(true); key.setOnClickListener(v -> editKey(code));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this,52), weights[i]);
            lp.setMargins(Ui.dp(this,3),Ui.dp(this,3),Ui.dp(this,3),Ui.dp(this,3));
            row.addView(key, lp);
        }
        board.addView(row);
    }
    private static String shortLabel(int code) {
        switch (code) {
            case 29: return "Ctrl"; case 97: return "Ctrl"; case 56: case 100: return "Alt";
            case 125: case 126: return "Meta"; case 42: case 54: return "Shift";
            case 58: return "Caps"; default: return KeyCatalog.label(code);
        }
    }
    private static String compact(MappingConfig.Rule rule) {
        return rule.dual ? shortLabel(rule.tap) + " / " + shortLabel(rule.hold) : "→ " + shortLabel(rule.tap);
    }
    private static String detail(MappingConfig.Rule rule) {
        return rule.dual ? "单击 " + KeyCatalog.label(rule.tap) + "  ·  按住 " + KeyCatalog.label(rule.hold)
                : "映射为 " + KeyCatalog.label(rule.tap);
    }
    private View ruleRow(MappingConfig.Rule rule) {
        LinearLayout row = Ui.horizontal(this);
        row.setPadding(Ui.dp(this,18), Ui.dp(this,15), Ui.dp(this,18), Ui.dp(this,15));
        TextView key = Ui.text(this, shortLabel(rule.source), 13, Ui.ACCENT, true);
        key.setGravity(Gravity.CENTER); key.setMinWidth(Ui.dp(this,70)); key.setMinHeight(Ui.dp(this,44));
        key.setPadding(Ui.dp(this,8), Ui.dp(this,10), Ui.dp(this,8), Ui.dp(this,10));
        key.setBackground(Ui.shape(this, Ui.SOFT, 10, 0));
        row.addView(key);
        LinearLayout desc = Ui.vertical(this);
        desc.setPadding(Ui.dp(this,16),0,Ui.dp(this,8),0);
        desc.addView(Ui.text(this, KeyCatalog.label(rule.source), 15, Ui.INK, true));
        Ui.gap(desc,4);
        desc.addView(Ui.text(this, detail(rule), 13, Ui.MUTED, false));
        row.addView(desc, Ui.widthWeight(1));
        TextView type = Ui.text(this, rule.dual ? "双功能" : "单键", 11, Ui.ACCENT, true);
        type.setPadding(Ui.dp(this,10),Ui.dp(this,5),Ui.dp(this,10),Ui.dp(this,5));
        type.setBackground(Ui.shape(this, Ui.SOFT, 18, 0));
        row.addView(type);
        TextView edit = Ui.button(this, "编辑", false, v -> editKey(rule.source));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-2,-2); elp.leftMargin=Ui.dp(this,10);
        row.addView(edit, elp);
        row.setOnClickListener(v -> editKey(rule.source));
        return row;
    }

    private void chooseSource() { chooseKey("选择要映射的键", false, true, this::editKey); }
    private interface KeyPicked { void selected(int code); }
    private void chooseKey(String title, boolean modifiersOnly, boolean markSources, KeyPicked picked) {
        List<KeyCatalog.Key> keys = new ArrayList<>();
        if (modifiersOnly) for (int code : MappingConfig.MODIFIERS) keys.add(KeyCatalog.key(code));
        else keys.addAll(KeyCatalog.all());
        String[] names = new String[keys.size()];
        for (int i = 0; i < names.length; i++) {
            KeyCatalog.Key k = keys.get(i);
            names[i] = k.label + "     " + k.token + (markSources && config != null && config.get(k.code) != null ? "  · 已映射" : "");
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(title).setItems(names, (d, which) -> picked.selected(keys.get(which).code))
                .setNegativeButton("取消", null);
        if (!modifiersOnly) builder.setNeutralButton("其他代码", (d, which) -> enterCode(picked));
        builder.show();
    }
    private void enterCode(KeyPicked picked) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true); input.setHint("Linux evdev 代码（1–767）");
        LinearLayout wrap = Ui.vertical(this); wrap.setPadding(Ui.dp(this,24), 0, Ui.dp(this,24), 0); wrap.addView(input);
        wrap.addView(Ui.text(this, "需是键盘实际上报且 Android 能识别的 Linux 按键代码。", 12, Ui.MUTED, false));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("输入其他按键代码").setView(wrap)
                .setNegativeButton("取消", null).setPositiveButton("继续", null).create();
        dialog.setOnShowListener(unused -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                int code = Integer.parseInt(input.getText().toString());
                MappingConfig.requireKey(code);
                dialog.dismiss(); picked.selected(code);
            } catch (RuntimeException e) { input.setError("请输入 1–767 之间的整数"); }
        }));
        dialog.show();
    }
    private void editKey(int source) { if (config != null) new RuleEditor(source).show(); }

    private final class RuleEditor {
        final int source;
        final MappingConfig.Rule existing;
        boolean dual;
        int target, hold;
        final LinearLayout body = Ui.vertical(MainActivity.this);
        final LinearLayout fields = Ui.vertical(MainActivity.this);
        TextView singleMode, dualMode;
        AlertDialog dialog;
        RuleEditor(int source) {
            this.source=source;
            existing=config.get(source);
            dual=existing != null && existing.dual;
            target=existing != null ? existing.tap : source;
            hold=dual ? existing.hold : 29;
        }
        void show() {
            body.setPadding(Ui.dp(MainActivity.this,24), Ui.dp(MainActivity.this,14), Ui.dp(MainActivity.this,24), Ui.dp(MainActivity.this,6));
            TextView subtitle=Ui.text(MainActivity.this, KeyCatalog.token(source) + "  ·  选择映射方式", 13, Ui.MUTED, false);
            body.addView(subtitle); Ui.gap(body,18);
            LinearLayout modes=Ui.horizontal(MainActivity.this);
            singleMode=Ui.button(MainActivity.this, "单键映射", false, v -> { dual=false; render(); });
            dualMode=Ui.button(MainActivity.this, "单击 / 按住", false, v -> { dual=true; render(); });
            modes.addView(singleMode, Ui.widthWeight(1));
            LinearLayout.LayoutParams mlp=Ui.widthWeight(1); mlp.leftMargin=Ui.dp(MainActivity.this,8); modes.addView(dualMode,mlp);
            body.addView(modes); Ui.gap(body,18); body.addView(fields);
            render();
            AlertDialog.Builder builder=new AlertDialog.Builder(MainActivity.this).setTitle("编辑  " + KeyCatalog.label(source))
                    .setView(body).setNegativeButton("取消", null).setPositiveButton("保存映射", null);
            if (existing != null) builder.setNeutralButton("移除", null);
            dialog=builder.create();
            dialog.setOnShowListener(unused -> {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> save());
                if (existing != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                    try { MappingStore.save(MainActivity.this, config.without(source)); dialog.dismiss(); rebuild(); }
                    catch (RuntimeException e) { showError(e); }
                });
            });
            dialog.show();
            Window window=dialog.getWindow();
            if (window != null) window.setLayout(Math.max(1, Math.min(Ui.windowWidth(MainActivity.this) - Ui.dp(MainActivity.this,36), Ui.dp(MainActivity.this,530))), -2);
        }
        void render() {
            modeStyle(singleMode, !dual); modeStyle(dualMode, dual);
            fields.removeAllViews();
            addField(dual ? "单击时发送" : "映射为", target, false, code -> { target=code; render(); });
            if (dual) { Ui.gap(fields,15); addField("按住时作为", hold, true, code -> { hold=code; render(); }); }
            Ui.gap(fields,15);
            TextView tip=Ui.text(MainActivity.this, dual ? "单独点击发送上方按键；按住并按下其他键时，立即作为修饰键。" : "按下、松开和长按重复都会发送为所选按键。", 12, Ui.MUTED, false);
            fields.addView(tip);
        }
        void modeStyle(TextView mode, boolean selected) {
            mode.setTextColor(selected ? Ui.SURFACE : Ui.ACCENT);
            mode.setBackground(Ui.ripple(MainActivity.this, selected ? Ui.ACCENT : Ui.SOFT, 12, 0));
        }
        void addField(String title, int code, boolean modifiersOnly, KeyPicked picked) {
            fields.addView(Ui.text(MainActivity.this,title,12,Ui.MUTED,true)); Ui.gap(fields,6);
            TextView selector=Ui.text(MainActivity.this,KeyCatalog.label(code) + "    ▾",15,Ui.INK,true);
            selector.setMinHeight(Ui.dp(MainActivity.this,48)); selector.setGravity(Gravity.CENTER_VERTICAL);
            selector.setPadding(Ui.dp(MainActivity.this,14),Ui.dp(MainActivity.this,9),Ui.dp(MainActivity.this,14),Ui.dp(MainActivity.this,9));
            selector.setBackground(Ui.ripple(MainActivity.this,Ui.BG,12,Ui.LINE));
            selector.setOnClickListener(v -> chooseKey(title, modifiersOnly, false, picked)); fields.addView(selector);
        }
        void save() {
            try {
                MappingConfig.Rule rule=dual ? MappingConfig.Rule.dual(source,target,hold) : MappingConfig.Rule.single(source,target);
                MappingStore.save(MainActivity.this,config.with(rule));
                dialog.dismiss(); rebuild();
            } catch (RuntimeException e) { showError(e); }
        }
    }
    private void showError(Throwable e) {
        new AlertDialog.Builder(this).setTitle("无法保存映射").setMessage(e.getMessage()).setPositiveButton("知道了",null).show();
    }
}
