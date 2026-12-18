package dev.pico.facialprobe;

import java.util.ArrayList;
import java.util.Arrays;

/** Sensor-driven timing; a frozen or missing camera cannot complete a hold. */
final class PoseSession {
    static final long PREPARE = 1_850_000_000L, HOLD = 950_000_000L;
    static final int LIMIT = 100;
    private static final int N = FastProfile.DIM;
    private final float[][] data = new float[LIMIT][N];
    private final float[][][] steps = new float[FastProfile.STEPS][][];
    private final float[][] holdouts = new float[FastProfile.STEPS][];
    private final float[] noise = new float[FastProfile.STEPS];
    private int captured, resumeAt = -1;
    private long started, last;
    volatile int step;

    enum Problem {
        NONE,
        TOO_FEW,
        DRIFT,
        SIMILAR,
        UNSURE,
        UNCLEAR,
        SAVE_ERROR
    }

    volatile int similar;
    volatile Problem problem = Problem.NONE;
    volatile boolean cancelled, complete, saving;
    volatile FastProfile candidate;
    volatile long seen;
    volatile float progress;
    volatile boolean recording, paused;

    /** Discard the partial hold on both pause and resume. Accepted poses remain available. */
    synchronized void pause(boolean pause) {
        if (pause != paused) {
            paused = pause;
            interrupt();
        }
    }

    synchronized boolean canBack() {
        return resumeAt < 0;
    }

    synchronized void cancel() {
        cancelled = true;
        candidate = null;
    }

    synchronized void repeat() {
        if (!saving && !complete) reset();
    }

    synchronized void back() {
        if (saving || complete || step == 0 || !canBack()) return;
        step--;
        reset();
    }

    /**
     * Only diagonal poses and tongue roll are optional. Skipping roll also removes it from the
     * advertised channel mask.
     */
    synchronized void skip() {
        if (step < FastProfile.REQUIRED || saving || complete || cancelled) return;
        steps[step] = null;
        holdouts[step] = null;
        advance();
    }

    private void reset() {
        started = last = 0;
        captured = 0;
        progress = 0;
        recording = false;
        problem = Problem.NONE;
    }

    synchronized void interrupt() {
        if (!complete && !cancelled && !saving && problem == Problem.NONE) reset();
    }

    /**
     * Advance on distinct sensor times. Missing frames restart this pose. The UI can inspect
     * progress independently.
     */
    synchronized void next(long t, long now, float[] z) {
        seen = now;
        if (cancelled || complete || saving || paused || problem != Problem.NONE || t <= last)
            return;
        if (last != 0 && t - last > 170_000_000L) reset();
        if (started == 0) started = t;
        last = t;
        long elapsed = t - started;
        recording = elapsed >= PREPARE;
        progress =
                recording
                        ? Math.min(1f, (float) (elapsed - PREPARE) / HOLD)
                        : (float) elapsed / PREPARE;
        if (!recording) return;
        if (captured < LIMIT) System.arraycopy(z, 0, data[captured++], 0, N);
        if (elapsed < PREPARE + HOLD) return;
        if (captured < 15) {
            problem = Problem.TOO_FEW;
            return;
        }
        // Three disjoint training windows and the last quarter as a separate validation window.
        float[][] blocks = new float[4][N];
        for (int j = 0; j < 4; ++j) {
            int from = j * captured / 4, end = (j + 1) * captured / 4;
            for (int i = from; i < end; ++i) for (int k = 0; k < N; ++k) blocks[j][k] += data[i][k];
            for (int k = 0; k < N; ++k) blocks[j][k] /= (end - from);
        }
        float drift = FastProfile.distance(blocks[0], blocks[3]);
        float jitter = FastProfile.distance(blocks[1], blocks[2]);
        if (drift > .003f && drift > 9f * (jitter + .0002f)) {
            problem = Problem.DRIFT;
            return;
        }
        if (step >= 4) {
            for (int j = 0; j < steps.length; j++)
                if (j != step && steps[j] != null) {
                    float d = FastProfile.distance(blocks[1], steps[j][1]);
                    if (d < .00014f
                            || d < 2.1f * (Math.min(.01f, jitter) + Math.min(.01f, noise[j]))) {
                        similar = j;
                        problem = Problem.SIMILAR;
                        return;
                    }
                }
        }
        steps[step] = Arrays.copyOf(blocks, FastProfile.BLOCKS);
        holdouts[step] = blocks[3];
        noise[step] = jitter;
        advance();
    }

    /**
     * Fit after the last pose. If validation fails, send the wearer back to the least reliable pose
     * and validate again.
     */
    private void advance() {
        int next = resumeAt >= 0 ? resumeAt : step + 1;
        resumeAt = -1;
        if (next < FastProfile.STEPS) {
            step = next;
            reset();
            return;
        }
        ArrayList<float[]> features = new ArrayList<>();
        int count = 0;
        int[] ids = new int[FastProfile.MAX];
        for (int i = 0; i < steps.length; ++i)
            if (steps[i] != null) {
                for (float[] z : steps[i]) {
                    features.add(z);
                    ids[count++] = i;
                }
            }
        try {
            FastProfile profile =
                    FastProfile.fit(features.toArray(new float[0][]), Arrays.copyOf(ids, count));
            float[] test = new float[10];
            float worst = 0;
            int index = -1;
            for (int i = 0; i < steps.length; ++i)
                if (steps[i] != null) {
                    profile.predict(holdouts[i], test);
                    float[] target = FastProfile.label(i);
                    for (int j = 0; j < 10; j++) {
                        float error = Math.abs(target[j] - test[j]);
                        if (error > worst) {
                            worst = error;
                            index = i;
                        }
                    }
                }
            if (worst > .47f && index >= 0) {
                step = index;
                resumeAt = FastProfile.STEPS;
                problem = Problem.UNSURE;
                return;
            }
            candidate = profile;
            saving = true;
        } catch (IllegalArgumentException ex) {
            problem = Problem.UNCLEAR;
        }
    }

    /** Show success only after the storage transaction completed. */
    synchronized void finished(boolean ok) {
        saving = false;
        candidate = null;
        complete = ok;
        if (!ok) problem = Problem.SAVE_ERROR;
    }
}
