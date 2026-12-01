package com.tinycraft.s8keymap;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small, dependency-free visual system for the tablet settings app. */
final class Ui {
    static final int BG = 0xfff3f6f2;
    static final int SURFACE = 0xffffffff;
    static final int INK = 0xff18302d;
    static final int MUTED = 0xff6d807a;
    static final int ACCENT = 0xff146e5e;
    static final int SOFT = 0xffe1f1e9;
    static final int LINE = 0xffdbe5dd;
    static final int BOARD = 0xffe7eee7;
    static final int GOLD = 0xffa9671e;
    private Ui() {}
    static int dp(Context c, float value) { return (int) (value * c.getResources().getDisplayMetrics().density + .5f); }
    static int windowWidth(Context c) {
        WindowManager wm = c.getSystemService(WindowManager.class);
        return wm != null ? wm.getCurrentWindowMetrics().getBounds().width() : c.getResources().getDisplayMetrics().widthPixels;
    }
    static GradientDrawable shape(Context c, int color, int radius, int stroke) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(c, radius));
        if (stroke != 0) background.setStroke(dp(c, 1), stroke);
        return background;
    }
    static RippleDrawable ripple(Context c, int color, int radius, int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(0x25146e5e), shape(c, color, radius, stroke), null);
    }
    static TextView text(Context c, String value, float sp, int color, boolean bold) {
        TextView view = new TextView(c);
        view.setText(value); view.setTextSize(sp); view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        else view.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        view.setIncludeFontPadding(false);
        return view;
    }
    static LinearLayout vertical(Context c) {
        LinearLayout view = new LinearLayout(c); view.setOrientation(LinearLayout.VERTICAL); return view;
    }
    static LinearLayout horizontal(Context c) {
        LinearLayout view = new LinearLayout(c); view.setOrientation(LinearLayout.HORIZONTAL); view.setGravity(Gravity.CENTER_VERTICAL); return view;
    }
    static LinearLayout card(Context c, int padding) {
        LinearLayout card = vertical(c);
        card.setPadding(dp(c,padding),dp(c,padding),dp(c,padding),dp(c,padding));
        card.setBackground(shape(c, SURFACE, 20, LINE));
        return card;
    }
    static TextView button(Context c, String title, boolean primary, View.OnClickListener click) {
        TextView button = text(c, title, 14, primary ? SURFACE : ACCENT, true);
        button.setGravity(Gravity.CENTER); button.setMinHeight(dp(c,44));
        button.setPadding(dp(c,16),dp(c,9),dp(c,16),dp(c,9));
        button.setBackground(ripple(c, primary ? ACCENT : SOFT, 12, 0));
        button.setOnClickListener(click);
        button.setFocusable(true);
        return button;
    }
    static void gap(LinearLayout parent, int height) {
        View gap = new View(parent.getContext()); parent.addView(gap, new LinearLayout.LayoutParams(1, dp(parent.getContext(), height)));
    }
    static LinearLayout.LayoutParams widthWeight(float weight) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
    }
}
