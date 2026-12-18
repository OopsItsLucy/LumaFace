package dev.pico.facialprobe;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import static dev.pico.facialprobe.LumaUi.*;

/** Guided local enrollment. The sensor clock controls the hold, not the UI clock. */
public final class TuneActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LumaLanguage.wrap(base));
    }

    private LumaUi ui;
    private LocalMouth mouth;
    private PoseSession session;
    private TextView number, title, hint, phase, explanation, camera;
    private ProgressBar total, hold;
    private Button again, back, skip, quit, pause;
    private MouthMeter meter;
    private boolean frozen, finishedScreen;
    private String[] poses;
    private int shown = -1, phaseColor = 0;
    private long opened;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable tick =
            new Runnable() {
                public void run() {
                    refresh();
                    if (session != null && !finishedScreen) timer.postDelayed(this, 55);
                }
            };

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        mouth = LocalMouth.live;
        if (mouth == null) {
            Toast.makeText(this, getString(R.string.lf_start_first), Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        session = b != null && mouth.training != null ? mouth.training : mouth.startSetup();
        frozen = b != null && b.getBoolean("frozen", false);
        opened = System.nanoTime();
        ui = new LumaUi(this);
        poses = getResources().getStringArray(R.array.lf_poses);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        boolean wide = getResources().getConfiguration().screenWidthDp >= 760;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        ScrollView scroll = new ScrollView(this);
        root.addView(
                scroll,
                new FrameLayout.LayoutParams(
                        Math.min(getResources().getDisplayMetrics().widthPixels, ui.dp(1010)),
                        -1,
                        Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        LinearLayout shell = ui.col();
        ui.pad(shell, wide ? 26 : 14, wide ? 20 : 14);
        scroll.addView(shell);
        LinearLayout top = ui.row();
        shell.addView(top);
        LinearLayout caption = ui.col();
        top.addView(caption);
        ui.weight(caption, 1);
        ui.text(caption, getString(R.string.lf_fast), 24, TEXT, true);
        number = ui.text(caption, "", 14, SUB, false);
        quit = ui.btn(top, getString(R.string.lf_cancel), false, this::finish);
        ui.gap(shell, 15);
        total = bar(shell, 5, MINT);
        ui.gap(shell, 18);
        LinearLayout panel = wide ? ui.row() : ui.col();
        panel.setGravity(Gravity.TOP);
        shell.addView(panel);
        LinearLayout lead = ui.card();
        panel.addView(lead);
        if (wide) ui.weight(lead, 1.14f);
        phase = ui.text(lead, "", 19, VIOLET, true);
        ui.gap(lead, 12);
        title = ui.text(lead, "", wide ? 32 : 25, TEXT, true);
        if (wide) title.setMinLines(2);
        ui.gap(lead, 7);
        hint = ui.text(lead, "", 16, MUTED, false);
        hint.setMinLines(2);
        ui.gap(lead, 17);
        hold = bar(lead, 11, VIOLET);
        ui.gap(lead, 14);
        explanation = ui.text(lead, "", 14, SUB, false);
        explanation.setMinLines(2);
        ui.gap(lead, 12);
        LinearLayout controls = ui.row();
        lead.addView(controls);
        back = ui.btn(controls, getString(R.string.lf_back), false, session::back);
        ui.gap(controls, 8);
        again =
                ui.btn(
                        controls,
                        getString(R.string.lf_repeat),
                        false,
                        () -> {
                            frozen = false;
                            session.pause(false);
                            session.repeat();
                        });
        ui.weight(again, 1);
        ui.gap(controls, 8);
        pause =
                ui.btn(
                        controls,
                        getString(R.string.lf_pause),
                        false,
                        () -> {
                            frozen = !frozen;
                            session.pause(frozen);
                        });
        skip =
                ui.btn(
                        lead,
                        getString(R.string.lf_skip),
                        false,
                        () -> {
                            frozen = false;
                            session.pause(false);
                            session.skip();
                        });
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) skip.getLayoutParams();
        params.topMargin = ui.dp(10);
        skip.setLayoutParams(params);
        ui.gap(panel, 15);
        LinearLayout side = ui.card();
        panel.addView(side);
        if (wide) ui.weight(side, .86f);
        LinearLayout meta = ui.row();
        side.addView(meta);
        ui.weight(ui.text(meta, getString(R.string.lf_target), 12, SUB, true), 1);
        camera = ui.text(meta, "", 13, MINT, true);
        ui.gap(side, 12);
        meter = new MouthMeter(this);
        side.addView(meter, -1, ui.dp(200));
        ui.line(side);
        ui.text(side, getString(R.string.lf_perspective), 14, MUTED, false);
        setContentView(root);
    }

    private ProgressBar bar(LinearLayout parent, int h, int tone) {
        ProgressBar p = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        p.setMax(1000);
        p.setProgressTintList(ColorStateList.valueOf(tone));
        p.setProgressBackgroundTintList(ColorStateList.valueOf(STROKE));
        parent.addView(p, -1, ui.dp(h));
        return p;
    }

    /**
     * Update the countdown from the sensor-driven pose session. The colour communicates preparation
     * versus holding.
     */
    private void cue(String text, int color, float progress, String message) {
        set(phase, text);
        set(explanation, message);
        explanation.setTextColor(color == AMBER ? AMBER : MUTED);
        if (phaseColor != color) {
            phaseColor = color;
            phase.setTextColor(color);
            hold.setProgressTintList(ColorStateList.valueOf(color));
        }
        hold.setProgress(Math.round(progress * 1000));
    }

    private String error(PoseSession s) {
        switch (s.problem) {
            case TOO_FEW:
                return getString(R.string.lf_too_few);
            case DRIFT:
                return getString(R.string.lf_drift);
            case SIMILAR:
                return getString(R.string.lf_similar, poses[s.similar]);
            case UNSURE:
                return getString(R.string.lf_unsure);
            case UNCLEAR:
                return getString(R.string.lf_unclear);
            case SAVE_ERROR:
                return getString(R.string.lf_save_error);
            default:
                return "";
        }
    }

    /**
     * Show a target while calibrating. The dot and cheek bars here describe the requested pose,
     * never a measured prediction.
     */
    private void refresh() {
        PoseSession s = session;
        if (s == null) return;
        long now = System.nanoTime();
        int i = s.step;
        if (i < 0 || i >= FastProfile.STEPS) return;
        boolean optional = i >= FastProfile.REQUIRED;
        boolean done = s.complete, lost = mouth != LocalMouth.live || s.cancelled;
        boolean wait = s.seen == 0 || now - s.seen > 500_000_000L;
        boolean busy = s.saving || done || lost;
        boolean bad = s.problem != PoseSession.Problem.NONE;
        if (i != shown) {
            shown = i;
            set(title, poses[i]);
            set(
                    number,
                    getString(R.string.lf_pose_count, i + 1, FastProfile.STEPS)
                            + (optional ? "   ·   " + getString(R.string.lf_optional) : ""));
            set(
                    hint,
                    i == 0
                            ? getString(R.string.lf_hint_neutral)
                            : i == 1
                                    ? getString(R.string.lf_hint_open)
                                    : i == 2
                                            ? getString(R.string.lf_hint_smile)
                                            : i == 3
                                                    ? getString(R.string.lf_hint_kiss)
                                                    : i < 7
                                                            ? getString(R.string.lf_hint_cheek)
                                                            : i == 16
                                                                    ? getString(
                                                                            R.string.lf_hint_roll)
                                                                    : getString(
                                                                            R.string
                                                                                    .lf_hint_tongue));
            if (i == 6) set(hint, getString(R.string.lf_hint_both));
            meter.show(
                    new MouthMath.Result(
                            new MouthMath.Frame(), MouthMath.ALL, FastProfile.label(i)));
        }
        total.setProgress(done ? 1000 : i * 1000 / FastProfile.STEPS);
        set(camera, getString(R.string.lf_camera_hz, mouth.camera.hz(now)));
        skip.setVisibility(!busy && optional ? View.VISIBLE : View.GONE);
        back.setVisibility(busy ? View.GONE : View.VISIBLE);
        again.setVisibility(busy ? View.GONE : View.VISIBLE);
        pause.setVisibility(busy ? View.GONE : View.VISIBLE);
        ui.enable(back, i > 0 && !frozen && s.canBack());
        ui.enable(again, !wait || bad);
        set(pause, frozen ? getString(R.string.lf_resume) : getString(R.string.lf_pause));
        if (done) {
            set(number, getString(R.string.lf_saved));
            set(title, getString(R.string.lf_profile_ready));
            set(hint, getString(R.string.lf_try_preview));
            set(quit, getString(R.string.lf_done));
            ui.style(quit, true);
            cue(
                    getString(R.string.lf_calibration_done),
                    MINT,
                    1f,
                    getString(R.string.lf_active_profile));
            finishedScreen = true;
            timer.removeCallbacks(tick);
        } else if (lost) {
            set(quit, getString(R.string.lf_back));
            cue(getString(R.string.lf_stopped), AMBER, 0, getString(R.string.lf_restart_detail));
        } else if (s.saving)
            cue(getString(R.string.lf_saving), MINT, 1, getString(R.string.lf_validating));
        else if (bad) cue(getString(R.string.lf_retry), AMBER, 0, error(s));
        else if (frozen)
            cue(getString(R.string.lf_paused), VIOLET, 0, getString(R.string.lf_resume_note));
        else if (wait) {
            int failure = mouth.failure;
            String reason =
                    BridgeState.mode.mouthBlocked
                            ? getString(R.string.lf_enable_mouth)
                            : failure != 0
                                    ? getString(failure)
                                    : now - opened > 5_000_000_000L
                                            ? getString(R.string.lf_reboot)
                                            : getString(R.string.lf_wear_detail);
            cue(getString(R.string.lf_wait_cam), AMBER, 0, reason);
        } else if (s.recording)
            cue(getString(R.string.lf_hold), MINT, s.progress, getString(R.string.lf_still));
        else cue(getString(R.string.lf_prepare), VIOLET, s.progress, getString(R.string.lf_green));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (session != null) {
            session.pause(frozen);
            timer.removeCallbacks(tick);
            tick.run();
        }
    }

    @Override
    public void onPause() {
        timer.removeCallbacks(tick);
        if (session != null) session.pause(true);
        super.onPause();
    }

    @Override
    public void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putBoolean("frozen", frozen);
    }

    @Override
    public void onDestroy() {
        if (mouth != null && session != null && !isChangingConfigurations())
            mouth.endSetup(session);
        super.onDestroy();
    }
}
