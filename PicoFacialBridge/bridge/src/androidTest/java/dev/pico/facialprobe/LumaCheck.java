package dev.pico.facialprobe;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import java.io.*;
import java.nio.*;
import java.util.*;

/**
 * Runs only on an isolated test device. All fixtures are synthetic and the generated files belong
 * exclusively to the androidTest source set.
 */
public final class LumaCheck extends Instrumentation {
    Bundle parameters;
    StringBuilder log = new StringBuilder();

    void status(String value) {
        log.append(value).append("\n");
        Log.i("LumaCheck", value);
    }

    void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }

    public void onCreate(Bundle b) {
        super.onCreate(b);
        parameters = b;
        start();
    }

    byte[][] samples = new byte[72][160000];

    void load() throws Exception {
        try (DataInputStream d =
                new DataInputStream(getContext().getAssets().open("samples.bin"))) {
            for (byte[] b : samples) d.readFully(b);
        }
    }

    void prepare(Context c) throws Exception {
        int[] map = {8, 9, 7, 1, 9, 0, 2, 9, 8};
        float[][] refs = new float[27][FastProfile.DIM];
        int[] poses = new int[27];
        for (int i = 0; i < 27; i++) {
            int b = i / 3;
            FastProfile.extract(samples[8 * b + i % 3], refs[i]);
            poses[i] = map[b];
        }
        byte[] bytes = FastProfile.fit(refs, poses).encode();
        try (FileOutputStream s = new FileOutputStream(LocalMouth.storage(c).getBaseFile())) {
            s.write(bytes);
        }
    }

    void runModel(Context c) throws Exception {
        float[] result = new float[10];
        try (PicoModel model = new PicoModel(c)) {
            long begin = System.nanoTime();
            for (int i = 0; i < samples.length; i++) {
                model.predict(samples[i], result);
                if (i == 0 || i == 70) status("ONNX " + i + " " + Arrays.toString(result));
                check(Float.isFinite(result[0]), "onnx nan");
            }
            status("Android ARM64 model mean ms=" + ((System.nanoTime() - begin) / 72e6));
        }
    }

    void runCamera(Context c) throws Exception {
        prepare(c);
        SharedPreferences p = BridgePreferences.get(c);
        p.edit()
                .putInt(LocalMouth.MODE, LocalMouth.MODEL)
                .putBoolean(LocalMouth.CONSENT, true)
                .commit();
        try (LocalMouth m = new LocalMouth(c)) {
            m.request(true);
            long start = SystemClock.elapsedRealtime();
            while (m.camera.hz(System.nanoTime()) < 10
                    && SystemClock.elapsedRealtime() - start < 8500) SystemClock.sleep(20);
            status("connected=" + m.connected + " failure=" + m.failure + " err=" + m.modelError);
            check(m.camera.hz(System.nanoTime()) > 0, "camera");
            for (int j = 0; j < 2; j++) {
                if (j == 1) {
                    p.edit().putInt(LocalMouth.MODE, LocalMouth.FAST).commit();
                    SystemClock.sleep(400);
                }
                List<byte[]> messages = new ArrayList<>();
                long prev = 0;
                long end = SystemClock.elapsedRealtime() + 4100;
                while (SystemClock.elapsedRealtime() < end) {
                    byte[] b = m.nextPacket(73, 3);
                    if (b != null) {
                        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
                        check(b.length == 72 && bb.getLong(16) > prev, "stale LFM");
                        prev = bb.getLong(16);
                        check(m.nextPacket(73, 1) == null, "no face");
                        m.sent(b);
                        check(m.nextPacket(73, 3) == null, "duplicates");
                        messages.add(b);
                    }
                    SystemClock.sleep(1);
                }
                long now = System.nanoTime();
                status(
                        "mode="
                                + m.mode
                                + " rx="
                                + m.camera.hz(now)
                                + " compute="
                                + m.computed.hz(now)
                                + " sent="
                                + m.delivered.hz(now)
                                + " cost="
                                + m.costMs
                                + " valid frames="
                                + messages.size()
                                + " err="
                                + m.modelError);
                check(messages.size() > 15, "No model output");
                try (FileOutputStream o = c.openFileOutput("wire" + j + ".bin", 0)) {
                    for (byte[] b : messages) o.write(b);
                }
            }
            m.request(false);
            SystemClock.sleep(500);
            check(m.latest == null, "disabled stale");
            m.request(true);
            SystemClock.sleep(1450);
            status("resume=" + m.camera.hz(System.nanoTime()));
            check(m.camera.hz(System.nanoTime()) > 1, "reconnect");
        }
    }

    void runGuide(Context c) throws Exception {
        SharedPreferences p = BridgePreferences.get(c);
        p.edit().clear().putInt(LocalMouth.MODE, LocalMouth.BASE).commit();
        LocalMouth.storage(c).delete();
        try (LocalMouth m = new LocalMouth(c)) {
            m.request(true);
            Activity a =
                    startActivitySync(
                            new Intent(c, LumaActivity.class)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity b =
                    startActivitySync(
                            new Intent(c, TuneActivity.class)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            PoseSession s = m.training;
            check(s != null, "session");
            int prev = -1;
            long deadline = SystemClock.elapsedRealtime() + 135000;
            while (!s.complete && !s.cancelled && SystemClock.elapsedRealtime() < deadline) {
                if (s.step != prev) {
                    prev = s.step;
                    status("step " + prev);
                    try (FileOutputStream file = c.openFileOutput("target", 0)) {
                        file.write(prev);
                    }
                }
                check(s.problem == PoseSession.Problem.NONE, s.problem.toString());
                SystemClock.sleep(15);
            }
            check(s.complete, "wizard not complete " + m.failure + " " + m.modelError);
            SystemClock.sleep(850);
            check(LocalMouth.hasProfile(c), "file missing");
            check(m.mode == LocalMouth.FAST, "mode");
            byte[] saved = LocalMouth.storage(c).readFully();
            check(FastProfile.parse(saved).valid == 639, "invalid saved profile");
            status("guided session saved and decoded");
            runOnMainSync(b::finish);
            SystemClock.sleep(400);
            for (int i = 0; i < 17; i++) {
                try (FileOutputStream file = c.openFileOutput("target", 0)) {
                    file.write(i + 17);
                }
                SystemClock.sleep(i == 8 ? 1300 : 200);
                MouthMath.Result v = m.latest;
                check(v != null && v.valid == 639, "valid result, step=" + i);
                float[] target = FastProfile.label(i);
                for (int j = 0; j < 10; j++)
                    check(
                            Math.abs(v.values[j] - target[j]) < .24,
                            "prediction " + i + " " + j + " got " + Arrays.toString(v.values));
            }
            status(
                    "all 17 held-out synthetic patterns match. Camera="
                            + m.camera.hz(System.nanoTime())
                            + " compute="
                            + m.computed.hz(System.nanoTime())
                            + " cost="
                            + m.costMs);
            runOnMainSync(a::finish);
            SystemClock.sleep(200);
            check(m.training == null, "guide closed");
            m.erase();
            check(!LocalMouth.hasProfile(c), "delete");
        }
    }

    static byte[] eye(long time) {
        ByteBuffer b = TrackingData.bytes(new byte[200]);
        for (int i = 0; i < 3; i++) {
            b.putInt(i * 4, 0x906);
            b.putFloat(56 + 12 * i, 1);
        }
        b.putFloat(84, .6f);
        b.putFloat(88, .93f);
        b.putFloat(92, 43.5f);
        b.putFloat(96, 48.5f); // PICO supplies tenths of a millimeter.
        b.putLong(168, time);
        return b.array();
    }

    static byte[] face(long time) {
        ByteBuffer b = TrackingData.bytes(new byte[384]);
        b.putLong(0, time);
        b.putFloat(8 + 7 * 4, .62f);
        b.putFloat(8 + 28 * 4, .31f);
        b.putFloat(8 + 38 * 4, .07f);
        b.putFloat(8 + 31 * 4, .25f);
        b.putFloat(8 + 51 * 4, .08f);
        b.putFloat(296, 1);
        b.putFloat(300, 1);
        b.putInt(220, 1);
        b.putInt(224, 1);
        b.putInt(228, 0x31495045);
        b.putInt(232, 2);
        b.putInt(236, 7);
        b.putLong(240, time);
        b.putLong(248, time);
        return b.array();
    }

    void runTransport(Context c, boolean usb) throws Exception {
        prepare(c);
        SharedPreferences p = BridgePreferences.get(c);
        p.edit().clear().putInt(LocalMouth.MODE, LocalMouth.FAST).commit();
        BridgeTransport.NetworkBinder binder =
                new BridgeTransport.NetworkBinder() {
                    public BridgeTransport.BindResult bind(
                            java.net.DatagramSocket sock, String ifaceName) {
                        return BridgeTransport.BindResult.ipOnly(0L, null);
                    }

                    public long handleFor(String iface) {
                        return 0;
                    }
                };
        try (LocalMouth m = new LocalMouth(c);
                BridgeTransport tr =
                        usb
                                ? BridgeTransport.usb(19030, this::status)
                                : new BridgeTransport(
                                        9030, "239.255.255.250", binder, this::status)) {
            BridgeTransport.SyncResult sync =
                    tr.sync(
                            usb
                                    ? Collections.singletonList(BridgeNetwork.USB)
                                    : BridgeNetwork.discover(),
                            true);
            BridgeState.network = BridgeNetwork.snapshot(sync.operational);
            BridgeState.mode = TrackingMode.detect(true, true, "on", "dual");
            PeerProtocol peer = new PeerProtocol();
            FramePump pump = new FramePump();
            pump.keepPerEyeGaze = true;
            OutputStatus.Accumulator out = new OutputStatus.Accumulator();
            BridgeTransport.Inbound remote = null;
            long deadline = SystemClock.elapsedRealtime() + 15000, base = 0;
            int sent = 0, n = 0;
            m.request(true);
            Activity a =
                    startActivitySync(
                            new Intent(c, LumaActivity.class)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            status("Listening " + sync.interfaceSummary);
            while (SystemClock.elapsedRealtime() < deadline) {
                for (BridgeTransport.Inbound in : tr.poll(1)) {
                    if (!BridgeTransport.routePermits(
                            peer.connected(), remote == null ? null : remote.route, in.route))
                        continue;
                    if (!peer.receivePinned(
                            in.sender.toString(), in.data, SystemClock.elapsedRealtime())) continue;
                    remote = in;
                    if (!peer.connected()) break;
                    if (peer.takeDiscovery())
                        tr.send(
                                in.route,
                                TrackingMode.advertise(BridgeState.mode).getBytes("US-ASCII"),
                                in.sender);
                    if (peer.takeSubscriptionReply()) {
                        peer.updateSelection(3, SystemClock.elapsedRealtimeNanos());
                        tr.send(in.route, peer.acknowledgement(), in.sender);
                        pump.epoch = peer.epoch();
                        BridgeState.client = in.sender.toString();
                        BridgeState.outputs = out.snapshot(3, 3, 3, peer.epoch(), true);
                        if (base == 0) {
                            base = SystemClock.elapsedRealtimeNanos();
                            deadline = SystemClock.elapsedRealtime() + 7000;
                        }
                        status("subscribed mask=" + peer.effectiveMask(3));
                    }
                }
                if (remote == null || !peer.subscribed()) continue;
                BridgeTransport.Inbound dest = remote;
                long now = SystemClock.elapsedRealtimeNanos();
                if (now >= base + n * 1_000_000_000L / 90) {
                    n++;
                    List<byte[]> eyes = Collections.singletonList(eye(now)),
                            faces = Collections.singletonList(face(now));
                    m.observe(eyes, faces);
                    pump.accept(
                            eyes,
                            faces,
                            now,
                            packet -> tr.send(dest.route, packet, dest.sender, true));
                }
                byte[] sample = m.nextPacket(peer.epoch(), 3);
                if (pump.faceValid(now)
                        && sample != null
                        && tr.send(dest.route, sample, dest.sender, true)) {
                    m.sent(sample);
                    sent++;
                }
            }
            long now = System.nanoTime();
            status(
                    "camera="
                            + m.camera.hz(now)
                            + " eye="
                            + m.eyeHz.hz(now)
                            + " native="
                            + m.faceHz.hz(now)
                            + " comp="
                            + m.computed.hz(now)
                            + " LFM1="
                            + m.delivered.hz(now));
            status("sent=" + sent + " eye+face=" + n);
            check(sent > 360 && n >= 500, "expected packets " + m.failure);
            runOnMainSync(a::finish);
        }
    }

    public void onStart() {
        Bundle result = new Bundle();
        try {
            Context c = getTargetContext();
            load();
            if (parameters.getString("test", "").equals("model")) runModel(c);
            else if (parameters.getString("test", "").equals("guide")) runGuide(c);
            else if (parameters.getString("test", "").equals("usb")) runTransport(c, true);
            else if (parameters.getString("test", "").equals("udp")) runTransport(c, false);
            else runCamera(c);
            result.putString("result", log.toString() + "OK");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable e) {
            result.putString("result", log.toString() + Log.getStackTraceString(e));
            finish(1, result);
        }
    }
}
