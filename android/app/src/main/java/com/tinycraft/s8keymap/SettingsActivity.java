package com.tinycraft.s8keymap;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import rikka.shizuku.Shizuku;

/** Infrequent setup and explicit local JSON import/export. */
public final class SettingsActivity extends Activity {
    private static final int OPEN_CONFIG = 301, SAVE_CONFIG = 302;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView connectionStatus, serviceStatus, message;
    private final Runnable refresh = new Runnable() {
        @Override public void run() { updateStatus(); handler.postDelayed(this,1000); }
    };
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Ui.BG); getWindow().setNavigationBarColor(Ui.BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(Ui.BG);
        android.widget.FrameLayout center = new android.widget.FrameLayout(this);
        LinearLayout page = Ui.vertical(this);
        page.setPadding(Ui.dp(this,26),Ui.dp(this,30),Ui.dp(this,26),Ui.dp(this,48));
        android.widget.FrameLayout.LayoutParams cp = new android.widget.FrameLayout.LayoutParams(
                Math.min(Ui.windowWidth(this),Ui.dp(this,900)), -2, android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
        center.addView(page,cp); scroll.addView(center); setContentView(scroll);
        TextView back=Ui.text(this,"←  返回键盘",14,Ui.ACCENT,true); back.setOnClickListener(v -> finish()); back.setPadding(0,0,0,Ui.dp(this,18)); page.addView(back);
        page.addView(Ui.text(this,"设置",29,Ui.INK,true)); Ui.gap(page,7);
        page.addView(Ui.text(this,"连接与配置文件都在这里。日常只需关注你的按键。",14,Ui.MUTED,false));
        Ui.gap(page,24);
        LinearLayout connection=Ui.card(this,22);
        connection.addView(Ui.text(this,"连接与服务",18,Ui.INK,true)); Ui.gap(connection,8);
        connection.addView(Ui.text(this,"使用已启动的 Shizuku 提供 shell 权限，不需要 root 或解锁 bootloader。",13,Ui.MUTED,false)); Ui.gap(connection,16);
        connectionStatus=Ui.text(this,"正在检查连接",14,Ui.INK,true); connection.addView(connectionStatus); Ui.gap(connection,6);
        serviceStatus=Ui.text(this,"",13,Ui.MUTED,false); connection.addView(serviceStatus); Ui.gap(connection,16);
        connection.addView(Ui.button(this,"请求 Shizuku 授权",false,v -> requestShizuku())); Ui.gap(connection,10);
        LinearLayout actions=Ui.horizontal(this);
        actions.addView(Ui.button(this,"启用 / 恢复监听",true,v -> enable()), Ui.widthWeight(1));
        LinearLayout.LayoutParams lp=Ui.widthWeight(1); lp.leftMargin=Ui.dp(this,10);
        actions.addView(Ui.button(this,"停用映射",false,v -> disable()),lp); connection.addView(actions);
        Ui.gap(connection,14);
        connection.addView(Ui.text(this,"重启或 adbd 被系统重启后，无 root 的 Shizuku 自身需要重新启动；返回后映射会自动重连。",12,Ui.MUTED,false));
        page.addView(connection); Ui.gap(page,18);

        LinearLayout file=Ui.card(this,22);
        file.addView(Ui.text(this,"本地配置文件",18,Ui.INK,true)); Ui.gap(file,8);
        file.addView(Ui.text(this,"keymap.json",15,Ui.ACCENT,true)); Ui.gap(file,4);
        file.addView(Ui.text(this,MappingStore.file(this).getAbsolutePath(),11,Ui.MUTED,false)); Ui.gap(file,6);
        file.addView(Ui.text(this,"映射保存在本机应用数据中，可直接编辑 JSON。导出用于备份；修改导出的副本后需重新导入。保存后驱动会短暂重载，请松开按键。",13,Ui.MUTED,false)); Ui.gap(file,16);
        file.addView(Ui.button(this,"编辑 JSON",false,v -> editJson())); Ui.gap(file,10);
        LinearLayout files=Ui.horizontal(this);
        files.addView(Ui.button(this,"导入 JSON",false,v -> importFile()),Ui.widthWeight(1));
        LinearLayout.LayoutParams fp=Ui.widthWeight(1); fp.leftMargin=Ui.dp(this,10);
        files.addView(Ui.button(this,"导出 JSON",false,v -> exportFile()),fp); file.addView(files); Ui.gap(file,10);
        file.addView(Ui.button(this,"恢复默认映射",false,v -> confirmDefaults()));
        page.addView(file); Ui.gap(page,18);
        message=Ui.text(this,"",13,Ui.ACCENT,false); page.addView(message);
    }
    @Override protected void onResume() { super.onResume(); handler.post(refresh); }
    @Override protected void onPause() { handler.removeCallbacks(refresh); super.onPause(); }
    private void updateStatus() {
        String connection;
        try {
            connection=!Shizuku.pingBinder() ? "●  Shizuku 未运行" : Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED ? "●  Shizuku 已连接并授权" : "●  Shizuku 已连接，等待授权";
        } catch (RuntimeException e) { connection="●  无法读取 Shizuku 状态"; }
        connectionStatus.setText(connection);
        boolean enabled=WatcherService.enabled(this);
        serviceStatus.setText("映射服务：" + (enabled ? "已启用\n" + (WatcherService.running ? WatcherService.status : "监听未运行，请点击恢复监听") : "已停用"));
    }
    private void requestShizuku() {
        try {
            if (!Shizuku.pingBinder()) throw new IllegalStateException("请先安装并启动 Shizuku");
            if (Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED) message.setText("Shizuku 已授权。");
            else if (Shizuku.shouldShowRequestPermissionRationale()) message.setText("授权已被拒绝，请在 Shizuku 的授权管理中允许本应用。");
            else { Shizuku.requestPermission(101); message.setText("请在 Shizuku 弹窗中选择允许。"); }
        } catch (RuntimeException e) { message.setText("无法授权：" + e.getMessage()); }
    }
    private void enable() {
        try {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},102);
            if (!WatcherService.prefs(this).edit().putBoolean("enabled",true).commit()) throw new IllegalStateException("无法保存设置");
            WatcherService.launch(this);
            message.setText("已启用监听，映射生效状态以连接状态为准。"); updateStatus();
        } catch (RuntimeException e) { message.setText("监听启动失败：" + e.getMessage()); }
    }
    private void disable() {
        if (!WatcherService.prefs(this).edit().putBoolean("enabled",false).commit()) { message.setText("无法保存设置"); return; }
        stopService(new Intent(this,WatcherService.class));
        message.setText("已停用；不会停止其他程序。所有映射规则仍保存在本地。"); updateStatus();
    }
    private void editJson() {
        final String current;
        try { current=MappingStore.raw(this); }
        catch (RuntimeException e) { showError("无法读取 JSON",e); return; }
        EditText input=new EditText(this);
        input.setTypeface(Typeface.MONOSPACE); input.setTextSize(12);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setGravity(Gravity.TOP | Gravity.START); input.setMinLines(10); input.setMaxLines(18);
        input.setText(current);
        LinearLayout wrap=Ui.vertical(this); wrap.setPadding(Ui.dp(this,24),0,Ui.dp(this,24),0); wrap.addView(input);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("编辑 keymap.json").setView(wrap)
                .setNegativeButton("取消",null).setPositiveButton("保存并应用",null).create();
        dialog.setOnShowListener(unused -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                MappingConfig parsed=MappingStore.fromJson(input.getText().toString());
                MappingStore.save(this,parsed);
                dialog.dismiss(); message.setText("JSON 已验证并保存；如映射服务已启用，将自动应用。");
            } catch (RuntimeException e) { input.setError("配置无效：" + e.getMessage()); }
        }));
        dialog.show();
    }
    private void importFile() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try { startActivityForResult(intent,OPEN_CONFIG); }
        catch (RuntimeException e) { message.setText("无法打开文件选择器：" + e.getMessage()); }
    }
    private void exportFile() {
        try { MappingStore.load(this); }
        catch (RuntimeException e) { showError("配置文件无法读取",e); return; }
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE,"s8-keymap.json");
        try { startActivityForResult(intent,SAVE_CONFIG); }
        catch (RuntimeException e) { message.setText("无法打开文件选择器：" + e.getMessage()); }
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if (resultCode!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri=data.getData();
        try {
            if (requestCode==OPEN_CONFIG) {
                final MappingConfig imported;
                try (InputStream input=getContentResolver().openInputStream(uri)) {
                    if (input==null) throw new java.io.IOException("无法打开文件");
                    imported=MappingStore.fromJson(MappingStore.readText(input));
                }
                new AlertDialog.Builder(this).setTitle("导入映射？")
                        .setMessage("将用文件中的 " + imported.size() + " 条规则替换当前映射。文件格式已通过检查。")
                        .setNegativeButton("取消",null).setPositiveButton("导入",(d,w) -> {
                            try { MappingStore.save(this,imported); message.setText("已导入并保存在本地；如映射服务已启用，将自动应用。"); }
                            catch (RuntimeException e) { showError("导入失败",e); }
                        }).show();
            } else if (requestCode==SAVE_CONFIG) {
                String json=MappingStore.toJson(MappingStore.load(this));
                try (OutputStream output=getContentResolver().openOutputStream(uri,"wt")) {
                    if (output==null) throw new java.io.IOException("无法创建文件");
                    output.write(json.getBytes(StandardCharsets.UTF_8));
                }
                message.setText("已导出 JSON 副本；修改副本后请重新导入。");
            }
        } catch (Exception e) { showError(requestCode==OPEN_CONFIG ? "导入失败" : "导出失败",e); }
    }
    private void confirmDefaults() {
        new AlertDialog.Builder(this).setTitle("恢复默认映射？")
                .setMessage("将替换当前所有规则：Caps 单击 Esc、按住 Ctrl；Esc 变为 Caps；Tab 单击 Tab、按住 Alt。")
                .setNegativeButton("取消",null).setPositiveButton("恢复",(d,w) -> {
                    try { MappingStore.save(this,MappingStore.defaults(this)); message.setText("已恢复并保存默认映射。"); }
                    catch (RuntimeException e) { showError("恢复失败",e); }
                }).show();
    }
    private void showError(String title,Throwable e) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(e.getMessage()).setPositiveButton("知道了",null).show();
    }
}
