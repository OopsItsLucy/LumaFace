package dev.pico.facialprobe;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The user's Start/Stop choice survives a display pause. Only the service main thread
 * changes that choice or admits a worker. Cancellation stays set until the old worker
 * has released every sensor, camera and transport resource, even on a very short nap.
 */
final class TrackingGate {
    enum Next { START, DRAIN, KEEP, PARK, STOP, ERROR, NONE }

    private boolean wanted, working, destroyed;
    private boolean awake = true;
    final AtomicBoolean cancelled = new AtomicBoolean();
    private final Semaphore networkChanged = new Semaphore(0);

    boolean requested() { return wanted; }
    boolean asleep() { return !awake; }
    boolean busy() { return working; }

    Next request(boolean enable, boolean restart) {
        if (destroyed) return Next.NONE;
        wanted = enable;
        if (working && (restart || !wanted)) cancel();
        return decide();
    }

    Next screen(boolean interactive) {
        if (destroyed || awake == interactive) return Next.NONE;
        awake = interactive;
        if (!wanted) return Next.NONE;
        if (working && !awake) cancel();
        return decide();
    }

    Next finished(boolean failed) {
        if (destroyed || !working) return Next.NONE;
        working = false;
        // A failure racing a screen-off or a requested restart belongs to the old worker.
        if (failed && !cancelled.get()) {
            wanted = false;
            return Next.ERROR;
        }
        return decide();
    }

    void destroy() {
        destroyed = true;
        wanted = false;
        cancel();
    }

    private Next decide() {
        if (working) return cancelled.get() ? Next.DRAIN : Next.KEEP;
        if (!wanted) return Next.STOP;
        if (!awake) return Next.PARK;
        networkChanged.drainPermits();
        cancelled.set(false);
        working = true;
        return Next.START;
    }

    private void cancel() {
        cancelled.set(true);
        signalNetwork();
    }

    // Only the worker waits. An explicit stop or screen-off also wakes it while Wi-Fi is down.
    void signalNetwork() {
        if (networkChanged.availablePermits() == 0) networkChanged.release();
    }

    void awaitNetwork(long timeoutMs) throws InterruptedException {
        if (!cancelled.get()) networkChanged.tryAcquire(timeoutMs, TimeUnit.MILLISECONDS);
    }

    /**
     * A reopened shared ring may still contain the last pre-sleep expressions, including a
     * complete history for independently timed groups. Drain the first non-empty read from
     * each ring privately. The next update is new even after a nap shorter than the usual
     * freshness window. No assumptions about the firmware clock across deep sleep are needed.
     */
    static final class WakeSamples {
        private boolean eyes, face;

        WakeSamples(boolean resuming) { eyes = face = resuming; }

        List<byte[]> eyes(List<byte[]> batch) {
            if (!eyes || batch.isEmpty()) return batch;
            eyes = false;
            return Collections.emptyList();
        }

        List<byte[]> face(List<byte[]> batch) {
            if (!face || batch.isEmpty()) return batch;
            face = false;
            return Collections.emptyList();
        }
    }

    // Briefly retry a waking PICO service. Avoid hammering it when tracking is disabled.
    static long retryMs(int failures) {
        if (failures <= 1) return 200;
        if (failures == 2) return 450;
        if (failures == 3) return 900;
        if (failures == 4) return 1800;
        return 5000;
    }
}
