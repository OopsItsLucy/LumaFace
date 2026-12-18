package dev.pico.facialprobe;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Input and wire contract. One source observation at a time; monotonic on the headset. */
final class MouthMath {
    static final int ALL = 1023, FAST = 127, IMAGE = 400 * 400, HEADER = 48;
    static final int OUT = 0,
            LEFT = 1,
            RIGHT = 2,
            UP = 3,
            DOWN = 4,
            PUFF_L = 5,
            PUFF_R = 6,
            SUCK_L = 7,
            SUCK_R = 8,
            ROLL = 9;
    static final long MAX_NS = 180_000_000L;

    /**
     * Reusable raw image and producer metadata. Only the camera and inference workers can see pixel
     * storage.
     */
    static final class Frame {
        long sensor, copy, session, seq, streamNumber;
        int epoch;
        final byte[] pixels = new byte[IMAGE];

        /** Validate the fixed LUM1 header before reading the known-size image body. */
        boolean readHeader(ByteBuffer h) {
            h.order(ByteOrder.LITTLE_ENDIAN);
            if (h.capacity() != HEADER
                    || h.getInt(0) != 0x314d554c
                    || h.getShort(4) != 1
                    || h.getShort(6) != HEADER
                    || h.getInt(8) != IMAGE) return false;
            epoch = h.getInt(12);
            session = h.getLong(16);
            seq = h.getLong(24);
            sensor = h.getLong(32);
            copy = h.getLong(40);
            return session != 0 && sensor > 0 && copy > 0;
        }
    }

    /**
     * Snapshot of one completed inference. The renderer and sender share this result without
     * holding camera buffers.
     */
    static final class Result {
        final long sensor, copy;
        final int valid;
        final float[] values;

        Result(Frame f, int mask, float[] channels) {
            sensor = f.sensor;
            copy = f.copy;
            valid = mask;
            values = channels;
        }

        /**
         * Hand tongue extension back to the original PICO channel. The SDK writes the native
         * face frame first, then overlays only the fields whose LFM1 bits are present.
         * Clearing bit 0 means "leave native TongueOut alone". Sending a valid zero instead
         * would forcibly retract the tongue. The preview still shows the native measurement.
         * Keep the filter's learned presence signal private to its direction calculation.
         */
        Result keepPicoLength(Frame frame, float nativeOut) {
            if (valid == 0) return this;
            float[] preview = values.clone();
            preview[OUT] = Float.isFinite(nativeOut) ? clamp(nativeOut) : 0f;
            return new Result(frame, valid & ~(1 << OUT), preview);
        }

        /**
         * Build the 72-byte little-endian LFM1 extension. A zero validity mask explicitly releases
         * the extra shapes.
         */
        byte[] wire(long now, long epoch, int mask) {
            if (now < copy
                    || now - copy >= MAX_NS
                    || epoch <= 0
                    || (mask != 2 && mask != 3)
                    || (valid & ~ALL) != 0
                    || values.length != 10) return null;
            ByteBuffer b = ByteBuffer.allocate(72).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(0x314d464c)
                    .putInt(mask)
                    .putLong(epoch)
                    .putLong(sensor)
                    .putFloat((now - copy) * 1.0e-6f)
                    .putInt(valid);
            for (int i = 0; i < 10; ++i) {
                float v = (valid & (1 << i)) != 0 ? values[i] : 0f;
                if (!Float.isFinite(v) || v < 0f || v > 1f) return null;
                b.putFloat(v);
            }
            return b.array();
        }
    }

    /**
     * Count distinct sensor timestamps within one second. Repeated UI draws and repeated packets
     * never add to the count.
     */
    static final class Rate {
        private final long[] seen = new long[192];
        private int index;
        private long sensor;

        synchronized void mark(long now, long id) {
            if (id > 0 && id != sensor && (id > sensor || sensor - id > 2_000_000_000L)) {
                sensor = id;
                seen[index] = now;
                if (++index == seen.length) index = 0;
            }
        }

        synchronized int hz(long now) {
            int n = 0;
            for (long t : seen) if (t > 0 && now >= t && now - t < 1_000_000_000L) ++n;
            return n;
        }

        synchronized void clear() {
            java.util.Arrays.fill(seen, 0);
            sensor = 0;
            index = 0;
        }
    }

    static float clamp(float x) {
        return x < 0f ? 0f : Math.min(x, 1f);
    }

    private static float scaled(float x, float floor, float full) {
        return clamp((x - floor) / (full - floor));
    }

    private static void exchange(float[] v, int a, int b) {
        float t = v[a];
        v[a] = v[b];
        v[b] = t;
    }

    /**
     * One filter per inference stream. Clear it whenever the camera, model or active profile
     * changes.
     */
    static final class Filter {
        private long timestamp;
        private final float[] last = new float[10];
        private int previous;

        void clear() {
            timestamp = 0;
            previous = 0;
        }

        /**
         * Convert independent directional weights into signed axes, apply the wearer controls, then
         * smooth in sensor time.
         */
        Result process(
                Frame f,
                int valid,
                float[] raw,
                float tongue,
                float cheek,
                float gain,
                int flip,
                int smooth) {
            boolean fast = valid != ALL;
            for (int i = 0; i < 10; ++i)
                if (!Float.isFinite(raw[i])) {
                    clear();
                    return new Result(f, 0, new float[10]);
                }
            // Native Out is a floor for the pretrained model. The personal profile has
            // its own deliberate no-tongue poses (smile, closed, pucker, open).
            float out = scaled(raw[OUT], fast ? .13f : .07f, fast ? .88f : .78f);
            if (!fast && Float.isFinite(tongue)) out = Math.max(out, clamp(tongue));
            float horizontal = raw[RIGHT] - raw[LEFT], vertical = raw[UP] - raw[DOWN];
            float presence = scaled(out, .035f, .32f);
            float dz = fast ? .09f : .035f;
            float dx = scaled(Math.abs(horizontal), dz, fast ? .87f : .62f) * gain * presence;
            float dy = scaled(Math.abs(vertical), dz, fast ? .87f : .62f) * gain * presence;
            float[] v = new float[10];
            v[OUT] = out;
            v[horizontal >= 0 ? RIGHT : LEFT] = clamp(dx);
            v[vertical >= 0 ? UP : DOWN] = clamp(dy);
            for (int i = PUFF_L; i <= PUFF_R; ++i)
                v[i] = clamp(scaled(raw[i], fast ? .15f : .11f, fast ? .88f : .68f) * gain);
            // Recover bilateral intensity only when both estimates agree. Side selection
            // is always image-based; a sideways jaw does not fabricate a puff.
            if (!fast && Float.isFinite(cheek) && cheek > .2f) {
                float peak = Math.max(v[PUFF_L], v[PUFF_R]);
                if (peak > .08f) {
                    float scale = Math.max(1f, Math.min(2.5f, cheek / peak));
                    v[PUFF_L] = clamp(v[PUFF_L] * scale);
                    v[PUFF_R] = clamp(v[PUFF_R] * scale);
                } else if (cheek > .55f) v[PUFF_L] = v[PUFF_R] = clamp(cheek);
            }
            for (int i = SUCK_L; i <= SUCK_R; ++i)
                v[i] = scaled(raw[i], .12f, .8f) * (1f - v[i - 2]);
            v[ROLL] = scaled(raw[ROLL], .12f, .8f) * presence;
            if ((flip & 1) != 0) exchange(v, LEFT, RIGHT);
            if ((flip & 2) != 0) exchange(v, UP, DOWN);
            if ((flip & 4) != 0) {
                exchange(v, PUFF_L, PUFF_R);
                exchange(v, SUCK_L, SUCK_R);
            }
            long dt = f.sensor - timestamp;
            boolean first =
                    timestamp == 0 || dt <= 0 || dt > MAX_NS || previous != valid || smooth == 0;
            timestamp = f.sensor;
            previous = valid;
            for (int i = 0; i < v.length; ++i) {
                if ((valid & (1 << i)) == 0) v[i] = 0;
                else if (!first) {
                    float delta = Math.abs(v[i] - last[i]);
                    double tau = smooth / (1.0 + 5.0 * delta);
                    float a = (float) -Math.expm1(-(dt * 1e-6) / tau);
                    v[i] = clamp(last[i] + a * (v[i] - last[i]));
                }
                if (v[i] < .005f) v[i] = 0;
            }
            // Work in signed axes after filtering too, including a fast left -> right switch.
            for (int i = LEFT; i <= UP; i += 2) {
                float diff = v[i] - v[i + 1];
                v[i] = Math.max(diff, 0);
                v[i + 1] = Math.max(-diff, 0);
            }
            if (v[OUT] < .02f) v[LEFT] = v[RIGHT] = v[UP] = v[DOWN] = v[ROLL] = 0;
            System.arraycopy(v, 0, last, 0, 10);
            return new Result(f, valid, v);
        }
    }

    private MouthMath() {}
}
