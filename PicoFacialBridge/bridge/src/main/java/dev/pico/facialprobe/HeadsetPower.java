package dev.pico.facialprobe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.PowerManager;
import android.view.Display;
import java.util.function.Consumer;

/**
 * Owned by the foreground service. Activity focus would also change when the wearer opens
 * Virtual Desktop. Listen to the headset instead, ignoring mirrored and virtual displays.
 * All callbacks, including initial sampling, use the same main looper as service commands.
 */
final class HeadsetPower implements DisplayManager.DisplayListener, AutoCloseable {
    private final Context app;
    private final Handler main;
    private final PowerManager power;
    private final DisplayManager displays;
    private final Consumer<Boolean> change;
    private final Runnable settle = this::sample;
    private boolean closed, shutdown;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (closed) return;
            String action = intent.getAction();
            main.removeCallbacks(settle);
            if (Intent.ACTION_SHUTDOWN.equals(action)) {
                shutdown = true;
                change.accept(false);
            } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                // Don't wait for DisplayManager. An OFF queued immediately before ON still
                // closes the old session. A single recheck handles crossed system events.
                change.accept(false);
                if (ready()) main.postDelayed(settle, 200);
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                sample();
                if (!ready()) main.postDelayed(settle, 200);
            }
        }
    };

    HeadsetPower(Context context, Handler handler, Consumer<Boolean> callback) {
        app = context;
        main = handler;
        change = callback;
        power = app.getSystemService(PowerManager.class);
        displays = app.getSystemService(DisplayManager.class);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SHUTDOWN);
        if (Build.VERSION.SDK_INT >= 33)
            app.registerReceiver(receiver, filter, null, main, Context.RECEIVER_NOT_EXPORTED);
        else app.registerReceiver(receiver, filter, null, main);
        if (displays != null) displays.registerDisplayListener(this, main);
        sample();
    }

    private boolean ready() {
        if (closed || shutdown || !power.isInteractive()) return false;
        Display panel = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
        int state = panel == null ? Display.STATE_UNKNOWN : panel.getState();
        // Keep STATE_VR interactive. An unavailable display query falls back to PowerManager.
        return state != Display.STATE_OFF && state != Display.STATE_DOZE
                && state != Display.STATE_DOZE_SUSPEND && state != Display.STATE_ON_SUSPEND;
    }

    void sample() {
        if (!closed) change.accept(ready());
    }

    @Override public void onDisplayChanged(int id) {
        if (id == Display.DEFAULT_DISPLAY) sample();
    }
    @Override public void onDisplayAdded(int id) { onDisplayChanged(id); }
    @Override public void onDisplayRemoved(int id) {
        if (id == Display.DEFAULT_DISPLAY && !closed) change.accept(false);
    }

    @Override public void close() {
        closed = true;
        main.removeCallbacks(settle);
        app.unregisterReceiver(receiver);
        if (displays != null) displays.unregisterDisplayListener(this);
    }
}
