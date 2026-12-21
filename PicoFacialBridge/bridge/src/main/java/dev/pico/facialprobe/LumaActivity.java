package dev.pico.facialprobe;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;
import static dev.pico.facialprobe.LumaUi.*;

/**
 * Launcher and settings screen. Tracking lives in BridgeService so the PCVR streamer can take
 * foreground focus.
 */
public final class LumaActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LumaLanguage.wrap(base));
    }

    private static final String[] PERMISSIONS = {
        "com.picovr.permission.EYE_TRACKING", "com.picovr.permission.FACE_TRACKING"
    };
    private final Handler timer = new Handler(Looper.getMainLooper());
    private LumaUi ui;
    private SharedPreferences prefs;
    private ScrollView scroll;
    private LinearLayout shell;
    private Button start, profile, model, speed, permissions, options;
    private TextView heading, detail, ip, status, resultDetail, extStatus, modeNote, warning;
    private final TextView[] rates = new TextView[4];
    private MouthMeter meter;
    private StandbyPanel standby;
    private int badgeColor;
    private boolean stopStyle;
    private boolean settings, afterSetup, waiting, blocked;
    private int shownMode = -1;
    private static volatile PicoCompatibility compatibility;
    private TextView preflight;

    private void updatePreflight() {
        if (preflight == null || isFinishing() || isDestroyed()) return;
        PicoCompatibility result = compatibility;
        if (result == null) return;
        preflight.setText(
                result.result == 0
                        ? getString(R.string.lf_check)
                        : result.result > 0
                                ? getString(R.string.lf_compatible)
                                : getString(R.string.lf_mismatch));
        preflight.setTextColor(result.result < 0 ? AMBER : result.result > 0 ? MINT : VIOLET);
    }

    /**
     * Compute the advisory library hashes off the activity thread. The installer performs its own
     * checks as root.
     */
    private void checkFirmware() {
        PicoCompatibility result = compatibility;
        if (result == null) {
            toast(getString(R.string.lf_checking));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(result.title(this))
                .setMessage(result.detail(this))
                .setPositiveButton(getString(R.string.lf_close), null)
                .show();
    }

    private long launching;
    private final Runnable tick =
            new Runnable() {
                public void run() {
                    refresh();
                    // Only live meters need the short refresh interval.
                    timer.postDelayed(this, settings ? 750 : running() || waiting ? 85 : 400);
                }
            };

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new LumaUi(this);
        prefs = BridgePreferences.get(this);
        if (b != null) {
            settings = b.getBoolean("settings");
            afterSetup = b.getBoolean("afterSetup");
            blocked = b.getBoolean("blocked");
        }
        draw();
        if (compatibility == null)
            new Thread(
                            () -> {
                                compatibility = new PicoCompatibility();
                                runOnUiThread(this::updatePreflight);
                            },
                            "PicoET-Pruefung")
                    .start();
    }

    @Override
    public void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putBoolean("settings", settings);
        b.putBoolean("afterSetup", afterSetup);
        b.putBoolean("blocked", blocked);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (blocked
                && checkSelfPermission(PERMISSIONS[0]) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(PERMISSIONS[1]) == PackageManager.PERMISSION_GRANTED)
            blocked = false;
        timer.removeCallbacks(tick);
        shownMode = -1;
        tick.run();
    }

    @Override
    public void onPause() {
        timer.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (settings) {
            settings = false;
            draw();
        } else super.onBackPressed();
    }

    /**
     * Select the layout from the current panel width. PICO can resize a two-dimensional app while
     * it is open.
     */
    private void draw() {
        int width = getResources().getConfiguration().screenWidthDp;
        boolean wide = width >= 735;
        FrameLayout root = new FrameLayout(this);
        root.setBackground(
                new GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        new int[] {0xff16192e, BG, 0xff121929}));
        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(
                scroll,
                new FrameLayout.LayoutParams(
                        Math.min(ui.dp(width), ui.dp(1130)),
                        -1,
                        Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        shell = ui.col();
        ui.pad(shell, wide ? 26 : 15, wide ? 20 : 14);
        scroll.addView(shell);
        LinearLayout top = ui.row();
        shell.addView(top);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_luma);
        top.addView(mark, ui.dp(45), ui.dp(45));
        ui.gap(top, 12);
        LinearLayout brand = ui.col();
        top.addView(brand);
        ui.weight(brand, 1);
        ui.text(brand, "LumaFace", 25, TEXT, true);
        if (width >= 420) ui.text(brand, "PICO 4 Pro   •   VRCFaceTracking", 12, MUTED, false);
        if (width >= 735) {
            preflight = ui.btn(top, getString(R.string.lf_check), false, this::checkFirmware);
            ui.gap(top, 10);
            updatePreflight();
        }
        options =
                ui.btn(
                        top,
                        settings
                                ? getString(R.string.lf_back)
                                : (width < 395
                                        ? getString(R.string.lf_options)
                                        : getString(R.string.lf_settings)),
                        false,
                        () -> {
                            settings = !settings;
                            draw();
                        });
        if (width >= 515) {
            ui.gap(top, 10);
            ui.btn(top, getString(R.string.lf_help), false, this::help);
        }
        ui.gap(shell, 14);
        if (settings) buildSettings();
        else {
            LinearLayout panels = wide ? ui.row() : ui.col();
            panels.setGravity(Gravity.TOP);
            shell.addView(panels);
            LinearLayout left = ui.col(), right = ui.card();
            panels.addView(left);
            ui.gap(panels, 15);
            panels.addView(right);
            if (wide) {
                ui.weight(left, .88f);
                ui.weight(right, 1.12f);
            }
            buildLeft(left);
            buildMeters(right);
            ui.gap(shell, 13);
            standby = new StandbyPanel(ui, shell, wide);
            if (width < 735) {
                ui.gap(shell, 12);
                preflight = ui.btn(shell, getString(R.string.lf_check), false, this::checkFirmware);
                updatePreflight();
            }
            if (width < 515) {
                ui.gap(shell, 12);
                ui.btn(shell, getString(R.string.lf_setup_help), false, this::help);
            }
        }
        shownMode = -1;
        setContentView(root);
        refresh();
    }

    private void buildLeft(LinearLayout side) {
        LinearLayout top = ui.card();
        side.addView(top);
        LinearLayout title = ui.row();
        top.addView(title);
        TextView tag = ui.text(title, getString(R.string.lf_connection), 12, SUB, true);
        tag.setLetterSpacing(.08f);
        ui.weight(tag, 1);
        status = ui.text(title, "", 12, VIOLET, true);
        badgeColor = 0;
        stopStyle = false;
        ui.pad(status, 9, 3);
        ui.gap(top, 9);
        heading = ui.text(top, getString(R.string.lf_ready), 23, TEXT, true);
        ui.gap(top, 5);
        detail = ui.text(top, "", 14, MUTED, false);
        detail.setMinLines(2);
        ui.gap(top, 12);
        start =
                ui.btn(
                        top,
                        getString(R.string.lf_start),
                        true,
                        () -> {
                            if (canStop()) {
                                waiting = false;
                                launching = 0;
                                send(BridgeService.STOP);
                            } else start(false);
                        });
        permissions =
                ui.btn(
                        top,
                        getString(R.string.lf_permissions),
                        false,
                        () -> {
                            try {
                                startActivity(
                                        new Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.parse("package:" + getPackageName())));
                            } catch (RuntimeException e) {
                                toast(getString(R.string.lf_open_permissions));
                            }
                        });
        permissions.setVisibility(View.GONE);
        LinearLayout.LayoutParams perm = (LinearLayout.LayoutParams) permissions.getLayoutParams();
        perm.topMargin = ui.dp(9);
        permissions.setLayoutParams(perm);
        ui.gap(top, 10);
        ip = ui.text(top, "", 12, SUB, false);
        ui.gap(side, 14);
        LinearLayout lower = ui.card();
        side.addView(lower);
        ui.label(lower, getString(R.string.lf_extras));
        ui.gap(lower, 11);
        LinearLayout modes = ui.row();
        lower.addView(modes);
        model = ui.btn(modes, getString(R.string.lf_standard), false, () -> chooseModel(null));
        ui.weight(model, 1);
        ui.gap(modes, 9);
        speed =
                ui.btn(
                        modes,
                        getString(R.string.lf_fast),
                        false,
                        () -> {
                            if (!LocalMouth.hasProfile(this)) {
                                setup();
                                return;
                            }
                            prefs.edit().putInt(LocalMouth.MODE, LocalMouth.FAST).apply();
                            refresh();
                        });
        ui.weight(speed, 1.16f);
        ui.gap(lower, 10);
        modeNote = ui.text(lower, "", 14, MUTED, false);
        modeNote.setMinLines(2);
        ui.gap(lower, 12);
        profile = ui.btn(lower, getString(R.string.lf_enroll), false, this::setup);
    }

    private void buildMeters(LinearLayout c) {
        LinearLayout heading = ui.row();
        c.addView(heading);
        ui.weight(ui.text(heading, getString(R.string.lf_preview), 20, TEXT, true), 1);
        extStatus = ui.text(heading, "", 12, MINT, true);
        ui.gap(c, 14);
        LinearLayout metrics = ui.row();
        metrics.setBackground(ui.box(DEEP, 0, 14));
        c.addView(metrics);
        ui.pad(metrics, 4, 10);
        String[] channels = {
            getString(R.string.lf_eyes),
            getString(R.string.lf_mouth),
            getString(R.string.lf_camera),
            getString(R.string.lf_extra)
        };
        for (int i = 0; i < 4; i++) {
            LinearLayout slot = ui.col();
            metrics.addView(slot);
            ui.weight(slot, 1);
            ui.text(slot, channels[i], 12, MUTED, false).setGravity(Gravity.CENTER);
            ui.gap(slot, 2);
            rates[i] = ui.text(slot, "–", 19, i >= 2 ? VIOLET : MINT, true);
            rates[i].setGravity(Gravity.CENTER);
        }
        ui.gap(c, 12);
        meter = new MouthMeter(this);
        c.addView(meter, -1, ui.dp(202));
        ui.gap(c, 5);
        resultDetail = ui.text(c, "", 14, PINK, true);
        resultDetail.setGravity(Gravity.CENTER);
        ui.line(c);
        warning = ui.text(c, "", 13, MUTED, false);
        warning.setMinLines(2);
    }

    private int mode() {
        return prefs.getInt(LocalMouth.MODE, LocalMouth.MODEL);
    }

    private static boolean running() {
        return LocalMouth.live != null;
    }

    private static boolean canStop() {
        return BridgeState.power != BridgeState.Power.STOPPED;
    }

    private String address() {
        String ip = BridgeState.network.primaryIp;
        return ip == null || ip.isEmpty()
                ? getString(R.string.lf_auto_wifi)
                : ip + "   ·   UDP 9030";
    }

    /**
     * Read service snapshots for display. Rendering runs independently of the sensor cadence and
     * creates no predictions.
     */
    private void refresh() {
        LocalMouth m = LocalMouth.live;
        BridgeState.Power state = BridgeState.power;
        boolean sleeping = state == BridgeState.Power.SLEEPING;
        boolean stopping = state == BridgeState.Power.STOPPING;
        boolean waitingLan = state == BridgeState.Power.WAIT_NETWORK;
        if (sleeping || stopping) waiting = false;
        if (waiting && m != null && state == BridgeState.Power.TRACKING) {
            waiting = false;
            launching = 0;
            startActivity(new Intent(this, TuneActivity.class));
            return;
        }
        if (settings || start == null) return;
        long now = System.nanoTime();
        boolean active = m != null && state == BridgeState.Power.TRACKING;
        boolean requested = canStop();
        if (requested) launching = 0;
        boolean opening = !active && !waitingLan && !sleeping && !stopping
                && (requested || launching > now);
        if (!requested && !opening) waiting = false;
        boolean failed = !requested && BridgeState.status == R.string.status_error;
        boolean connected = active && BridgeState.outputs.subscribed;
        String t =
                active
                        ? (connected
                                ? getString(R.string.lf_connected)
                                : getString(R.string.lf_searching))
                        : getString(R.string.lf_ready);
        String desc = getString(R.string.lf_ready_detail);
        if (stopping) {
            t = getString(R.string.lf_stopping);
            desc = "";
        } else if (sleeping) {
            t = getString(R.string.lf_sleeping);
            desc = getString(R.string.lf_sleep_detail);
        } else if (waitingLan) {
            t = getString(R.string.lf_network_wait);
            desc = getString(R.string.lf_network_detail);
        } else if (opening) {
            t = getString(state == BridgeState.Power.WAKING ? R.string.lf_waking : R.string.lf_starting);
            desc = getString(R.string.lf_preparing);
        } else if (blocked) {
            t = getString(R.string.lf_missing_permission);
            desc = getString(R.string.lf_grant);
        } else if (failed) {
            t = getString(R.string.lf_failed);
            int d = BridgeState.detail;
            if (d == R.string.detail_port_in_use) desc = getString(R.string.lf_port_busy);
            else if (d == R.string.detail_no_network) desc = getString(R.string.lf_no_wifi);
            else if (d == R.string.detail_unsupported) desc = getString(R.string.lf_no_service);
            else desc = getString(R.string.lf_issue);
        } else if (active) {
            desc =
                    connected
                            ? getString(R.string.lf_background)
                            : getString(R.string.lf_select_vrcft);
            if (BridgeState.detail == R.string.detail_retry_tracking
                    || BridgeState.detail == R.string.detail_waiting) {
                t = getString(R.string.lf_wait_sensor);
                desc = getString(R.string.lf_wear);
            } else if (BridgeState.status == R.string.status_error) {
                t = getString(R.string.lf_wait_sensor);
                desc = getString(BridgeState.detail == R.string.detail_unsupported
                        ? R.string.lf_no_service : R.string.detail_retry);
            } else if (BridgeState.status == R.string.status_paused) {
                t = getString(R.string.status_paused);
                desc = getString(BridgeState.detail);
            } else if (BridgeState.mode.mouthBlocked) {
                desc = getString(R.string.lf_blocked);
            } else if (BridgeState.detail == R.string.detail_discovery) {
                t = getString(R.string.lf_wait_pc);
                desc = getString(R.string.lf_standby);
            } else if (connected && (BridgeState.outputs.effectiveMask & 2) == 0) {
                desc = getString(R.string.lf_unsubscribed);
            } else if (BridgeState.avatarSendFailing) {
                desc = getString(R.string.lf_unstable);
            }
        }
        set(heading, t);
        set(detail, desc);
        set(
                start,
                requested
                        ? getString(stopping ? R.string.lf_stopping : R.string.lf_stop)
                        : opening
                                ? getString(R.string.lf_launching)
                                : getString(R.string.lf_start));
        if (requested != stopStyle) {
            stopStyle = requested;
            if (stopStyle) ui.stopStyle(start);
            else ui.style(start, true);
        }
        ui.enable(start, !stopping && (!opening || requested));
        ui.enable(profile, !waitingLan && !sleeping && !stopping && !opening);
        standby.update();
        permissions.setVisibility(blocked ? View.VISIBLE : View.GONE);
        set(
                status,
                active
                        ? (BridgeState.mode.enhance
                                ? getString(R.string.lf_enhanced)
                                : getString(R.string.lf_native))
                        : getString(sleeping ? R.string.lf_paused_auto
                                : waitingLan || opening ? R.string.lf_waiting : R.string.lf_idle));
        int tone = failed || blocked || waitingLan || BridgeState.avatarSendFailing
                || (active && BridgeState.status == R.string.status_error)
                ? AMBER : active ? (connected ? MINT : VIOLET) : SUB;
        if (tone != badgeColor) {
            badgeColor = tone;
            status.setBackground(ui.box((tone & 0x00ffffff) | 0x18000000, 0, 12));
            status.setTextColor(tone);
        }
        set(
                ip,
                BridgePreferences.usbOnly(prefs)
                        ? "USB   ·   TCP 19030"
                        : connected ? "PC   " + BridgeState.client
                        : waitingLan || !active ? getString(R.string.lf_auto_wifi) : address());
        int md = mode();
        if (shownMode != md) {
            shownMode = md;
            ui.modeStyle(model, md == LocalMouth.MODEL);
            ui.modeStyle(speed, md == LocalMouth.FAST);
            boolean exists = LocalMouth.hasProfile(this);
            set(profile, exists ? getString(R.string.lf_reenroll) : getString(R.string.lf_enroll));
            set(
                    modeNote,
                    md == LocalMouth.MODEL
                            ? getString(R.string.lf_model_note)
                            : md == LocalMouth.FAST
                                    ? getString(R.string.lf_fast_note)
                                    : getString(R.string.lf_native_note));
        }
        int a = active ? m.eyeHz.hz(now) : 0, b = active ? m.faceHz.hz(now) : 0;
        int k = active ? m.camera.hz(now) : 0, r = active ? m.computed.hz(now) : 0;
        int[] counts = {a, b, k, r};
        for (int i = 0; i < 4; i++) set(rates[i], active ? counts[i] + " Hz" : "–");
        MouthMath.Result v = active ? m.latest : null;
        if (v != null && (now - v.copy >= MouthMath.MAX_NS || v.valid == 0)) v = null;
        meter.show(v);
        set(extStatus, getString(!active ? R.string.lf_idle
                : v == null ? R.string.lf_waiting : R.string.lf_active));
        extStatus.setTextColor(v == null ? SUB : MINT);
        set(
                resultDetail,
                v == null
                        ? getString(R.string.lf_tongue_wait)
                        : getString(R.string.lf_tongue_value)
                                + "   "
                                + Math.round(v.values[0] * 100)
                                + " %      ·      "
                                + getString(R.string.lf_roll_value)
                                + "   "
                                + ((v.valid & 512) == 0
                                        ? "–"
                                        : Math.round(v.values[9] * 100) + " %"));
        String note = getString(R.string.lf_guide_note);
        boolean alert = false;
        if (active) {
            // Snapshot each optional status once. A worker can clear it between UI frames.
            final int cameraError = m.failure, inferenceError = m.modelError;
            PoseSession session = m.training;
            if (md == LocalMouth.BASE) note = getString(R.string.lf_choose_mode);
            else if (session != null && !session.complete) note = getString(R.string.lf_hold_help);
            else if (inferenceError != 0) {
                note = getString(inferenceError);
                alert = true;
            } else if (cameraError != 0) {
                note = getString(cameraError);
                alert = true;
            } else if (BridgeState.detail == R.string.detail_discovery
                    || !prefs.getBoolean(BridgePreferences.FACE, true)
                    || (connected && (BridgeState.outputs.effectiveMask & 2) == 0))
                note = getString(R.string.lf_paused_camera);
            else if (!m.connected && now - m.openTime > 5_000_000_000L) {
                note = getString(R.string.lf_missing_camera);
                alert = true;
            } else if (k == 0) note = getString(R.string.lf_waiting_camera);
            else if (v != null)
                note =
                        String.format(
                                getResources().getConfiguration().getLocales().get(0),
                                getString(R.string.lf_timing),
                                m.costMs,
                                m.delivered.hz(now));
        }
        set(warning, note);
        warning.setTextColor(alert ? AMBER : MUTED);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private void send(String action) {
        startForegroundService(new Intent(this, BridgeService.class).setAction(action));
    }

    /** The wearer can enroll without loading the optional pretrained model. */
    private void setup() {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.lf_fast_intro))
                .setMessage(getString(R.string.lf_consent_profile))
                .setPositiveButton(
                        getString(R.string.lf_calibrate),
                        (d, w) -> {
                            if (!prefs.getBoolean(BridgePreferences.FACE, true))
                                prefs.edit().putBoolean(BridgePreferences.FACE, true).apply();
                            if (running()) startActivity(new Intent(this, TuneActivity.class));
                            else start(true);
                        })
                .setNegativeButton(getString(R.string.lf_cancel), null)
                .show();
    }

    /** Request both system permissions before asking the foreground service for tracking. */
    private void start(boolean setup) {
        if (!setup && mode() == LocalMouth.MODEL && !prefs.getBoolean(LocalMouth.CONSENT, false)) {
            chooseModel(() -> start(false));
            return;
        }
        afterSetup = setup;
        for (String perm : PERMISSIONS)
            if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(PERMISSIONS, 51);
                return;
            }
        begin();
    }

    private void begin() {
        blocked = false;
        waiting = afterSetup;
        afterSetup = false;
        launching = System.nanoTime() + 3_000_000_000L;
        send(BridgeService.START);
        refresh();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] grants) {
        super.onRequestPermissionsResult(code, p, grants);
        if (code != 51) return;
        for (String name : PERMISSIONS)
            if (checkSelfPermission(name) != PackageManager.PERMISSION_GRANTED) {
                blocked = true;
                afterSetup = false;
                refresh();
                return;
            }
        begin();
    }

    /**
     * Keep the model terms available offline. Persist consent only on the explicit acceptance
     * action.
     */
    private void chooseModel(Runnable after) {
        if (prefs.getBoolean(LocalMouth.CONSENT, false)) {
            prefs.edit().putInt(LocalMouth.MODE, LocalMouth.MODEL).apply();
            if (after != null) after.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.lf_license_title))
                .setMessage(getString(R.string.lf_consent_model))
                .setPositiveButton(
                        getString(R.string.lf_accept),
                        (d, w) -> {
                            prefs.edit()
                                    .putBoolean(LocalMouth.CONSENT, true)
                                    .putInt(LocalMouth.MODE, LocalMouth.MODEL)
                                    .apply();
                            if (after != null) after.run();
                        })
                .setNeutralButton(
                        getString(R.string.lf_read_license),
                        (d, w) -> readLicense(() -> chooseModel(after)))
                .setNegativeButton(
                        getString(R.string.lf_native_only),
                        (d, w) -> {
                            prefs.edit().putInt(LocalMouth.MODE, LocalMouth.BASE).apply();
                            if (after != null) after.run();
                        })
                .show();
    }

    private void readLicense(Runnable back) {
        StringBuilder text = new StringBuilder();
        try (BufferedReader in =
                new BufferedReader(
                        new InputStreamReader(getAssets().open("LICENSE-DINOV3.md"), "UTF-8"))) {
            String line;
            while ((line = in.readLine()) != null) text.append(line).append('\n');
        } catch (IOException e) {
            toast(getString(R.string.lf_missing_license));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("DINOv3 License")
                .setMessage(text)
                .setPositiveButton(
                        getString(R.string.lf_back),
                        (d, w) -> {
                            if (back != null) back.run();
                        })
                .show();
    }

    private void help() {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.lf_get_started))
                .setMessage(getString(R.string.lf_instructions))
                .setPositiveButton(getString(R.string.lf_ok), null)
                .show();
    }

    private void toggle(LinearLayout card, String name, String key, boolean fallback, int bit) {
        LinearLayout row = ui.row();
        card.addView(row);
        row.setMinimumHeight(ui.dp(49));
        ui.weight(ui.text(row, name, 16, TEXT, false), 1);
        ui.gap(row, 10);
        Switch sw = new Switch(this);
        sw.setContentDescription(name);
        sw.setClickable(false);
        sw.setFocusable(false);
        sw.setChecked(
                bit == 0 ? prefs.getBoolean(key, fallback) : (prefs.getInt(key, 0) & bit) != 0);
        row.addView(sw);
        row.setOnClickListener(
                v -> {
                    boolean on = !sw.isChecked();
                    sw.setChecked(on);
                    if (bit == 0) prefs.edit().putBoolean(key, on).apply();
                    else {
                        int x = prefs.getInt(key, 0);
                        prefs.edit().putInt(key, on ? x | bit : x & ~bit).apply();
                    }
                });
        row.setFocusable(true);
        android.util.TypedValue val = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, val, true);
        if (val.resourceId != 0) row.setBackgroundResource(val.resourceId);
    }

    private void slider(
            LinearLayout card,
            String name,
            String key,
            int from,
            int to,
            int step,
            int normal,
            String unit) {
        LinearLayout row = ui.row();
        card.addView(row);
        int start = Math.max(from, Math.min(to, prefs.getInt(key, normal)));
        ui.weight(ui.text(row, name, 16, TEXT, false), 1);
        TextView value = ui.text(row, start + unit, 16, MINT, true);
        SeekBar slider = new SeekBar(this);
        slider.setContentDescription(name);
        slider.setMax((to - from) / step);
        slider.setProgress((start - from) / step);
        card.addView(slider, -1, ui.dp(46));
        slider.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar s, int progress, boolean user) {
                        int n = from + step * progress;
                        set(value, n + unit);
                        if (user) prefs.edit().putInt(key, n).apply();
                    }

                    public void onStartTrackingTouch(SeekBar s) {}

                    public void onStopTrackingTouch(SeekBar s) {}
                });
    }

    /**
     * Recreate this activity under the new resource locale without changing the headset language.
     */
    private void language() {
        String[] labels = {getString(R.string.lf_system), "English", "Deutsch", "简体中文"};
        new AlertDialog.Builder(this)
                .setTitle(R.string.lf_language)
                .setSingleChoiceItems(
                        labels,
                        LumaLanguage.index(this),
                        (dialog, which) -> {
                            dialog.dismiss();
                            // A manual language override in diagnostics lasts until the next
                            // language change here. "System" follows subsequent OS changes.
                            prefs.edit()
                                    .putString(LumaLanguage.KEY, LumaLanguage.LANGUAGES[which])
                                    .remove(BridgePreferences.LANGUAGE)
                                    .apply();
                            recreate();
                        })
                .setNegativeButton(R.string.lf_cancel, null)
                .show();
    }

    private void buildSettings() {
        boolean wide = getResources().getConfiguration().screenWidthDp >= 735;
        LinearLayout panels = wide ? ui.row() : ui.col();
        panels.setGravity(Gravity.TOP);
        shell.addView(panels);
        LinearLayout left = ui.card(), right = ui.card();
        panels.addView(left);
        ui.gap(panels, 15);
        panels.addView(right);
        if (wide) {
            ui.weight(left, 1);
            ui.weight(right, 1);
        }
        ui.btn(left, getString(R.string.lf_language_button), false, this::language);
        ui.gap(left, 16);
        ui.label(left, getString(R.string.lf_transmission));
        ui.gap(left, 7);
        toggle(left, getString(R.string.lf_eyes), BridgePreferences.EYE, true, 0);
        toggle(left, getString(R.string.lf_face_and_tongue), BridgePreferences.FACE, true, 0);
        toggle(left, getString(R.string.lf_usb_only), BridgePreferences.USB_ONLY, false, 0);
        ui.text(left, getString(R.string.lf_usb_note), 13, MUTED, false);
        ui.line(left);
        ui.label(left, getString(R.string.lf_profile_model));
        ui.gap(left, 11);
        ui.btn(
                left,
                getString(R.string.lf_native_button),
                mode() == LocalMouth.BASE,
                () -> {
                    prefs.edit().putInt(LocalMouth.MODE, LocalMouth.BASE).apply();
                    settings = false;
                    draw();
                });
        ui.gap(left, 9);
        Button erase =
                ui.btn(
                        left,
                        getString(R.string.lf_erase),
                        false,
                        () ->
                                new AlertDialog.Builder(this)
                                        .setTitle(getString(R.string.lf_erase_title))
                                        .setMessage(getString(R.string.lf_erase_detail))
                                        .setNegativeButton(getString(R.string.lf_cancel), null)
                                        .setPositiveButton(
                                                getString(R.string.lf_delete),
                                                (d, w) -> {
                                                    LocalMouth m = LocalMouth.live;
                                                    if (m != null) m.erase();
                                                    else {
                                                        LocalMouth.storage(this).delete();
                                                        prefs.edit()
                                                                .putInt(
                                                                        LocalMouth.MODE,
                                                                        prefs.getBoolean(
                                                                                        LocalMouth
                                                                                                .CONSENT,
                                                                                        false)
                                                                                ? LocalMouth.MODEL
                                                                                : LocalMouth.BASE)
                                                                .apply();
                                                    }
                                                    toast(getString(R.string.lf_erased));
                                                    draw();
                                                })
                                        .show());
        ui.enable(erase, LocalMouth.hasProfile(this));
        ui.gap(left, 10);
        ui.btn(left, getString(R.string.lf_model_license), false, () -> readLicense(null));
        ui.gap(left, 14);
        ui.text(left, getString(R.string.lf_credit), 12, SUB, false);
        ui.label(right, getString(R.string.lf_movements));
        toggle(right, getString(R.string.lf_pico_length), LocalMouth.PICO_LENGTH, true, 0);
        ui.text(right, getString(R.string.lf_pico_length_note), 13, MUTED, false);
        ui.line(right);
        slider(right, getString(R.string.lf_gain), LocalMouth.GAIN, 60, 200, 5, 110, " %");
        slider(right, getString(R.string.lf_smoothing), LocalMouth.SMOOTH, 0, 80, 5, 25, " ms");
        ui.text(right, getString(R.string.lf_filter_note), 13, MUTED, false);
        ui.gap(right, 9);
        toggle(right, getString(R.string.lf_flip_x), LocalMouth.FLIP, false, 1);
        toggle(right, getString(R.string.lf_flip_y), LocalMouth.FLIP, false, 2);
        toggle(right, getString(R.string.lf_flip_cheeks), LocalMouth.FLIP, false, 4);
        ui.gap(right, 8);
        ui.btn(
                right,
                getString(R.string.lf_reset),
                false,
                () -> {
                    prefs.edit()
                            .remove(LocalMouth.FLIP)
                            .remove(LocalMouth.GAIN)
                            .remove(LocalMouth.SMOOTH)
                            .remove(LocalMouth.PICO_LENGTH)
                            .apply();
                    draw();
                });
        ui.line(right);
        ui.btn(
                right,
                getString(R.string.lf_diagnostics),
                false,
                () -> startActivity(new Intent(this, BridgeActivity.class)));
        if (!wide) {
            ui.gap(right, 9);
            preflight = ui.btn(right, getString(R.string.lf_check), false, this::checkFirmware);
            updatePreflight();
            ui.gap(right, 9);
            ui.btn(right, getString(R.string.lf_setup_help), false, this::help);
            // The header can be a full screen above the diagnostics shortcut.
            ui.gap(right, 9);
            ui.btn(right, getString(R.string.lf_back), false, this::onBackPressed);
        }
    }
}
