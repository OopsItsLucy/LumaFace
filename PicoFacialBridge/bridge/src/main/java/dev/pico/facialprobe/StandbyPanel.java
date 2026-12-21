package dev.pico.facialprobe;

import static dev.pico.facialprobe.LumaUi.*;

import android.app.AlertDialog;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Last complete sleep/wake cycle, kept only in RAM. The icon is decorative.
 * No timer, storage or power listener is needed while the screen is off. */
final class StandbyPanel {
    private final LumaUi ui;
    private final TextView message;
    private final TextView pc;
    private long shownSleep = Long.MIN_VALUE, shownWake;
    private String summary;

    StandbyPanel(LumaUi ui, LinearLayout parent, boolean wide) {
        this.ui = ui;
        LinearLayout row = ui.row();
        row.setBackground(ui.box(PANEL, STROKE, 18));
        ui.pad(row, wide ? 17 : 12, 10);
        parent.addView(row);
        ImageView icon = new ImageView(ui.ctx);
        icon.setImageResource(R.drawable.ic_sleep);
        row.addView(icon, ui.dp(36), ui.dp(36));
        ui.gap(row, 12);
        LinearLayout copy = ui.col();
        row.addView(copy);
        ui.weight(copy, 1);
        ui.text(copy, ui.ctx.getString(R.string.lf_sleep_title), 15, TEXT, true);
        ui.gap(copy, 3);
        message = ui.text(copy, "", 13, MUTED, false);
        if (wide) {
            ui.gap(row, 12);
            pc = ui.text(row, "", 13, SUB, true);
            pc.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            pc.setMaxWidth(ui.dp(189));
        } else pc = null;
        ui.gap(row, 10);
        ui.btn(row, ui.ctx.getString(R.string.lf_details), false, this::details);
    }

    private String pcRates() {
        if (!BridgeState.outputs.subscribed) return ui.ctx.getString(R.string.lf_pc_off);
        double[] hz = BridgeState.rates.hz(SystemClock.elapsedRealtimeNanos());
        int mask = BridgeState.outputs.effectiveMask;
        String eyes = (mask & 1) == 0 ? "–" : Long.toString(Math.round(hz[0]));
        String face = (mask & 2) == 0 ? "–" : Long.toString(Math.round(hz[1]));
        return ui.ctx.getString(R.string.lf_pc_rates) + "\n"
                + ui.ctx.getString(R.string.lf_eyes) + " " + eyes + "  ·  "
                + ui.ctx.getString(R.string.lf_mouth) + " " + face + " Hz";
    }

    void update() {
        long sleep = BridgeState.lastSleepMs;
        long wake = BridgeState.lastWakeMs;
        if (sleep != shownSleep || wake != shownWake) {
            shownSleep = sleep;
            shownWake = wake;
            summary = sleep < 0 ? ui.ctx.getString(R.string.lf_sleep_hint)
                    : ui.ctx.getString(R.string.lf_sleep_measured, sleep)
                    + (wake < 0 ? "" : "   ·   " + ui.ctx.getString(R.string.lf_wake_measured, wake));
            set(message, summary);
        }
        if (pc != null) {
            set(pc, pcRates());
            pc.setTextColor(BridgeState.outputs.subscribed ? MINT : SUB);
        }
    }

    private void details() {
        update();
        String body = ui.ctx.getString(R.string.lf_sleep_sheet);
        if (shownSleep >= 0)
            body += "\n\n" + summary + "\n" + ui.ctx.getString(R.string.lf_sleep_explain);
        new AlertDialog.Builder(ui.ctx)
                .setTitle(R.string.lf_sleep_title)
                .setMessage(body + "\n\n" + pcRates())
                .setPositiveButton(R.string.lf_close, null)
                .show();
    }
}
