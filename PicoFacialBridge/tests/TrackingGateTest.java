package dev.pico.facialprobe;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Regression cases for main-thread power callbacks interleaved with asynchronous worker exits. */
public final class TrackingGateTest {
    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }

    private static void expect(TrackingGate.Next actual, TrackingGate.Next expected) {
        check(actual == expected, "Wanted " + expected + ", got " + actual);
    }

    public static void main(String[] args) throws Exception {
        java.util.List<byte[]> old = java.util.Arrays.asList(new byte[384], new byte[384]);
        java.util.List<byte[]> fresh = java.util.Collections.singletonList(new byte[384]);
        TrackingGate.WakeSamples samples = new TrackingGate.WakeSamples(true);
        check(samples.eyes(java.util.Collections.emptyList()).isEmpty(), "empty poll");
        check(samples.face(old).isEmpty(), "discard retained face history");
        check(samples.face(fresh) == fresh, "deliver first changed face");
        check(samples.eyes(old).isEmpty(), "drain eyes independently after face");
        check(samples.eyes(fresh) == fresh, "deliver first changed eyes");
        samples = new TrackingGate.WakeSamples(false);
        check(samples.eyes(fresh) == fresh && samples.face(fresh) == fresh, "normal startup");
        TrackingGate gate = new TrackingGate();
        expect(gate.screen(false), TrackingGate.Next.NONE);
        expect(gate.request(true, false), TrackingGate.Next.PARK);
        check(!gate.busy() && gate.requested(), "sticky restart may not capture in standby");
        expect(gate.screen(false), TrackingGate.Next.NONE);
        expect(gate.screen(true), TrackingGate.Next.START);
        expect(gate.screen(true), TrackingGate.Next.NONE);
        expect(gate.request(true, false), TrackingGate.Next.KEEP);
        expect(gate.screen(false), TrackingGate.Next.DRAIN);
        check(gate.cancelled.get(), "sleep must cancel");
        expect(gate.screen(true), TrackingGate.Next.DRAIN);
        check(gate.cancelled.get(), "wake must not revive the retiring worker");
        expect(gate.finished(true), TrackingGate.Next.START);
        check(!gate.cancelled.get(), "a failure from the retiring worker is stale");
        expect(gate.request(true, true), TrackingGate.Next.DRAIN);
        expect(gate.screen(false), TrackingGate.Next.DRAIN);
        expect(gate.finished(false), TrackingGate.Next.PARK);
        expect(gate.request(true, true), TrackingGate.Next.PARK);
        expect(gate.request(false, false), TrackingGate.Next.STOP);
        expect(gate.screen(true), TrackingGate.Next.NONE);
        check(!gate.requested() && !gate.busy(), "manual stop wins");
        expect(gate.request(true, false), TrackingGate.Next.START);
        expect(gate.finished(true), TrackingGate.Next.ERROR);
        check(!gate.requested() && !gate.busy(), "permanent error must not spin");
        expect(gate.request(true, false), TrackingGate.Next.START);
        expect(gate.screen(false), TrackingGate.Next.DRAIN);
        expect(gate.request(false, false), TrackingGate.Next.DRAIN);
        expect(gate.screen(true), TrackingGate.Next.NONE);
        expect(gate.finished(false), TrackingGate.Next.STOP);

        // A sleeping Wi-Fi radio must not delay releasing the worker.
        expect(gate.request(true, false), TrackingGate.Next.START);
        CountDownLatch waiting = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        Thread offline = new Thread(() -> {
            waiting.countDown();
            try {
                gate.awaitNetwork(15000);
                done.countDown();
            } catch (InterruptedException error) { throw new AssertionError(error); }
        });
        offline.setDaemon(true);
        offline.start();
        check(waiting.await(3, TimeUnit.SECONDS), "offline setup");
        expect(gate.screen(false), TrackingGate.Next.DRAIN);
        check(done.await(1, TimeUnit.SECONDS), "offline worker remained blocked");
        expect(gate.finished(false), TrackingGate.Next.PARK);
        for (int i = 0; i < 1000; ++i) {
            expect(gate.screen(true), TrackingGate.Next.START);
            expect(gate.screen(false), TrackingGate.Next.DRAIN);
            expect(gate.screen(true), TrackingGate.Next.DRAIN);
            expect(gate.screen(false), TrackingGate.Next.DRAIN);
            expect(gate.finished(i % 2 == 0), TrackingGate.Next.PARK);
            check(gate.cancelled.get() && !gate.busy(), "no worker after rapid toggle");
        }
        expect(gate.screen(true), TrackingGate.Next.START);
        gate.destroy();
        expect(gate.screen(false), TrackingGate.Next.NONE);
        expect(gate.request(true, true), TrackingGate.Next.NONE);
        expect(gate.finished(false), TrackingGate.Next.NONE);
        check(gate.cancelled.get() && !gate.requested(), "destroy is final");
        check(TrackingGate.retryMs(1) <= 250 && TrackingGate.retryMs(2) <= 500
                && TrackingGate.retryMs(3) < 1000 && TrackingGate.retryMs(1000) == 5000,
                "quick start followed by bounded retries");
        System.out.println("TrackingGateTest OK: 1000 rapid cycles, Wi-Fi, manual stop, race and teardown");
    }
}
