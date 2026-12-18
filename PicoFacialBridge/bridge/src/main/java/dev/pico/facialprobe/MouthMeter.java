package dev.pico.facialprobe;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import static dev.pico.facialprobe.LumaUi.*;

/** The display uses the exact post-filter weights sent to VRCFT, in the wearer's coordinates. */
final class MouthMeter extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float d;
    private final String lf_left, lf_right, lf_up, lf_down;
    private MouthMath.Result current;

    MouthMeter(Context context) {
        super(context);
        lf_left = context.getString(R.string.lf_left);
        lf_right = context.getString(R.string.lf_right);
        lf_up = context.getString(R.string.lf_up);
        lf_down = context.getString(R.string.lf_down);
        d = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    /**
     * Redraw only when a new result or target arrives. A null result returns both bars and the dot
     * to rest.
     */
    void show(MouthMath.Result r) {
        if (r == current) return;
        current = r;
        invalidate();
    }

    private void label(Canvas c, String text, float x, float y, float size, int color) {
        p.setColor(color);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(size);
        p.setTypeface(BOLD);
        p.setStyle(Paint.Style.FILL);
        c.drawText(text, x, y - (p.descent() + p.ascent()) / 2, p);
    }

    private void stroke(int color, float w) {
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    private void fill(int color) {
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
    }

    private void cheek(
            Canvas c, float x, float mid, float r, boolean left, float v, boolean active) {
        int tone = left ? MINT : VIOLET;
        float w = 16, y0 = mid - r * .78f, y1 = mid + r * .78f;
        label(c, left ? lf_left : lf_right, x, y0 - 20, 13, MUTED);
        rect.set(x - w, y0, x + w, y1);
        fill(0xff303751);
        c.drawRoundRect(rect, 11, 11, p);
        if (active && v > 0) {
            fill(tone);
            rect.top = y1 - Math.max(4, (y1 - y0) * v);
            c.drawRoundRect(rect, 10, 10, p);
        }
        stroke(DEEP, 1.3f);
        for (int i = 1; i < 5; i++) {
            float y = y0 + (y1 - y0) * i / 5f;
            c.drawLine(x - w, y, x + w, y, p);
        }
        label(c, active ? Math.round(v * 100) + " %" : "–", x, y1 + 23, 15, tone);
    }

    private static float value(float[] x, int index) {
        return x == null ? 0 : x[index];
    }

    @Override
    public void onDraw(Canvas c) {
        super.onDraw(c);
        c.save();
        c.scale(d, d);
        float w = getWidth() / d, h = getHeight() / d;
        float x = w * .5f, y = h * .49f;
        float r = Math.min((h - 58) * .5f, w * .225f);
        MouthMath.Result sample = current;
        float[] v = sample == null || sample.valid == 0 ? null : sample.values;
        cheek(c, w * .118f, y, r, true, value(v, 5), v != null);
        cheek(c, w * .882f, y, r, false, value(v, 6), v != null);
        fill(0xff202740);
        c.drawCircle(x, y, r, p);
        stroke(0xff404969, 1.1f);
        c.drawCircle(x, y, r, p);
        stroke(0xff3a435f, 1);
        c.drawCircle(x, y, r * .54f, p);
        c.drawLine(x - r, y, x + r, y, p);
        c.drawLine(x, y - r, x, y + r, p);
        for (int i = 0; i < 32; ++i) {
            double a = 2 * Math.PI * i / 32;
            float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
            float start = r - (i % 4 == 0 ? 8 : 3);
            stroke(i % 4 == 0 ? SUB : 0xff4a5673, 1.3f);
            c.drawLine(x + start * dx, y + start * dy, x + r * dx, y + r * dy, p);
        }
        float tx = value(v, 2) - value(v, 1), ty = value(v, 4) - value(v, 3);
        float scale = (r - 9) / (float) Math.max(1, Math.hypot(tx, ty));
        float dx = x + scale * tx, dy = y + scale * ty;
        boolean out = v != null && v[0] > .04f;
        if (out) {
            stroke(PINK, 2);
            c.drawLine(x, y, dx, dy, p);
        }
        fill(out ? 0x44ff9fc9 : 0x225d6e9a);
        c.drawCircle(dx, dy, 13 + value(v, 0) * 5, p);
        fill(out ? PINK : 0xff788bae);
        c.drawCircle(dx, dy, 5 + value(v, 0) * 4, p);
        label(c, lf_up, x, y - r - 15, 12, SUB);
        label(c, lf_down, x, y + r + 16, 12, SUB);
        c.restore();
    }
}
