package dev.pico.facialprobe;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Random;

/** Dependency-free regression tests. No Android classes or face images are needed. */
public final class LumaMathTest {
    private static int assertions;
    private static long now = 2_000_000_000L;

    private static void check(boolean ok, String reason) {
        assertions++;
        if (!ok) throw new AssertionError(reason);
    }

    private static void rejectProfile(byte[] data) {
        try {
            FastProfile.parse(data);
            throw new AssertionError("Corrupt profile was accepted");
        } catch (IOException expected) {
            assertions++;
        }
    }

    /** Independent low-frequency patterns plus small noise to imitate changing contrast. */
    private static float[] texture(int pose, int noise) {
        byte[] raw = new byte[MouthMath.IMAGE];
        Random layout = new Random(1980 + pose), jitter = new Random(noise);
        for (int by = 0; by < 400; by += 20) {
            for (int bx = 0; bx < 400; bx += 20) {
                int v = 15 + layout.nextInt(126);
                for (int y = by; y < by + 20; ++y) {
                    for (int x = bx; x < bx + 20; ++x)
                        raw[400 * y + x] = (byte) (v + jitter.nextInt(5) - 2);
                }
            }
        }
        check(FastProfile.usable(raw), "textured frame rejected");
        float[] z = new float[FastProfile.DIM];
        FastProfile.extract(raw, z);
        return z;
    }

    private static void hold(PoseSession session, int pose) {
        float[] a = texture(pose, 1), b = texture(pose, 2);
        // 50 Hz provides exactly 2.8 seconds between the first and last observation.
        for (int i = 0; i <= 140; i++) {
            now += 20_000_000L;
            session.next(now, now, (i & 1) == 0 ? a : b);
        }
    }

    private static void calibration() throws IOException {
        byte[] blank = new byte[MouthMath.IMAGE];
        check(!FastProfile.usable(blank), "covered camera");
        Arrays.fill(blank, (byte) 255);
        check(!FastProfile.usable(blank), "saturated camera");
        float[] z = texture(3, 4);
        PoseSession session = new PoseSession();
        session.next(now, now, z);
        for (int i = 0; i < 500; i++) session.next(now, now + i * 12_000_000L, z);
        check(session.step == 0 && session.progress == 0, "duplicate timestamp advanced pose");
        for (int i = 0; i < 110; i++) {
            now += 20_000_000L;
            session.next(now, now, z);
        }
        check(session.recording, "hold should have started");
        now += 171_000_000L;
        session.next(now, now, z);
        check(
                !session.recording && session.progress == 0 && session.step == 0,
                "gap must reset hold");
        session.pause(true);
        hold(session, 0);
        check(session.step == 0, "paused session advanced");
        session.pause(false);
        session.skip();
        check(session.step == 0, "required pose was skipped");
        for (int i = 0; i < 4; i++) hold(session, i);
        check(session.step == 4, "negative poses");
        hold(session, 2);
        check(
                session.problem == PoseSession.Problem.SIMILAR && session.similar == 2,
                "confusable pose");
        session.repeat();
        for (int i = 4; i < 17; i++) {
            hold(session, i);
            check(session.problem == PoseSession.Problem.NONE, "failed pose " + i);
        }
        check(session.saving && !session.complete, "profile reported ready before write");
        byte[] encoded = session.candidate.encode();
        FastProfile restored = FastProfile.parse(encoded);
        check(restored.valid == 639, "wrong roll mask");
        session.finished(true);
        check(session.complete && session.candidate == null, "post-write state");
        for (int i = 0; i < 17; i++) {
            float[] received = new float[10], expected = FastProfile.label(i);
            float distance = restored.predict(texture(i, 88), received);
            check(distance < .01f, "unreliable texture");
            for (int j = 0; j < 10; j++)
                check(Math.abs(expected[j] - received[j]) < .12f, "pose=" + i + " channel=" + j);
        }
        rejectProfile(Arrays.copyOf(encoded, encoded.length - 1));
        encoded[35] ^= 1;
        rejectProfile(encoded);
        rejectProfile(new byte[0]);
        session = new PoseSession();
        for (int i = 0; i < 12; i++) hold(session, i);
        for (int i = 12; i < 17; i++) session.skip();
        check(session.saving && session.candidate.valid == 127, "optional pose mask");
        session.finished(false);
        check(
                !session.complete && session.problem == PoseSession.Problem.SAVE_ERROR,
                "failed persistence");
        session.cancel();
        check(session.cancelled && session.candidate == null, "cancel");
    }

    private static void filters() {
        MouthMath.Frame frame = new MouthMath.Frame();
        MouthMath.Filter filter = new MouthMath.Filter();
        for (int i = 0; i < 17; i++) {
            frame.sensor = now += 11_111_111;
            MouthMath.Result v = filter.process(frame, 639, FastProfile.label(i), 1, 1, 1, 0, 0);
            check(v.values[5] == (i == 4 || i == 6 ? 1f : 0f), "left cheek");
            check(v.values[6] == (i == 5 || i == 6 ? 1f : 0f), "right cheek");
            check(v.values[0] == (i >= 7 ? 1f : 0f), "tongue presence");
            if (i >= 12 && i <= 15) {
                check(v.values[1 + i % 2] > .85f && v.values[i < 14 ? 3 : 4] > .85f, "diagonal");
            }
        }
        float[] raw = FastProfile.label(12);
        raw[5] = .96f;
        frame.sensor += 12_000_000;
        float[] flipped = filter.process(frame, 639, raw, 0, 0, 1, 7, 0).values;
        check(
                flipped[1] == 0 && flipped[2] > .85f && flipped[3] == 0 && flipped[4] > .85f,
                "axis swap");
        check(flipped[5] == 0 && flipped[6] == 1, "cheek swap");
        for (int i = 0; i < 200; ++i) {
            frame.sensor += 11_111_111;
            float[] v =
                    filter.process(frame, 639, FastProfile.label(12 + i % 4), 0, 0, 1, 0, 60)
                            .values;
            check(v[1] * v[2] == 0 && v[3] * v[4] == 0, "smoothing left opposing axes active");
        }
        raw[2] = Float.NaN;
        check(filter.process(frame, 639, raw, 0, 0, 1, 0, 25).valid == 0, "invalid model output");
        frame.sensor += 300_000_000;
        check(
                Arrays.equals(
                        filter.process(frame, 639, new float[10], 0, 0, 1, 0, 25).values,
                        new float[10]),
                "stale smoothing state");
    }

    /** The receiver must retain native extension even when all other channels are valid. */
    private static void nativeLength() {
        MouthMath.Frame frame = new MouthMath.Frame();
        frame.copy = frame.sensor = now;
        float[] values = FastProfile.label(12);
        values[5] = .9f;
        values[9] = .7f;
        for (int valid : new int[]{127, 639}) {
            MouthMath.Result original = new MouthMath.Result(frame, valid, values);
            MouthMath.Result mixed = original.keepPicoLength(frame, .86f);
            check(original.values[0] == 1 && original.valid == valid, "mutated profile result");
            check(mixed.values[0] == .86f, "native length preview");
            for (int mask : new int[]{2, 3}) {
                ByteBuffer b = ByteBuffer.wrap(mixed.wire(now, 77, mask)).order(ByteOrder.LITTLE_ENDIAN);
                check(b.getInt(28) == valid - 1 && b.getFloat(32) == 0, "native length overwritten");
                check(b.getFloat(36) == .8f && b.getFloat(44) == .8f, "diagonal lost");
                check(b.getFloat(52) == .9f && b.getFloat(56) == 0, "cheeks not independent");
                check(b.getFloat(68) == (valid == 639 ? .7f : 0), "optional roll lost");
            }
            check(original.keepPicoLength(frame, Float.NaN).values[0] == 0, "invalid preview");
            check(original.keepPicoLength(frame, 2).values[0] == 1, "preview clamp");
        }
        MouthMath.Result lost = new MouthMath.Result(frame, 0, new float[10]);
        check(lost.keepPicoLength(frame, .92f).valid == 0, "released result reactivated");
    }

    private static void protocol() {
        MouthMath.Frame f = new MouthMath.Frame();
        ByteBuffer h = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN);
        h.putInt(0x314d554c)
                .putShort((short) 1)
                .putShort((short) 48)
                .putInt(MouthMath.IMAGE)
                .putInt(2)
                .putLong(91)
                .putLong(7)
                .putLong(610)
                .putLong(1000);
        check(f.readHeader(h) && f.seq == 7 && f.sensor == 610, "local camera header");
        h.putInt(8, 0);
        check(!f.readHeader(h), "short frame");
        check(!f.readHeader(ByteBuffer.allocate(1)), "truncated header");
        float[] v = FastProfile.label(13);
        v[8] = .5f;
        MouthMath.Result r = new MouthMath.Result(f, 127, v);
        check(r.wire(f.copy - 1, 2, 3) == null, "future frame");
        check(r.wire(f.copy + MouthMath.MAX_NS, 2, 3) == null, "expired frame");
        check(r.wire(f.copy, 0, 3) == null, "unsubscribed epoch");
        check(r.wire(f.copy, 1, 1) == null, "eye-only subscription");
        ByteBuffer b =
                ByteBuffer.wrap(r.wire(f.copy + 5_000_000, 41, 2)).order(ByteOrder.LITTLE_ENDIAN);
        check(b.capacity() == 72 && b.getInt() == 0x314d464c && b.getInt() == 2, "LFM1 header");
        check(
                b.getLong() == 41 && b.getLong() == 610 && b.getFloat() == 5 && b.getInt() == 127,
                "timing");
        check(
                b.getFloat(40) == .8f && b.getFloat(44) == .8f && b.getFloat(64) == 0,
                "masked values");
        v[2] = Float.POSITIVE_INFINITY;
        check(r.wire(f.copy, 1, 3) == null, "invalid active channel");
        MouthMath.Rate rate = new MouthMath.Rate();
        for (int i = 1; i <= 90; i++) {
            rate.mark(11_111_111L * i, i);
            rate.mark(11_111_111L * i + 1, i);
        }
        check(rate.hz(1_000_000_000L) == 90, "duplicates inflated Hz");
        check(rate.hz(2_000_000_000L) == 0, "stale rate");
    }

    public static void main(String[] args) throws Exception {
        calibration();
        filters();
        nativeLength();
        protocol();
        System.out.println(
                "PASS: " + assertions + " LumaFace pose, filter and transport assertions");
    }
}
