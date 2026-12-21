package dev.pico.facialprobe;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Process;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.util.AtomicFile;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.List;

/**
 * Two isolated workers. Camera IO replaces one pending frame. Inference cannot block acquisition,
 * Binder, UI, network or eye tracking. No camera buffers go to the PC.
 */
final class LocalMouth implements AutoCloseable {
    private static final String SOCKET = "dev.pico.lumaface.mouth.v1";
    static final String MODE = "lf_mode",
            CONSENT = "lf_mouth50_v2_terms",
            GAIN = "lf_gain",
            FLIP = "lf_flip",
            PICO_LENGTH = "lf_pico_length",
            SMOOTH = "lf_smooth";
    static final int BASE = 0, MODEL = 1, FAST = 2;
    static volatile LocalMouth live;
    final MouthMath.Rate camera = new MouthMath.Rate(),
            computed = new MouthMath.Rate(),
            delivered = new MouthMath.Rate(),
            eyeHz = new MouthMath.Rate(),
            faceHz = new MouthMath.Rate();
    private final Context app;
    private final SharedPreferences prefs;
    private final Object queue = new Object();
    private final Object demandChanged = new Object();
    private final ArrayDeque<MouthMath.Frame> pool = new ArrayDeque<>();
    private MouthMath.Frame pending;
    private final Thread source, worker;
    private volatile LocalSocket connection;
    private volatile LocalServerSocket listener;
    private volatile boolean closed, demand;
    volatile MouthMath.Result latest;
    volatile boolean connected, personal;
    volatile long lastFrame, openTime;
    volatile int mode;
    volatile int failure, modelError;
    volatile float costMs;
    volatile PoseSession training;
    private long deliveredSensor, deliveredEpoch;
    private volatile FastProfile profile;
    private volatile int flip, smooth, gain;
    private volatile boolean picoLength;
    private volatile long generation;
    private volatile long streamNumber;
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsChanged =
            (p, k) -> reload();

    /**
     * The service owns one instance. Three image buffers cover one pending, one filling and one
     * being processed.
     */
    LocalMouth(Context context) {
        app = context.getApplicationContext();
        prefs = BridgePreferences.get(app);
        for (int i = 0; i < 3; i++) pool.add(new MouthMath.Frame());
        openTime = System.nanoTime();
        reload();
        source = new Thread(this::receive, "Luma-Camera");
        worker = new Thread(this::infer, "Luma-Mouth");
        prefs.registerOnSharedPreferenceChangeListener(prefsChanged);
        live = this;
        worker.start();
        source.start();
    }

    /**
     * Keep derived profile data in the app-only no-backup directory. No raw image goes into this
     * file.
     */
    static AtomicFile storage(Context c) {
        return new AtomicFile(new File(c.getNoBackupFilesDir(), "local-mouth-v1.bin"));
    }

    static boolean hasProfile(Context c) {
        return storage(c).getBaseFile().isFile();
    }

    /**
     * A generation change invalidates any inference started under the previous mode. Standard
     * requires an explicit model opt-in.
     */
    private synchronized void reload() {
        int wanted = prefs.getInt(MODE, MODEL);
        if (wanted == MODEL && !prefs.getBoolean(CONSENT, false)) wanted = BASE;
        if (wanted != FAST && wanted != MODEL) wanted = BASE;
        flip = prefs.getInt(FLIP, 0);
        smooth = prefs.getInt(SMOOTH, 25);
        gain = prefs.getInt(GAIN, 110);
        boolean usePico = prefs.getBoolean(PICO_LENGTH, true);
        if (wanted != mode || usePico != picoLength) {
            picoLength = usePico;
            mode = wanted;
            latest = null;
            modelError = 0;
            generation++;
        }
        if (!wanted()) stopIO();
        signalDemand();
    }

    /**
     * Invalidate any pending writer before removing the file so a cancelled session cannot recreate
     * the profile.
     */
    synchronized void erase() {
        if (training != null) training.cancel();
        training = null;
        profile = null;
        personal = false;
        generation++;
        latest = null;
        storage(app).delete();
        prefs.edit().putInt(MODE, prefs.getBoolean(CONSENT, false) ? MODEL : BASE).apply();
    }

    /**
     * A new wizard supersedes any older one. The active profile stays intact until a replacement is
     * ready.
     */
    synchronized PoseSession startSetup() {
        if (training != null) training.cancel();
        training = new PoseSession();
        generation++;
        latest = null;
        modelError = 0;
        signalDemand();
        return training;
    }

    synchronized void endSetup(PoseSession p) {
        if (training == p && p != null) {
            p.cancel();
            training = null;
            generation++;
            latest = null;
        }
        if (!wanted()) stopIO();
    }

    /**
     * Decode once before committing. The atomic write preserves the previous profile if storage
     * fails.
     */
    private synchronized void save(PoseSession t) {
        if (closed || training != t || t.cancelled || t.candidate == null) return;
        AtomicFile file = storage(app);
        FileOutputStream stream = null;
        try {
            byte[] data = t.candidate.encode();
            FastProfile checked = FastProfile.parse(data);
            stream = file.startWrite();
            stream.write(data);
            file.finishWrite(stream);
            stream = null;
            profile = checked;
            personal = true;
            prefs.edit().putInt(MODE, FAST).apply();
            generation++;
            latest = null;
            modelError = 0;
            t.finished(true);
        } catch (IOException e) {
            if (stream != null) file.failWrite(stream);
            t.finished(false);
        }
    }

    /**
     * The bridge changes demand when local switches, calibration or the negotiated face
     * subscription change.
     */
    void request(boolean enabled) {
        if (demand != enabled) {
            demand = enabled;
            if (enabled) openTime = System.nanoTime();
            else {
                latest = null;
                stopIO();
            }
            signalDemand();
        }
    }

    private void signalDemand() {
        synchronized (demandChanged) { demandChanged.notifyAll(); }
    }

    // Wait without polling while only native tracking is selected or the peer has stopped.
    // Backoff after socket errors is interruptible by a standby or mode change as well.
    private boolean awaitDemand(int retryMs) {
        synchronized (demandChanged) {
            try {
                if (retryMs > 0 && wanted()) demandChanged.wait(retryMs);
                if (retryMs == 0) {
                    while (!closed && !wanted()) demandChanged.wait();
                }
                return !closed;
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    private boolean wanted() {
        PoseSession t = training;
        return !closed && demand && (mode != BASE || (t != null && !t.cancelled && !t.complete));
    }

    /**
     * Count native observations separately. X v2 has an independent mouth clock, even when eye
     * expressions also advance.
     */
    void observe(List<byte[]> eyes, List<byte[]> faces) {
        long now = System.nanoTime();
        for (byte[] e : eyes)
            if (TrackingData.eyeValid(e)) eyeHz.mark(now, TrackingData.eyeTimestamp(e));
        for (byte[] f : faces)
            if (TrackingData.faceValid(f)) {
                if (TrackingData.independentVersion(f) == 2) {
                    ByteBuffer b = TrackingData.bytes(f);
                    if ((b.getInt(236) & 4) != 0) faceHz.mark(now, b.getLong(240));
                } else faceHz.mark(now, TrackingData.faceTimestamp(f));
            }
    }

    // Called only on the already-pinned Bridge transport thread.
    /**
     * Offer a result only when it is newer in this subscription. A failed send can be retried while
     * it remains fresh.
     */
    byte[] nextPacket(long epoch, int mask) {
        MouthMath.Result r = latest;
        if (r == null
                || !connected
                || !wanted()
                || (epoch == deliveredEpoch && r.sensor <= deliveredSensor)) return null;
        return r.wire(System.nanoTime(), epoch, mask);
    }

    /**
     * Advance the delivery watermark after the transport accepts a send. A reset packet counts for
     * ordering only.
     */
    void sent(byte[] packet) {
        ByteBuffer b = TrackingData.bytes(packet);
        deliveredSensor = b.getLong(16);
        deliveredEpoch = b.getLong(8);
        if (b.getInt(28) != 0) delivered.mark(System.nanoTime(), deliveredSensor);
    }

    /** Unblock both a reader waiting for pixels and a listener waiting for the local producer. */
    private void stopIO() {
        LocalSocket socket = connection;
        LocalServerSocket server = listener;
        if (socket != null) {
            try {
                socket.shutdownInput();
            } catch (Exception ignored) {
            }
            try {
                socket.close();
            } catch (Exception ignored) {
            }
        }
        if (server != null) {
            try {
                Os.shutdown(server.getFileDescriptor(), OsConstants.SHUT_RDWR);
            } catch (Exception ignored) {
            }
            try {
                server.close();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Android owns the listening socket. Only the root daemon can feed it. Closing the connection
     * invalidates queued images.
     */
    private void receive() {
        while (awaitDemand(0)) {
            try (LocalServerSocket server = new LocalServerSocket(SOCKET)) {
                listener = server;
                while (wanted()) {
                    try (LocalSocket socket = server.accept()) {
                        connection = socket;
                        if (!wanted()) break;
                        if (socket.getPeerCredentials().getUid() != 0) continue;
                        socket.setReceiveBufferSize(320096);
                        socket.setSoTimeout(3500);
                        streamNumber++;
                        failure = 0;
                        connected = true;
                        openTime = System.nanoTime();
                        read(socket);
                    } catch (IOException e) {
                        if (wanted()) {
                            failure = R.string.lf_disconnected;
                            if (!awaitDemand(100)) return;
                        }
                    } finally {
                        connection = null;
                        connected = false;
                        streamNumber++;
                        latest = null;
                        synchronized (queue) {
                            if (pending != null) {
                                pool.add(pending);
                                pending = null;
                            }
                        }
                        PoseSession t = training;
                        if (t != null) t.interrupt();
                    }
                }
            } catch (IOException | RuntimeException e) {
                if (wanted()) {
                    failure = R.string.lf_in_use;
                    if (!awaitDemand(400)) return;
                }
            } finally {
                listener = null;
            }
        }
    }

    /**
     * Read one complete LUM1 frame. Replace a waiting frame under the queue lock to bound latency
     * under load.
     */
    private void read(LocalSocket socket) throws IOException {
        DataInputStream in = new DataInputStream(socket.getInputStream());
        ByteBuffer h = ByteBuffer.allocate(MouthMath.HEADER);
        long prev = 0;
        while (wanted()) {
            in.readFully(h.array());
            MouthMath.Frame frame;
            synchronized (queue) {
                frame = pool.removeFirst();
            }
            try {
                if (!frame.readHeader(h)) throw new IOException("LUM1");
                in.readFully(frame.pixels);
                long now = System.nanoTime();
                if (frame.sensor <= prev || frame.copy > now || now - frame.copy > 100_000_000L)
                    continue;
                prev = frame.sensor;
                lastFrame = now;
                frame.streamNumber = streamNumber;
                camera.mark(now, frame.sensor);
                synchronized (queue) {
                    if (!wanted()) return;
                    if (pending != null) pool.addLast(pending);
                    pending = frame;
                    frame = null;
                    queue.notifyAll();
                }
            } finally {
                if (frame != null)
                    synchronized (queue) {
                        pool.addLast(frame);
                    }
            }
        }
    }

    private MouthMath.Frame take() throws InterruptedException {
        synchronized (queue) {
            if (!closed && pending == null) queue.wait(250);
            MouthMath.Frame f = pending;
            pending = null;
            return f;
        }
    }

    /** Return the frame to the fixed pool even after an exception or an early rejection. */
    private void release(MouthMath.Frame f) {
        synchronized (queue) {
            pool.addLast(f);
        }
    }

    private static float nativeValue(int shape) {
        ExpressionStatus e = BridgeState.expressions;
        return e.data(shape, SystemClock.elapsedRealtimeNanos(), 2, true)
                        == ExpressionStatus.Data.LIVE
                ? e.value(shape)
                : 0;
    }

    /**
     * A damaged profile leaves native tracking available and reports a recoverable calibration
     * error.
     */
    private synchronized void loadProfile() {
        if (hasProfile(app)) {
            try {
                profile = FastProfile.parse(storage(app).readFully());
                personal = true;
            } catch (IOException e) {
                modelError = R.string.lf_corrupt;
            }
        }
    }

    /**
     * Only this worker owns the ONNX session and filter history. Changes to demand, settings and
     * the connection are checked again before publication.
     */
    private void infer() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + 1);
        PicoModel model = null;
        long retryAt = 0, prevSession = 0, prevGeneration = -1, prevStream = -1;
        float[] features = new float[FastProfile.DIM], raw = new float[10];
        MouthMath.Filter filter = new MouthMath.Filter();
        try {
            loadProfile();
            while (!closed) {
                MouthMath.Frame f = take();
                if (f == null) {
                    if (!wanted() && model != null) {
                        model.close();
                        model = null;
                    }
                    continue;
                }
                try {
                    if (!wanted()) continue;
                    long gen = generation;
                    if (f.streamNumber != streamNumber) continue;
                    if (f.session != prevSession
                            || prevGeneration != gen
                            || f.streamNumber != prevStream) {
                        filter.clear();
                        costMs = 0;
                        prevStream = f.streamNumber;
                        prevSession = f.session;
                        prevGeneration = gen;
                    }
                    if (!FastProfile.usable(f.pixels)) {
                        failure = R.string.lf_dark;
                        filter.clear();
                        latest = new MouthMath.Result(f, 0, new float[10]);
                        PoseSession t = training;
                        if (t != null) t.interrupt();
                        continue;
                    }
                    failure = 0;
                    PoseSession t = training;
                    boolean collecting = t != null && !t.cancelled && !t.complete;
                    if ((collecting || mode != MODEL) && model != null) {
                        model.close();
                        model = null;
                    }
                    if (collecting) {
                        if (t.paused) continue;
                        FastProfile.extract(f.pixels, features);
                        t.next(f.sensor, System.nanoTime(), features);
                        if (t.saving) save(t);
                        continue;
                    }
                    int valid;
                    long start = System.nanoTime();
                    if (mode == FAST) {
                        FastProfile p = profile;
                        if (p == null) {
                            modelError = R.string.lf_no_profile;
                            continue;
                        }
                        FastProfile.extract(f.pixels, features);
                        float dist = p.predict(features, raw);
                        if (dist > 1.85f) {
                            modelError = R.string.lf_fit;
                            latest = new MouthMath.Result(f, 0, new float[10]);
                            filter.clear();
                            continue;
                        }
                        valid = p.valid;
                    } else if (mode == MODEL && prefs.getBoolean(CONSENT, false)) {
                        if (model == null) {
                            if (start < retryAt) continue;
                            modelError = R.string.lf_loading;
                            model = new PicoModel(app);
                            modelError = 0;
                            continue; // do not infer on the loading frame
                        }
                        model.predict(f.pixels, raw);
                        valid = MouthMath.ALL;
                    } else continue;
                    long now = System.nanoTime();
                    costMs =
                            costMs == 0
                                    ? (now - start) * 1e-6f
                                    : costMs * .9f + (now - start) * 1e-7f;
                    if (!wanted()
                            || !connected
                            || gen != generation
                            || f.streamNumber != streamNumber) continue;
                    if (now - f.copy >= MouthMath.MAX_NS) {
                        modelError = R.string.lf_slow;
                        continue;
                    }
                    modelError = 0;
                    float nativeOut = nativeValue(51);
                    boolean preserveOut = mode == FAST && picoLength;
                    MouthMath.Result result =
                            filter.process(
                                    f,
                                    valid,
                                    raw,
                                    nativeOut,
                                    nativeValue(43),
                                    gain * .01f,
                                    flip,
                                    smooth);
                    if (preserveOut) result = result.keepPicoLength(f, nativeOut);
                    // A settings change must not let an old frame reclaim TongueOut.
                    synchronized (this) {
                        if (gen != generation || !wanted() || f.streamNumber != streamNumber) continue;
                        latest = result;
                    }
                    computed.mark(now, f.sensor);
                } catch (Exception | LinkageError e) {
                    modelError = R.string.lf_unavailable;
                    BridgeState.log("LumaFace model: " + e);
                    latest = null;
                    retryAt = System.nanoTime() + 5_000_000_000L;
                    try {
                        if (model != null) model.close();
                    } catch (Exception ignored) {
                    }
                    model = null;
                } finally {
                    release(f);
                }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError e) {
            modelError = R.string.lf_abort;
            BridgeState.log("LumaFace: " + e);
        } finally {
            if (model != null)
                try {
                    model.close();
                } catch (Exception ignored) {
                }
        }
    }

    /** Signal both workers first. The bridge can now release its native session before joining. */
    void stopCapture() {
        if (closed) return;
        closed = true;
        demand = false;
        latest = null;
        if (live == this) live = null;
        stopIO();
        signalDemand();
        PoseSession t = training;
        if (t != null) t.cancel();
        synchronized (queue) {
            pending = null;
            queue.notifyAll();
        }
    }

    @Override
    public void close() {
        stopCapture();
        try {
            source.join(550);
            worker.join(800);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        prefs.unregisterOnSharedPreferenceChangeListener(prefsChanged);
    }
}
