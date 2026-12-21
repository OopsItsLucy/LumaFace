package dev.pico.facialprobe;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** High contrast, large hit targets, visible ray hover. */
final class LumaUi {
    static final int BG = 0xff0f1220,
            PANEL = 0xff191e30,
            DEEP = 0xff121628,
            STROKE = 0xff2e354e,
            TINT = 0xff27324b,
            TEXT = 0xfff3f5ff,
            MUTED = 0xffadb8d1,
            SUB = 0xff96a6c5,
            VIOLET = 0xffc4afff,
            MINT = 0xff66e2ce,
            PINK = 0xffff9fc9,
            AMBER = 0xffffc278;
    static final Typeface BOLD = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    final Activity ctx;

    LumaUi(Activity c) {
        ctx = c;
        c.getWindow().setStatusBarColor(BG);
        c.getWindow().setNavigationBarColor(BG);
    }

    int dp(float d) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * d);
    }

    GradientDrawable box(int bg, int line, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(r));
        if (line != 0) g.setStroke(dp(.85f), line);
        return g;
    }

    void pad(View v, int x, int y) {
        v.setPadding(dp(x), dp(y), dp(x), dp(y));
    }

    LinearLayout group(int orientation) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(orientation);
        if (orientation == LinearLayout.HORIZONTAL) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout col() {
        return group(LinearLayout.VERTICAL);
    }

    LinearLayout row() {
        return group(LinearLayout.HORIZONTAL);
    }

    LinearLayout card() {
        LinearLayout c = col();
        pad(c, 19, 17);
        c.setBackground(box(PANEL, STROKE, 21));
        return c;
    }

    TextView text(LinearLayout l, String value, float sz, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(value);
        t.setTextColor(color);
        t.setTextSize(sz);
        t.setTypeface(bold ? BOLD : Typeface.SANS_SERIF);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(2), 1);
        t.setFontFeatureSettings("tnum");
        t.setGravity(Gravity.CENTER_VERTICAL);
        l.addView(
                t,
                new LinearLayout.LayoutParams(
                        l.getOrientation() == LinearLayout.HORIZONTAL ? -2 : -1, -2));
        return t;
    }

    void gap(LinearLayout p, int gap) {
        boolean h = p.getOrientation() == LinearLayout.HORIZONTAL;
        p.addView(new View(ctx), new LinearLayout.LayoutParams(h ? dp(gap) : 1, h ? 1 : dp(gap)));
    }

    void weight(View v, float weight) {
        v.setLayoutParams(new LinearLayout.LayoutParams(0, -2, weight));
    }

    void label(LinearLayout c, String title) {
        TextView t = text(c, title, 12, SUB, true);
        t.setLetterSpacing(.08f);
    }

    Button btn(LinearLayout p, String caption, boolean high, Runnable action) {
        Button b = new Button(ctx);
        b.setText(caption);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setStateListAnimator(null);
        b.setBackgroundTintList(null);
        b.setTypeface(BOLD);
        b.setOnClickListener(v -> action.run());
        b.setElevation(0);
        b.setIncludeFontPadding(false);
        b.setGravity(Gravity.CENTER);
        pad(b, 14, 10);
        p.addView(
                b,
                new LinearLayout.LayoutParams(
                        p.getOrientation() == LinearLayout.HORIZONTAL ? -2 : -1, -2));
        style(b, high);
        return b;
    }

    void style(Button b, boolean high) {
        int base = high ? MINT : TINT;
        StateListDrawable s = new StateListDrawable();
        Drawable focus = box(high ? 0xff98f2df : 0xff384366, high ? TEXT : VIOLET, 14);
        s.addState(
                new int[] {android.R.attr.state_pressed},
                box(high ? 0xff46b9ac : 0xff424369, VIOLET, 14));
        s.addState(new int[] {android.R.attr.state_hovered}, focus);
        s.addState(
                new int[] {android.R.attr.state_focused},
                box(high ? 0xff91f6e2 : 0xff394468, VIOLET, 14));
        s.addState(new int[0], box(base, high ? MINT : 0xff37425e, 14));
        b.setBackground(
                new RippleDrawable(ColorStateList.valueOf(0x33ffffff), s, box(TEXT, 0, 14)));
        b.setTextColor(high ? 0xff0b2728 : TEXT);
    }

    // Reserve mint fill for Start. Selected profiles and Stop use distinct contrast
    // and labels so they remain recognizable with a controller hovering over them.
    void modeStyle(Button button, boolean selected) {
        button.setSelected(selected);
        if (selected) accent(button, VIOLET, 0xff322c4f);
        else style(button, false);
    }

    void stopStyle(Button button) {
        accent(button, PINK, 0xff392638);
    }

    private void accent(Button button, int color, int base) {
        StateListDrawable states = new StateListDrawable();
        Drawable focus = box(0xff443a58, TEXT, 14);
        states.addState(new int[] {android.R.attr.state_hovered}, focus);
        states.addState(new int[] {android.R.attr.state_focused}, box(0xff443a58, TEXT, 14));
        states.addState(new int[0], box(base, color, 14));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                states, box(TEXT, 0, 14)));
        button.setTextColor(color);
    }

    void enable(Button b, boolean on) {
        b.setEnabled(on);
        b.setAlpha(on ? 1f : .42f);
    }

    void line(LinearLayout l) {
        gap(l, 13);
        View v = new View(ctx);
        v.setBackgroundColor(STROKE);
        l.addView(v, -1, dp(.8f));
        gap(l, 13);
    }

    static void set(TextView t, String s) {
        if (!t.getText().toString().equals(s)) t.setText(s);
    }
}
