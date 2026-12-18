package dev.pico.facialprobe;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * Small, pose-conditioned kernel ridge regressor. The input is the full PICO IR mouth image, not
 * jaw translation or a synthetic split of the native cheeks. Calibration uses separate holds,
 * including confusable negative expressions. Only normalized contrast features and regression
 * parameters stay in the app.
 */
final class FastProfile {
    static final int GRID = 24, N = GRID * GRID, DIM = N * 2;
    static final int REQUIRED = 12, STEPS = 17;
    static final int BLOCKS = 3, MAX = STEPS * BLOCKS;
    static final float[] LOG = new float[256];

    static {
        // Dark skin detail must not be swamped by the often saturated nose reflection.
        for (int i = 0; i < 256; i++) LOG[i] = (float) Math.log1p(Math.min(i, 155) / 8.0);
    }

    /** Reject nearly flat or clipped IR frames with a small regular grid of samples. */
    static boolean usable(byte[] pixels) {
        long sum = 0, sq = 0;
        int n = 0, middle = 0;
        for (int y = 4; y < 400; y += 8)
            for (int x = 4; x < 400; x += 8) {
                int v = pixels[y * 400 + x] & 255;
                sum += v;
                sq += v * v;
                n++;
                if (v >= 4 && v <= 238) ++middle;
            }
        // Do not turn a closed camera, blank replay or completely saturated sensor into a pose.
        return middle > 180 && sq * n - sum * sum > 9L * n * n;
    }

    /**
     * Registration via a saturated nose region, with bounded movement and no dependency on its
     * presence.
     */
    static void extract(byte[] raw, float[] z) {
        int count = 0, sx = 0, sy = 0;
        for (int y = 2; y < 400; y += 5)
            for (int x = 2; x < 400; x += 5)
                if ((raw[400 * y + x] & 255) > 235) {
                    ++count;
                    sx += x;
                    sy += y;
                }
        int ox = 8, oy = 8;
        if (count > 160 && count < 4040) {
            ox += Math.max(-60, Math.min(60, Math.round((float) sx / count) - 112));
            oy += Math.max(-60, Math.min(60, Math.round((float) sy / count) - 115));
        }
        float sum = 0, sum2 = 0;
        for (int i = 0; i < N; i++) {
            int x = Math.max(0, Math.min(384, ox + (i % GRID) * 16));
            int y = Math.max(0, Math.min(384, oy + (i / GRID) * 16));
            float avg = 0;
            for (int yy = 2; yy < 16; yy += 4) {
                int q = (y + yy) * 400 + x;
                avg +=
                        LOG[raw[q + 2] & 255]
                                + LOG[raw[q + 6] & 255]
                                + LOG[raw[q + 10] & 255]
                                + LOG[raw[q + 14] & 255];
            }
            avg *= .0625f;
            z[i] = avg;
            sum += avg;
            sum2 += avg * avg;
        }
        float mean = sum / N;
        float inv = 1f / (float) Math.sqrt(Math.max(.02f, sum2 / N - mean * mean));
        for (int i = 0; i < N; i++) z[i] = (z[i] - mean) * inv;
        for (int i = 0; i < N; i++) {
            int l = i % GRID == 0 ? i : i - 1, r = (i + 1) % GRID == 0 ? i : i + 1;
            int t = i < GRID ? i : i - GRID, b = i >= N - GRID ? i : i + GRID;
            float diff = z[i] - .25f * (z[l] + z[r] + z[t] + z[b]);
            z[N + i] = Math.max(-.55f, Math.min(.55f, 1.8f * diff));
        }
    }

    /** Mean squared distance over the two feature planes, scaled per spatial cell. */
    static float distance(float[] a, float[] b) {
        float s = 0;
        for (int i = 0; i < DIM; ++i) {
            float d = a[i] - b[i];
            s += d * d;
        }
        return s / N;
    }

    // Output order is the same as the first seven LFM1 fields plus optional roll.
    /**
     * The order matches the localized pose list. The four initial expressions are explicit tongue
     * and cheek negatives.
     */
    static float[] label(int step) {
        float[] y = new float[10];
        if (step == 4 || step == 6) y[5] = 1;
        if (step == 5 || step == 6) y[6] = 1;
        if (step >= 7) y[0] = 1;
        if (step >= 8 && step < 12) y[step - 7] = 1;
        if (step >= 12 && step < 16) {
            y[1 + (step % 2)] = .8f;
            y[step < 14 ? 3 : 4] = .8f;
        }
        if (step == 16) y[9] = 1;
        return y;
    }

    private final float[][] refs;
    private final double[][] alpha;
    private final float scale;
    final int valid;

    private FastProfile(float[][] refs, double[][] alpha, float scale, int valid) {
        this.refs = refs;
        this.alpha = alpha;
        this.scale = scale;
        this.valid = valid;
    }

    // Cosine-like local response plus a broad Gaussian for unseen intermediate poses.
    private static double kernel(double d, double scale) {
        return .72 * Math.exp(-d / (1.55 * scale)) + .28 * Math.exp(-d / (.32 * scale));
    }

    /**
     * Fit all ten outputs in one linear system. The median cross-pose distance sets a per-wearer
     * kernel bandwidth.
     */
    static FastProfile fit(float[][] refs, int[] poses) {
        int n = refs.length;
        if (n < 2 || n > MAX || poses.length != n)
            throw new IllegalArgumentException("profile size");
        float[] spacing = new float[n * n];
        int k = 0;
        for (int i = 0; i < n; ++i)
            for (int j = i + 1; j < n; ++j)
                if (poses[i] != poses[j]) spacing[k++] = distance(refs[i], refs[j]);
        if (k == 0) throw new IllegalArgumentException("distinct poses");
        Arrays.sort(spacing, 0, k);
        float scale = Math.max(.001f, spacing[k / 2]);
        double[][] a = new double[n][n + 10];
        int valid = MouthMath.FAST;
        for (int i = 0; i < n; ++i) {
            float[] target = label(poses[i]);
            if (poses[i] == 16) valid |= 1 << 9;
            for (int j = 0; j < n; ++j) a[i][j] = kernel(distance(refs[i], refs[j]), scale);
            a[i][i] += .045;
            for (int j = 0; j < 10; ++j) a[i][n + j] = target[j];
        }
        // Small regularized positive definite system with partial pivoting.
        for (int i = 0; i < n; ++i) {
            int best = i;
            for (int j = i + 1; j < n; ++j) if (Math.abs(a[j][i]) > Math.abs(a[best][i])) best = j;
            double[] swap = a[i];
            a[i] = a[best];
            a[best] = swap;
            double pivot = a[i][i];
            if (Math.abs(pivot) < 1e-10) throw new IllegalArgumentException("ambiguous poses");
            for (int j = i; j < n + 10; ++j) a[i][j] /= pivot;
            for (int r = 0; r < n; ++r)
                if (r != i) {
                    double fac = a[r][i];
                    for (int j = i; j < n + 10; ++j) a[r][j] -= fac * a[i][j];
                }
        }
        double[][] alpha = new double[n][10];
        for (int i = 0; i < n; ++i) System.arraycopy(a[i], n, alpha[i], 0, 10);
        return new FastProfile(refs, alpha, scale, valid);
    }

    /**
     * Returns the distance to the nearest observed pose in units of typical inter-pose distance.
     */
    float predict(float[] z, float[] out) {
        Arrays.fill(out, 0);
        float nearest = Float.POSITIVE_INFINITY;
        for (int i = 0; i < refs.length; ++i) {
            float d = distance(z, refs[i]);
            nearest = Math.min(nearest, d);
            double w = kernel(d, scale);
            for (int j = 0; j < 10; ++j) out[j] += (float) (w * alpha[i][j]);
        }
        for (int i = 0; i < 10; ++i) out[i] = MouthMath.clamp(out[i]);
        return nearest / scale;
    }

    /**
     * Versioned LFP1 file with a CRC for accidental storage corruption. The CRC provides no
     * authentication.
     */
    byte[] encode() throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(buf);
        d.writeInt(0x4c465031);
        d.writeInt(refs.length);
        d.writeInt(valid);
        d.writeFloat(scale);
        for (int i = 0; i < refs.length; ++i) {
            for (float v : refs[i]) d.writeFloat(v);
            for (double v : alpha[i]) d.writeFloat((float) v);
        }
        CRC32 crc = new CRC32();
        crc.update(buf.toByteArray());
        d.writeInt((int) crc.getValue());
        d.flush();
        return buf.toByteArray();
    }

    /** Validate dimensions, masks, numeric ranges and checksum before accepting a saved profile. */
    static FastProfile parse(byte[] buf) throws IOException {
        DataInputStream d = new DataInputStream(new ByteArrayInputStream(buf));
        if (d.readInt() != 0x4c465031) throw new IOException("profile version");
        int n = d.readInt(), valid = d.readInt();
        float scale = d.readFloat();
        if (n < 2
                || n > MAX
                || buf.length != 20 + n * (DIM + 10) * 4
                || !(scale >= .001f && scale < 100)
                || (valid != MouthMath.FAST && valid != (MouthMath.FAST | 512)))
            throw new IOException("profile header");
        float[][] refs = new float[n][DIM];
        double[][] alpha = new double[n][10];
        for (int i = 0; i < n; ++i) {
            for (int j = 0; j < DIM; ++j)
                if (!Float.isFinite(refs[i][j] = d.readFloat()))
                    throw new IOException("non-finite feature");
            for (int j = 0; j < 10; ++j)
                if (!Double.isFinite(alpha[i][j] = d.readFloat()))
                    throw new IOException("non-finite parameter");
        }
        CRC32 crc = new CRC32();
        crc.update(buf, 0, buf.length - 4);
        if (d.readInt() != (int) crc.getValue()) throw new IOException("profile checksum");
        return new FastProfile(refs, alpha, scale, valid);
    }
}
