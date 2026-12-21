package dev.pico.facialprobe;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.OsConstants;
import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class BridgeService extends Service {
    static final String START = "dev.pico.bridge.START", STOP = "dev.pico.bridge.STOP", RESTART = "dev.pico.bridge.RESTART";
    /** The mode advert goes out on connect, whenever the detected mode changes, and at least this often as a keep-alive. */
    private static final long ADVERT_KEEPALIVE_MS = 10000L;
    private static final long SUBSCRIPTION_WARN_MS = 3000L;
    private static final long CONTROL_RETRY_MS = 1500L;
    private static final long GAZE_DELIVERY_FRESH_MS = 500L;
    private static final long PERIODIC_NET_RECONCILE_MS = 10000L;
    private static final String MULTICAST_HOST = "239.255.255.250";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final TrackingGate gate = new TrackingGate();
    private final AtomicBoolean cancel = gate.cancelled;
    private HeadsetPower headset;
    // The panel keeps the CPU awake during normal use. This bounded guard only lets
    // us finish closing the two independent camera consumers across an OFF broadcast.
    private PowerManager.WakeLock cleanupGuard;
    private boolean destroyed;
    private long pauseAt, resumeAt;
    // Worker-owned, transient only. A PC STOP must continue to park local capture after
    // display wake. An explicit Start still allows on-device preview and calibration.
    private boolean waitingForPeer;
    private SharedPreferences prefs;
    private volatile int transmitMask = 3;
    private volatile boolean transmitGaze = true;
    // Main-thread owned notification state to prevent worker/UI races and phase mismatches.
    private String lastNotificationText = "";
    private BridgeStatusPolicy.Phase notifPhase = BridgeStatusPolicy.Phase.STARTING;
    private String notifClient = "";
    private int notifNoticeMask;
    private final Object transmissionLock = new Object();
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsChanged = (preferences, key) -> {
        if (BridgePreferences.EYE.equals(key) || BridgePreferences.FACE.equals(key)) {
            synchronized (transmissionLock) {
                transmitMask = BridgePreferences.selection(preferences);
                BridgeState.rates.reset();
            }
            BridgeState.log("TRANSMISSION eye=" + ((transmitMask & 1) != 0) + " face=" + ((transmitMask & 2) != 0));
        } else if (BridgePreferences.GAZE.equals(key)) {
            synchronized (transmissionLock) {
                transmitGaze = BridgePreferences.gazeEnabled(preferences);
                BridgeState.gazeRates.reset();
            }
            BridgeState.log("TRANSMISSION_GAZE enabled=" + transmitGaze);
        } else if (BridgePreferences.USB_ONLY.equals(key) && gate.requested()) {
            // The worker closes its listener before launch() re-reads the latest preference.
            apply(gate.request(true, true));
        } else if (BridgePreferences.LANGUAGE.equals(key) || LumaLanguage.KEY.equals(key)) {
            main.post(() -> {
                updateChannel();
                lastNotificationText = "";
                if (!destroyed && gate.requested()) postNotificationOnMain();
            });
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        prefs = BridgePreferences.get(this);
        transmitMask = BridgePreferences.selection(prefs);
        transmitGaze = BridgePreferences.gazeEnabled(prefs);
        cleanupGuard = getSystemService(PowerManager.class).newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK, "LumaFace:cleanup");
        cleanupGuard.setReferenceCounted(false);
        headset = new HeadsetPower(this, main, this::screenChanged);
        prefs.registerOnSharedPreferenceChangeListener(settingsChanged);
        updateChannel();
    }
    private void updateChannel() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("tracking", LumaLanguage.wrap(this).getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        String action = intent == null ? START : intent.getAction();
        startForeground(1, buildNotification(notificationText(LumaLanguage.wrap(this))));
        boolean enable = intent == null ? prefs.getBoolean("wanted", false) : !STOP.equals(action);
        prefs.edit().putBoolean("wanted", enable).apply();
        // A sticky restart must sample the display before starting either camera.
        if (enable) headset.sample();
        apply(gate.request(enable, RESTART.equals(action)));
        return enable ? START_STICKY : START_NOT_STICKY;
    }

    private void screenChanged(boolean awake) {
        TrackingGate.Next next = gate.screen(awake);
        if (next == TrackingGate.Next.NONE) return;
        long now = SystemClock.elapsedRealtime();
        if (awake) {
            resumeAt = now;
            BridgeState.lastWakeMs = -1;
            BridgeState.log("POWER wake");
        } else {
            if (gate.busy()) {
                pauseAt = now;
                cleanupGuard.acquire(2000L);
            }
            resumeAt = 0;
            BridgeState.log("POWER sleep");
        }
        apply(next);
    }

    /** Serialize all exits and restarts. A wake while draining is remembered by the gate. */
    private void apply(TrackingGate.Next next) {
        switch (next) {
            case START:
                BridgeState.power = resumeAt == 0 ? BridgeState.Power.STARTING : BridgeState.Power.WAKING;
                launch();
                break;
            case DRAIN:
                BridgeState.power = !gate.requested() ? BridgeState.Power.STOPPING
                        : gate.asleep() ? BridgeState.Power.SLEEPING
                        : resumeAt != 0 ? BridgeState.Power.WAKING : BridgeState.Power.STARTING;
                postNotificationOnMain();
                break;
            case PARK:
                BridgeState.power = BridgeState.Power.SLEEPING;
                BridgeState.status = R.string.status_paused;
                BridgeState.detail = R.string.lf_sleep_detail;
                BridgeState.error = "";
                BridgeState.client = "";
                BridgeState.clientMessage = R.string.client_none;
                postNotificationOnMain();
                break;
            case ERROR:
                BridgeState.power = BridgeState.Power.STOPPED;
                prefs.edit().putBoolean("wanted", false).apply();
                stopForeground(true);
                stopSelf();
                break;
            case STOP:
                stopNow();
                break;
            default:
                break;
        }
    }

    private String notificationText(Context localized) {
        if (gate.requested() && gate.asleep()) return localized.getString(R.string.lf_sleep_detail);
        if (BridgeState.power == BridgeState.Power.WAIT_NETWORK) return localized.getString(R.string.lf_network_wait);
        if (BridgeState.power == BridgeState.Power.WAKING) return localized.getString(R.string.lf_waking);
        switch (notifPhase) {
            case RETRY_TRACKING_SETTINGS:
            case RETRY_UNSUPPORTED:
            case RETRY_GENERIC:
                return localized.getString(R.string.notification_error);
            case PAUSED_LOCAL:
                return localized.getString(R.string.notification_paused);
            case PAUSED_ENHANCE_DISABLED:
                if ((notifNoticeMask & 2) != 0) return localized.getString(R.string.notification_paused_enhance_face);
                return localized.getString(R.string.notification_paused_enhance);
            case PAUSED_NO_COMMON:
                return localized.getString(R.string.notification_paused_no_common);
            case PAUSED_GAZE_EYE_OFF:
                return localized.getString(R.string.notification_paused_gaze_eye_off);
            case STANDBY_DISCOVERY:
            case STANDBY_WAITING:
                return localized.getString(R.string.notification_waiting);
            case RUNNING_SEND_ERROR:
                return localized.getString(R.string.notification_send_recovering);
            case RUNNING_AWAITING_SUB:
                return notifClient.isEmpty() ? localized.getString(R.string.notification_active)
                        : localized.getString(R.string.notification_awaiting_sub, notifClient);
            case RUNNING_STREAMING:
                if (!notifClient.isEmpty()) {
                    if (notifNoticeMask == 3) return localized.getString(R.string.notification_connected_enhance_both, notifClient);
                    if (notifNoticeMask == 1) return localized.getString(R.string.notification_connected_enhance_eye, notifClient);
                    if (notifNoticeMask == 2) return localized.getString(R.string.notification_connected_enhance_face, notifClient);
                    return localized.getString(R.string.notification_connected, notifClient);
                }
                return localized.getString(R.string.notification_active);
            case RUNNING_GAZE_STREAMING:
            case RUNNING_GAZE_ONLY_AVATAR_NO_COMMON:
                return localized.getString(R.string.notification_gaze);
            case RUNNING_GAZE_ONLY_AVATAR_ENHANCE_DISABLED:
                return localized.getString(R.string.notification_gaze_avatar_enhance_face);
            case RUNNING_GAZE_WAITING:
                return localized.getString(R.string.notification_gaze_waiting);
            default:
                return localized.getString(R.string.notification_active);
        }
    }
    private Notification buildNotification(String text) {
        Context localized = LumaLanguage.wrap(this);
        lastNotificationText = text;
        Intent openIntent = new Intent(this, LumaActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, BridgeService.class).setAction(STOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "tracking").setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("LumaFace").setContentText(text)
                .setOngoing(true).setContentIntent(open).addAction(android.R.drawable.ic_media_pause, localized.getString(R.string.stop), stop).build();
    }
    private void postNotificationOnMain() {
        if (destroyed || !gate.requested()) return;
        String text = notificationText(LumaLanguage.wrap(this));
        if (text.equals(lastNotificationText)) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.notify(1, buildNotification(text));
    }
    private void scheduleNotification(BridgeStatusPolicy.Phase phase, String client, int noticeMask) {
        main.post(() -> {
            if (destroyed || !gate.requested() || cancel.get()) return;
            notifPhase = phase;
            notifClient = client == null ? "" : client;
            notifNoticeMask = noticeMask;
            postNotificationOnMain();
        });
    }
    private void launch() {
        final long wakingSince = resumeAt;
        resumeAt = 0;
        BridgeState.claimServiceNetwork();
        BridgeState.claimServiceMode();
        BridgeState.status = R.string.status_starting; BridgeState.detail = R.string.detail_connecting; BridgeState.error = "";
        BridgeState.client = ""; BridgeState.clientMessage = R.string.client_none;
        BridgeState.peerAwaitingSub = false; BridgeState.avatarSendFailing = false;
        BridgeState.packets = BridgeState.eyeFrames = BridgeState.faceFrames = BridgeState.ringOverruns = BridgeState.gazePackets = 0;
        BridgeState.rates.reset();
        BridgeState.gazeRates.reset();
        BridgeState.expressions = ExpressionStatus.empty();
        BridgeState.nativeEye = NativeEyeStatus.empty(); BridgeState.outputs = OutputStatus.empty();
        scheduleNotification(BridgeStatusPolicy.Phase.STARTING, "", 0);
        new Thread(() -> {
            boolean failed = false;
            try { runBridge(wakingSince); }
            catch (Exception | LinkageError e) {
                if (!cancel.get()) {
                    failed = true;
                    BridgeState.status = R.string.status_error;
                    BridgeState.detail = errorDetailFor(BridgeStatusPolicy.classify(e));
                    BridgeState.error = e.toString();
                    BridgeState.log("ERROR " + e);
                }
            } finally {
                BridgeState.releaseServiceNetwork();
                BridgeState.releaseServiceMode();
                final boolean finalFailed = failed;
                final long closedAt = SystemClock.elapsedRealtime();
                main.post(() -> {
                    if (destroyed) return;
                    if (pauseAt != 0) {
                        BridgeState.lastSleepMs = Math.max(0, closedAt - pauseAt);
                        BridgeState.log("POWER drained ms=" + BridgeState.lastSleepMs);
                        pauseAt = 0;
                        if (cleanupGuard.isHeld()) cleanupGuard.release();
                    }
                    apply(gate.finished(finalFailed));
                });
            }
        }, "PicoFacialBridge").start();
    }

    private static int errorDetailFor(BridgeStatusPolicy.ErrorKind kind) {
        switch (kind) {
            case NO_NETWORK: return R.string.detail_no_network;
            case PORT_IN_USE: return R.string.detail_port_in_use;
            case PERMISSION: return R.string.detail_permission;
            case UNSUPPORTED_FIRMWARE: return R.string.detail_unsupported;
            case TRACKING_START_FAILED: return R.string.detail_retry_tracking;
            default: return R.string.detail_error;
        }
    }

    private static void seedInterfaceNetworks(ConnectivityManager connectivity, Map<String, Network> ifaceNetworks,
                                              Map<Network, String> networkIfaces) {
        if (connectivity == null) return;
        try {
            @SuppressWarnings("deprecation")
            Network[] all = connectivity.getAllNetworks();
            if (all == null) return;
            java.util.HashMap<String, Network> freshIfaces = new java.util.HashMap<>();
            java.util.HashMap<Network, String> freshNetworks = new java.util.HashMap<>();
            for (Network net : all) {
                NetworkCapabilities caps = connectivity.getNetworkCapabilities(net);
                if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue;
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue;
                LinkProperties props = connectivity.getLinkProperties(net);
                if (props != null && props.getInterfaceName() != null) {
                    freshIfaces.put(props.getInterfaceName(), net);
                    freshNetworks.put(net, props.getInterfaceName());
                }
            }
            ifaceNetworks.keySet().retainAll(freshIfaces.keySet());
            ifaceNetworks.putAll(freshIfaces);
            networkIfaces.keySet().retainAll(freshNetworks.keySet());
            networkIfaces.putAll(freshNetworks);
        } catch (RuntimeException ignored) {}
    }

    private static boolean hasActiveVpn(ConnectivityManager connectivity) {
        if (connectivity == null) return false;
        try {
            @SuppressWarnings("deprecation")
            Network[] all = connectivity.getAllNetworks();
            if (all == null) return false;
            for (Network net : all) {
                NetworkCapabilities caps = connectivity.getNetworkCapabilities(net);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
            }
        } catch (RuntimeException ignored) {}
        return false;
    }

    static boolean isBindPermissionDenied(Throwable error) {
        Throwable cur = error;
        for (int depth = 0; cur != null && depth < 8; depth++, cur = cur.getCause()) {
            if (cur instanceof ErrnoException && ((ErrnoException) cur).errno == OsConstants.EPERM) {
                return true;
            }
        }
        return BridgeTransport.hasEpermMessage(error);
    }

    private boolean sendControl(BridgeTransport transport, BridgeTransport.RouteId route, byte[] payload, InetSocketAddress target,
                                long now, long[] lastSendErrorLog, AtomicBoolean networkDirty, AtomicBoolean forceRejoin,
                                BridgeStatusPolicy.SendFailureTracker failures) {
        try {
            transport.send(route, payload, target);
            failures.recordControlSuccess();
            return true;
        } catch (IOException error) {
            failures.recordControlFailure(now);
            networkDirty.set(true);
            forceRejoin.set(true);
            if (now - lastSendErrorLog[0] >= 5000) {
                lastSendErrorLog[0] = now;
                BridgeState.log("AVATAR_SEND_FAILED " + error);
            }
            return false;
        }
    }

    /** Called only by the worker. Park before acquiring any lock, opening the camera or listening.
     * Watch only physical LANs. A slow fallback also covers interfaces outside ConnectivityManager. */
    private List<BridgeNetwork.Active> awaitLan(ConnectivityManager connectivity) throws Exception {
        List<BridgeNetwork.Active> available = discoverLan();
        if (!available.isEmpty() || cancel.get()) return available;
        BridgeState.publishServiceNetwork(BridgeNetwork.Snapshot.EMPTY);
        BridgeState.log("POWER waiting for LAN");
        main.post(() -> {
            if (destroyed || cancel.get()) return;
            BridgeState.power = BridgeState.Power.WAIT_NETWORK;
            BridgeState.status = R.string.status_waiting;
            BridgeState.detail = R.string.lf_network_detail;
            postNotificationOnMain();
        });
        ConnectivityManager.NetworkCallback listener = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) { gate.signalNetwork(); }
            @Override public void onLinkPropertiesChanged(Network n, LinkProperties p) { gate.signalNetwork(); }
        };
        boolean registered = false;
        try {
            if (connectivity != null) {
                try {
                    connectivity.registerNetworkCallback(physicalLan(), listener);
                    registered = true;
                } catch (RuntimeException e) {
                    BridgeState.log("LAN recovery using interface checks");
                }
            }
            int delay = 150;
            while (!cancel.get()) {
                // Check after registering too, so no event can be missed during setup.
                available = discoverLan();
                if (!available.isEmpty()) break;
                gate.awaitNetwork(delay);
                delay = Math.min(delay * 2, registered ? 5000 : 1500);
            }
            return available;
        } finally {
            if (registered) unregister(connectivity, listener);
        }
    }

    private static List<BridgeNetwork.Active> discoverLan() {
        try { return BridgeNetwork.discover(); }
        catch (java.net.SocketException transientChange) { return Collections.emptyList(); }
    }

    private static NetworkRequest physicalLan() {
        return new NetworkRequest.Builder()
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build();
    }

    private static void unregister(ConnectivityManager connectivity, ConnectivityManager.NetworkCallback callback) {
        try { connectivity.unregisterNetworkCallback(callback); } catch (RuntimeException ignored) {}
    }

    private void runBridge(long wakingSince) throws Exception {
        for (String p : new String[]{"com.picovr.permission.EYE_TRACKING", "com.picovr.permission.FACE_TRACKING"}) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) throw new SecurityException("Grant permission in app: " + p);
        }
        boolean usbOnly = BridgePreferences.usbOnly(prefs);
        ConnectivityManager connectivity = usbOnly ? null : getSystemService(ConnectivityManager.class);
        List<BridgeNetwork.Active> interfaces = usbOnly ? Collections.singletonList(BridgeNetwork.USB) : awaitLan(connectivity);
        if (cancel.get()) return;
        main.post(() -> {
            if (destroyed || cancel.get()) return;
            BridgeState.power = BridgeState.Power.TRACKING;
            // A fast worker may already have published live status.
            if (BridgeState.detail == R.string.lf_network_detail) {
                BridgeState.status = R.string.status_starting;
                BridgeState.detail = R.string.detail_connecting;
            }
            postNotificationOnMain();
        });
        BridgeState.log("BEGIN uid=" + android.os.Process.myUid() + " pid=" + android.os.Process.myPid() + " no OpenXR session");
        TrackingSession session = new TrackingSession(BridgeState::log);
        BridgeTransport transport = null;
        WifiManager.MulticastLock multicast = null;
        ConnectivityManager.NetworkCallback networkCallback = null;
        final Map<String, Network> ifaceNetworks = new ConcurrentHashMap<>();
        final Map<Network, String> networkIfaces = new ConcurrentHashMap<>();
        final AtomicBoolean networkDirty = new AtomicBoolean(false);
        final AtomicBoolean forceRejoin = new AtomicBoolean(false);
        DeliveryLedger ledger = null;
        final XDeliveryStats xDelivery = new XDeliveryStats();
        boolean avatarDisconnected = wakingSince != 0 && waitingForPeer;
        boolean active = false, captureWanted = !avatarDisconnected;
        TrackingGate.WakeSamples samples = new TrackingGate.WakeSamples(wakingSince != 0);
        LocalMouth mouth = new LocalMouth(this);
        try {
            if (cancel.get()) return;
            if (!usbOnly) {
                multicast = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createMulticastLock("PicoFacialBridge:discovery");
                multicast.setReferenceCounted(false); multicast.acquire();
                seedInterfaceNetworks(connectivity, ifaceNetworks, networkIfaces);
            }
            BridgeTransport.NetworkBinder binder = new BridgeTransport.NetworkBinder() {
                @Override public BridgeTransport.BindResult bind(DatagramSocket sock, String ifaceName) throws IOException {
                    Network androidNet = ifaceNetworks.get(ifaceName);
                    if (androidNet != null) {
                        long handle = androidNet.getNetworkHandle();
                        try {
                            androidNet.bindSocket(sock);
                            return BridgeTransport.BindResult.bound(handle);
                        } catch (IOException e) {
                            if (isBindPermissionDenied(e)) {
                                return BridgeTransport.BindResult.ipOnly(handle,
                                        "vpn=" + hasActiveVpn(connectivity) + " error=" + e);
                            }
                            throw e;
                        }
                    }
                    // Wi-Fi is always ConnectivityManager-managed; on a multi-network headset wait for
                    // its Network object rather than advertising an unbound channel on that interface.
                    if (connectivity != null && ifaceName != null
                            && ifaceName.toLowerCase(java.util.Locale.ROOT).startsWith("wlan")
                            && !ifaceNetworks.isEmpty()) {
                        throw new IOException("Android Network pending for " + ifaceName);
                    }
                    return BridgeTransport.BindResult.ipOnly(0L, null);
                }
                @Override public long handleFor(String ifaceName) {
                    Network androidNet = ifaceNetworks.get(ifaceName);
                    return androidNet != null ? androidNet.getNetworkHandle() : 0L;
                }
            };
            transport = usbOnly ? BridgeTransport.usb(BridgeNetwork.USB_PORT, BridgeState::log)
                    : new BridgeTransport(BridgeNetwork.PORT, MULTICAST_HOST, binder, BridgeState::log);
            BridgeTransport.SyncResult initialSync = transport.sync(interfaces, true);
            BridgeState.publishServiceNetwork(BridgeNetwork.snapshot(initialSync.operational));
            if (!initialSync.allHealthy) networkDirty.set(true);
            if (connectivity != null) {
                networkCallback = new ConnectivityManager.NetworkCallback() {
                    private void record(Network network, LinkProperties props) {
                        if (props != null && props.getInterfaceName() != null) {
                            String prev = networkIfaces.put(network, props.getInterfaceName());
                            if (prev != null && !prev.equals(props.getInterfaceName())) ifaceNetworks.remove(prev, network);
                            ifaceNetworks.put(props.getInterfaceName(), network);
                        }
                    }
                    @Override public void onAvailable(Network network) {
                        try { record(network, connectivity.getLinkProperties(network)); } catch (RuntimeException ignored) {}
                        networkDirty.set(true);
                    }
                    @Override public void onLost(Network network) {
                        String prev = networkIfaces.remove(network);
                        if (prev != null) ifaceNetworks.remove(prev, network);
                        networkDirty.set(true);
                        forceRejoin.set(true);
                    }
                    @Override public void onLinkPropertiesChanged(Network network, LinkProperties linkProperties) {
                        record(network, linkProperties);
                        networkDirty.set(true);
                    }
                };
                try {
                    connectivity.registerNetworkCallback(physicalLan(), networkCallback);
                } catch (RuntimeException e) {
                    networkCallback = null;
                    BridgeState.log("NET_CALLBACK_UNAVAILABLE " + e);
                }
            }
            BridgeState.udp = true; BridgeState.client = ""; BridgeState.clientMessage = R.string.client_none;
            BridgeState.peerAwaitingSub = false; BridgeState.avatarSendFailing = false;
            BridgeState.gazeClient = ""; BridgeState.gazePackets = 0; BridgeState.gazeRates.reset();
            BridgeState.packets = BridgeState.eyeFrames = BridgeState.faceFrames = 0;
            BridgeState.ringOverruns = 0;
            BridgeState.log(usbOnly ? "TCP listening " + BridgeState.address : "UDP listening " + BridgeState.address + " multicast=" + MULTICAST_HOST
                    + " interfaces=" + initialSync.interfaceSummary);
            PeerProtocol peer = new PeerProtocol();
            GazeSubscription gaze = new GazeSubscription();
            GazeStatus.Link gazeLink = GazeStatus.Link.WAITING;
            String gazeError = "";
            long nextGazeUi = 0;
            BridgeState.gaze = GazeStatus.idle(gazeLink);
            InetSocketAddress endpoint = null;
            InetSocketAddress gazeEndpoint = null;
            BridgeTransport.RouteId peerRoute = BridgeTransport.RouteId.AMBIGUOUS;
            BridgeTransport.RouteId gazeRoute = BridgeTransport.RouteId.AMBIGUOUS;
            refreshMode();
            long nextStart = 0, nextLog = 0, nextAdvert = 0, nextModeCheck = 0;
            long nextNetworkRefresh = initialSync.allHealthy ? 0 : SystemClock.elapsedRealtime() + 3000;
            long nextPeriodicReconcile = SystemClock.elapsedRealtime() + PERIODIC_NET_RECONCILE_MS;
            long reportedOverruns = 0, peerConnectedSince = 0, nextSubAckRetry = 0, nextPingRetry = 0, lastGazeSendMs = 0;
            int startFailures = 0;
            boolean measuringWake = wakingSince != 0 && !avatarDisconnected;
            boolean pendingSubAckRetry = false, pendingPingRetry = false;
            BridgeStatusPolicy.SendFailureTracker sendFailures = new BridgeStatusPolicy.SendFailureTracker();
            BridgeStatusPolicy.Phase lastNotifPhase = BridgeStatusPolicy.Phase.STARTING;
            String lastNotifClient = "";
            int lastNotifNoticeMask = -1;
            final long[] lastAvatarSendErrorLog = {0};
            int lastSelection = transmitMask;
            int lastPrimarySelection = transmitMask;
            int lastMorphologySelection = BridgeState.mode.morphologyMask(transmitMask);
            boolean lastEyeExprBlocked = BridgeState.mode.eyeBlocked;
            FramePump pump = new FramePump();
            FramePump observedPump = null;
            ExpressionStatus.Accumulator expressions = new ExpressionStatus.Accumulator();
            NativeEyeStatus.Accumulator nativeEye = new NativeEyeStatus.Accumulator();
            final OutputStatus.Accumulator outputs = new OutputStatus.Accumulator();
            long lastEyeFresh = SystemClock.elapsedRealtime(), lastMorphologyFresh = lastEyeFresh;
            String startError = null;
            BridgeStatusPolicy.ErrorKind startErrorKind = BridgeStatusPolicy.ErrorKind.NONE;
            while (!cancel.get()) {
                long now = SystemClock.elapsedRealtime();
                if (!usbOnly && now >= nextPeriodicReconcile) {
                    // Reconcile USB/non-callback interfaces even when NetworkCallback is active.
                    networkDirty.set(true);
                    nextPeriodicReconcile = now + PERIODIC_NET_RECONCILE_MS;
                }
                if (!usbOnly && (networkDirty.get() || transport.needsSync()) && now >= nextNetworkRefresh) {
                    networkDirty.set(false);
                    boolean rejoin = forceRejoin.getAndSet(false);
                    try {
                        seedInterfaceNetworks(connectivity, ifaceNetworks, networkIfaces);
                        List<BridgeNetwork.Active> refreshed = BridgeNetwork.discover();
                        BridgeTransport.SyncResult synced = transport.sync(refreshed, rejoin);
                        BridgeNetwork.Snapshot nextSnap = BridgeNetwork.snapshot(synced.operational);
                        boolean changed = !nextSnap.endpoints.equals(BridgeState.address);
                        BridgeState.publishServiceNetwork(nextSnap);
                        if (nextSnap.isEmpty()) {
                            if (changed) BridgeState.log("NETWORK_LOST waiting for LAN recovery");
                            networkDirty.set(true);
                            forceRejoin.set(true);
                            nextNetworkRefresh = now + 3000;
                        } else {
                            if (changed) {
                                BridgeState.log("NETWORK_CHANGED " + nextSnap.endpoints
                                        + " interfaces=" + synced.interfaceSummary);
                            }
                            if (!synced.allHealthy) {
                                networkDirty.set(true);
                                nextNetworkRefresh = now + 3000;
                            } else {
                                nextNetworkRefresh = now + 2000;
                            }
                        }
                        // Confirmed loss or network-handle replacement of a consumer's route evicts only that consumer.
                        if (endpoint != null && !transport.hasRoute(peerRoute)) {
                            finishLedger(ledger, "ROUTE_LOST"); ledger = null;
                            peer.clear(); endpoint = null; peerRoute = BridgeTransport.RouteId.AMBIGUOUS; captureWanted = false;
                            avatarDisconnected = true; peerConnectedSince = 0;
                            sendFailures.reset(); pendingSubAckRetry = false; pendingPingRetry = false;
                            BridgeState.client = ""; BridgeState.clientMessage = R.string.client_route_lost;
                            BridgeState.rates.reset();
                            BridgeState.log("AVATAR_PEER_ROUTE_LOST");
                        }
                        if (gazeEndpoint != null && !transport.hasRoute(gazeRoute)) {
                            gaze.clear(); gazeEndpoint = null; gazeRoute = BridgeTransport.RouteId.AMBIGUOUS; lastGazeSendMs = 0;
                            BridgeState.gazeClient = ""; BridgeState.gazeRates.reset();
                            gazeLink = GazeStatus.Link.FAILED; gazeError = "Local LAN route lost"; nextGazeUi = 0;
                            BridgeState.log("GAZE_ROUTE_LOST");
                        }
                    } catch (IOException e) {
                        networkDirty.set(true);
                        forceRejoin.set(true);
                        nextNetworkRefresh = now + 3000;
                    }
                }
                // Refresh enhancement/channel mode BEFORE computing selections, updating epochs, or sending ACKs
                // so every negotiation and packet in this iteration uses one consistent immutable snapshot.
                if (now >= nextModeCheck) {
                    TrackingMode.Info prevMode = BridgeState.mode;
                    if (refreshMode()) {
                        nextAdvert = 0; pump = new FramePump(); BridgeState.rates.reset();
                        if (!prevMode.sameNativeMode(BridgeState.mode)) {
                            gaze.resetSource(SystemClock.elapsedRealtimeNanos());
                            lastEyeFresh = now;
                        }
                        lastMorphologyFresh = now;
                    }
                    nextModeCheck = now + 1000;
                }
                final TrackingMode.Info currentMode = BridgeState.mode;
                final int rawLocalSelection = transmitMask;
                final boolean localGazeEnabled = transmitGaze;
                final int enhanceBlockedMask = currentMode.enhanceBlockedMask();
                final int enhanceNoticeMask = currentMode.enhanceNoticeMask();
                final int localSelection = rawLocalSelection & ~enhanceBlockedMask;
                gaze.updateSelection(localGazeEnabled, SystemClock.elapsedRealtimeNanos());
                // Process complete frames before handling a TCP disconnect from the same poll.
                List<BridgeTransport.Inbound> inboundPackets = transport.poll(active ? 1 : 10);
                if (!active && transport.hasNoOpenChannels() && inboundPackets.isEmpty()) SystemClock.sleep(10);
                now = SystemClock.elapsedRealtime();
                if (cancel.get()) break;
                for (BridgeTransport.Inbound incoming : inboundPackets) {
                    if (cancel.get()) break;
                    if (!transport.hasOperationalRoutes()) continue;
                    String senderKey = BridgeNetwork.formatEndpoint(incoming.sender);
                    if (GazeSubscription.isControl(incoming.data)) {
                        // Enforce route ownership BEFORE GazeSubscription sees any control packet.
                        if (!BridgeTransport.routePermits(gaze.connected(), gazeRoute, incoming.route)) continue;
                        boolean hadGaze = gaze.connected();
                        if (gaze.receive(senderKey, incoming.data, now, SystemClock.elapsedRealtimeNanos())) {
                            gazeEndpoint = gaze.connected() ? incoming.sender : null;
                            if (gaze.connected()) {
                                if (!hadGaze) gazeRoute = incoming.route;
                            } else {
                                gazeRoute = BridgeTransport.RouteId.AMBIGUOUS;
                                lastGazeSendMs = 0;
                            }
                            gazeLink = gaze.connected() ? GazeStatus.Link.SUBSCRIBED : GazeStatus.Link.UNSUBSCRIBED;
                            gazeError = ""; nextGazeUi = 0;
                            if (gaze.connected() && !hadGaze) nextStart = 0;
                        }
                    } else if (!incoming.route.isPinned()) {
                        // Ambiguous multicast discovery invites a pinned unicast follow-up without
                        // changing or disturbing any active session until a pinned PXR_SUB arrives.
                        if (PeerProtocol.isDiscover(incoming.data)) {
                            byte[] advert = TrackingMode.advertise(BridgeState.mode).getBytes(StandardCharsets.US_ASCII);
                            if (!peer.connected()) {
                                if (transport.sendMatchingSubnetDiscovery(incoming.sender, advert) > 0) {
                                    peer.armPendingDiscovery(senderKey, now);
                                }
                            } else if (senderKey.equals(BridgeState.client) && endpoint != null) {
                                // Current sender may have restarted uncleanly without STOP: reply only on
                                // its existing pinned route and arm follow-up rediscovery without resetting yet.
                                sendControl(transport, peerRoute, advert, endpoint, now, lastAvatarSendErrorLog,
                                        networkDirty, forceRejoin, sendFailures);
                                peer.armPendingDiscovery(senderKey, now);
                            }
                        }
                    } else {
                        // Enforce route ownership BEFORE PeerProtocol sees any control packet.
                        if (!BridgeTransport.routePermits(peer.connected(), peerRoute, incoming.route)) continue;
                        boolean hadPeer = peer.connected();
                        if (peer.receivePinned(senderKey, incoming.data, now)) {
                            boolean replacedSubscription = peer.takeReplacedSubscription();
                            if (peer.connected()) {
                                if (peer.takeDiscovery()) { nextAdvert = 0; pump = new FramePump(); }
                                if (!hadPeer || replacedSubscription) {
                                    if (replacedSubscription) finishLedger(ledger, "REDISCOVERY");
                                    ledger = new DeliveryLedger(); BridgeState.rates.reset(); nextAdvert = 0;
                                    peerConnectedSince = peer.subscribed() ? 0 : now;
                                    peerRoute = incoming.route;
                                    sendFailures.reset(); pendingSubAckRetry = false; pendingPingRetry = false;
                                    BridgeState.log((replacedSubscription ? "DELIVERY_REDISCOVERY peer=" : "DELIVERY_BEGIN peer=")
                                            + senderKey + " route=" + peerRoute);
                                } else if (peerConnectedSince == 0 && !peer.subscribed()) {
                                    peerConnectedSince = now;
                                }
                                if (peer.subscribed()) peerConnectedSince = 0;
                                endpoint = incoming.sender;
                                avatarDisconnected = false;
                                if (!captureWanted) nextStart = 0;
                                captureWanted = true; BridgeState.client = senderKey;
                            } else {
                                finishLedger(ledger, "STOP"); ledger = null;
                                endpoint = null; peerRoute = BridgeTransport.RouteId.AMBIGUOUS; captureWanted = false;
                                avatarDisconnected = true; peerConnectedSince = 0;
                                sendFailures.reset(); pendingSubAckRetry = false; pendingPingRetry = false;
                                BridgeState.client = ""; BridgeState.clientMessage = R.string.client_stop; BridgeState.rates.reset();
                                BridgeState.log("CLIENT_STOP; tracking paused until next discovery");
                            }
                        }
                    }
                }
                boolean gazeExpired = gaze.expire(now);
                if (gazeExpired) { gazeLink = GazeStatus.Link.EXPIRED; nextGazeUi = 0; }
                if (usbOnly) {
                    transport.expireUnsubscribedStream(now, peer.subscribed() || gaze.connected());
                    if (gazeEndpoint != null && gaze.connected() && !transport.hasRoute(gazeRoute)) {
                        gaze.clear();
                        gazeLink = GazeStatus.Link.FAILED; gazeError = "TCP disconnected"; nextGazeUi = 0;
                        BridgeState.log("GAZE_ROUTE_LOST");
                    }
                }
                if (gazeExpired || !gaze.connected()) {
                    gazeEndpoint = null; gazeRoute = BridgeTransport.RouteId.AMBIGUOUS; lastGazeSendMs = 0; BridgeState.gazeRates.reset();
                }
                BridgeState.gazeClient = gaze.connected() ? gaze.endpoint() : "";
                boolean streamLost = usbOnly && endpoint != null && !transport.hasRoute(peerRoute);
                if (streamLost || peer.expired(now)) {
                    if (!streamLost && !gaze.connected()) transport.disconnectStream();
                    finishLedger(ledger, streamLost ? "ROUTE_LOST" : "TIMEOUT"); ledger = null;
                    peer.clear(); endpoint = null; peerRoute = BridgeTransport.RouteId.AMBIGUOUS; captureWanted = false;
                    avatarDisconnected = true; peerConnectedSince = 0;
                    sendFailures.reset(); pendingSubAckRetry = false; pendingPingRetry = false;
                    BridgeState.client = ""; BridgeState.clientMessage = streamLost ? R.string.client_none : R.string.client_timeout;
                    BridgeState.rates.reset();
                    BridgeState.log(streamLost ? "AVATAR_PEER_ROUTE_LOST" : "CLIENT_TIMEOUT");
                }
                // Attempt scheduled ping / retries BEFORE evaluating eviction, so a restored route recovers.
                if (endpoint != null && (peer.shouldPing(now) || (pendingPingRetry && now >= nextPingRetry))) {
                    boolean scheduledPing = peer.shouldPing(now);
                    if (sendControl(transport, peerRoute, PeerProtocol.PING, endpoint, now, lastAvatarSendErrorLog, networkDirty, forceRejoin, sendFailures)) {
                        pendingPingRetry = false;
                    } else {
                        pendingPingRetry = true;
                        nextPingRetry = now + CONTROL_RETRY_MS;
                    }
                    if (scheduledPing) peer.pingSent(now);
                }
                // Nothing is transmitted before the PC subscribes; until then capture follows the
                // local switches so the headset UI still reports tracking health.
                final int selection = peer.effectiveMask(localSelection);
                final int primaryCaptureSelection = captureWanted && (peer.connected() || !gaze.connected())
                        ? (peer.subscribed() ? selection : localSelection) : 0;
                final int morphologySelection = currentMode.morphologyMask(primaryCaptureSelection);
                final int captureSelection = gaze.captureMask(primaryCaptureSelection);
                final boolean sendEye = (selection & 1) != 0, sendFace = (selection & 2) != 0;
                // During setup the user can request mouth frames locally before VRCFT connects.
                // The calibration never widens the transport subscription.
                PoseSession onboarding=mouth.training;
                boolean localSetup=onboarding!=null && !onboarding.cancelled && !onboarding.complete
                        && !onboarding.paused && (localSelection & 2)!=0;
                if (cancel.get()) break;
                mouth.request((primaryCaptureSelection & 2) != 0 || localSetup);
                final boolean primaryNeedEye = (primaryCaptureSelection & 1) != 0;
                final boolean healthEye = (captureSelection & 1) != 0;
                final boolean captureMorphology = morphologySelection != 0;
                final boolean needEyeRing = healthEye;
                final boolean needFaceRing = captureMorphology;
                boolean selectionChanged = peer.updateSelection(localSelection, SystemClock.elapsedRealtimeNanos());
                if (currentMode.eyeBlocked != lastEyeExprBlocked) {
                    lastEyeExprBlocked = currentMode.eyeBlocked;
                    // Advance Avatar epoch so UnifiedPicoModule clears stale eye-expression poses
                    // when eye expression inference toggles while the negotiated eye channel stays active.
                    if (!selectionChanged && peer.subscribed() && (selection & 1) != 0) {
                        selectionChanged = peer.advanceEpoch(SystemClock.elapsedRealtimeNanos());
                    }
                }
                if (selectionChanged || selection == 0) {
                    // Retire obsolete data failures when effective avatar data transmission is paused or changed.
                    sendFailures.clearDataFailures();
                }
                if (selectionChanged) {
                    nextStart = 0; nextAdvert = 0; pump = new FramePump(); BridgeState.rates.reset();
                    BridgeState.log("SUBSCRIPTION requested=" + peer.requestedMask()
                            + " local=" + localSelection + " effective=" + selection + " epoch=" + peer.epoch());
                }
                if (selectionChanged || captureSelection != lastSelection
                        || primaryCaptureSelection != lastPrimarySelection
                        || morphologySelection != lastMorphologySelection) {
                    nextStart = 0;
                    long graceNow = SystemClock.elapsedRealtime();
                    // Grant startup grace only to newly required sources so auxiliary gaze churn
                    // cannot repeatedly postpone recovery of a genuinely stalled avatar face stream.
                    if ((healthEye && (lastSelection & 1) == 0)
                            || (primaryNeedEye && (lastPrimarySelection & 1) == 0)) {
                        lastEyeFresh = graceNow;
                    }
                    if ((morphologySelection & ~lastMorphologySelection) != 0) {
                        lastMorphologyFresh = graceNow;
                    }
                    lastSelection = captureSelection;
                    lastPrimarySelection = primaryCaptureSelection;
                    lastMorphologySelection = morphologySelection;
                }
                if (peer.takeSubscriptionReply() && endpoint != null) {
                    if (sendControl(transport, peerRoute, peer.acknowledgement(), endpoint, now, lastAvatarSendErrorLog, networkDirty, forceRejoin, sendFailures)) {
                        pendingSubAckRetry = false;
                    } else {
                        pendingSubAckRetry = true;
                        nextSubAckRetry = now + 500;
                    }
                } else if (pendingSubAckRetry && peer.subscribed() && endpoint != null && now >= nextSubAckRetry) {
                    if (sendControl(transport, peerRoute, peer.acknowledgement(), endpoint, now, lastAvatarSendErrorLog, networkDirty, forceRejoin, sendFailures)) {
                        pendingSubAckRetry = false;
                    } else {
                        nextSubAckRetry = now + 500;
                    }
                }
                if (cancel.get()) break;
                boolean sessionWanted = captureSelection != 0;
                if (!sessionWanted && active) { session.close(); active = false; pump = new FramePump(); BridgeState.rates.reset(); }
                // Avatar eyes need morphology only while eye expressions are enabled; standalone gaze never needs morphology.
                long lastRequiredFresh = StreamHealth.requiredFreshness(primaryCaptureSelection, morphologySelection,
                        gaze.wanted(), lastEyeFresh, lastMorphologyFresh);
                if (StreamHealth.reconnectDue(active, session.isAlive(), now, lastRequiredFresh)) {
                    BridgeState.log("RECONNECT stale or dead tracking session");
                    session.close(); active = false; pump = new FramePump(); nextStart = now + 1000;
                }
                if (sessionWanted && active) {
                    try {
                        session.syncMappings(needEyeRing, needFaceRing);
                    } catch (UnsupportedOperationException e) { throw e; }
                    catch (Exception e) {
                        session.close(); active = false; startError = e.toString();
                        startErrorKind = BridgeStatusPolicy.classify(e);
                        long backoff = TrackingGate.retryMs(++startFailures);
                        BridgeState.log("RETRY in " + backoff + "ms " + e);
                        nextStart = SystemClock.elapsedRealtime() + backoff;
                    }
                }
                if (sessionWanted && !active && now >= nextStart) {
                    TrackingMode.Info prevMode = BridgeState.mode;
                    if (refreshMode()) {
                        nextAdvert = 0; pump = new FramePump(); BridgeState.rates.reset();
                        long refreshNow = SystemClock.elapsedRealtime();
                        if (!prevMode.sameNativeMode(BridgeState.mode)) {
                            gaze.resetSource(SystemClock.elapsedRealtimeNanos());
                            lastEyeFresh = refreshNow;
                        }
                        lastMorphologyFresh = refreshNow;
                        nextModeCheck = refreshNow + 1000;
                        continue;
                    }
                    try {
                        if (cancel.get()) break;
                        session.open(needEyeRing, needFaceRing);
                        active = true; startError = null; startFailures = 0;
                        startErrorKind = BridgeStatusPolicy.ErrorKind.NONE;
                        gaze.resetSource(SystemClock.elapsedRealtimeNanos());
                        lastEyeFresh = lastMorphologyFresh = SystemClock.elapsedRealtime();
                        pump = new FramePump(); reportedOverruns = 0; BridgeState.rates.reset();
                    }
                    catch (UnsupportedOperationException e) { throw e; }
                    catch (Exception e) {
                        session.close(); startError = e.toString();
                        startErrorKind = BridgeStatusPolicy.classify(e);
                        long backoff = TrackingGate.retryMs(++startFailures);
                        BridgeState.log("RETRY in " + backoff + "ms " + e);
                        nextStart = SystemClock.elapsedRealtime() + backoff;
                    }
                }
                if (cancel.get()) break;
                List<byte[]> eyes = active ? samples.eyes(session.readEyes()) : Collections.emptyList();
                List<byte[]> faces = active ? samples.face(session.readFaces()) : Collections.emptyList();
                mouth.observe(eyes, faces);
                BridgeState.eyeFrames += eyes.size(); BridgeState.faceFrames += faces.size();
                if (active && session.overruns() > reportedOverruns) {
                    BridgeState.ringOverruns += session.overruns() - reportedOverruns; reportedOverruns = session.overruns();
                    BridgeState.log("RING_HISTORY_OVERRUN count=" + BridgeState.ringOverruns);
                }
                final BridgeTransport activeTransport = transport;
                final InetSocketAddress destination = endpoint;
                final BridgeTransport.RouteId activePeerRoute = peerRoute;
                final DeliveryLedger sendingLedger = ledger;
                pump.keepPerEyeGaze = BridgeState.mode.keepPerEyeGaze();
                pump.epoch = peer.epoch();
                if (endpoint != null && now >= nextAdvert) {
                    byte[] advert = TrackingMode.advertise(BridgeState.mode).getBytes(StandardCharsets.US_ASCII);
                    boolean advertOk = sendControl(transport, peerRoute, advert, endpoint, now, lastAvatarSendErrorLog, networkDirty, forceRejoin, sendFailures);
                    if (advertOk && peer.subscribed()) {
                        advertOk = sendControl(transport, peerRoute, peer.acknowledgement(), endpoint, now, lastAvatarSendErrorLog, networkDirty, forceRejoin, sendFailures);
                    }
                    nextAdvert = SystemClock.elapsedRealtime() + (advertOk ? ADVERT_KEEPALIVE_MS : CONTROL_RETRY_MS);
                }
                long nano = SystemClock.elapsedRealtimeNanos();
                // The acknowledgement precedes data for a new gaze epoch. This
                // namespace never discovers, subscribes or stops the avatar peer.
                if (gaze.expire(SystemClock.elapsedRealtime())) {
                    gazeEndpoint = null; gazeRoute = BridgeTransport.RouteId.AMBIGUOUS; lastGazeSendMs = 0;
                    BridgeState.gazeClient = ""; BridgeState.gazeRates.reset();
                    gazeLink = GazeStatus.Link.EXPIRED; nextGazeUi = 0;
                }
                if (gazeEndpoint != null) {
                    try {
                        if (gaze.takeReply()) {
                            byte[] acknowledgement = gaze.acknowledgement();
                            transport.send(gazeRoute, acknowledgement, gazeEndpoint);
                        }
                        synchronized (transmissionLock) {
                            if (transmitGaze && localGazeEnabled && !cancel.get()) {
                                byte[] gazePacket = gaze.next(eyes, nano);
                                if (gazePacket != null && transport.send(gazeRoute, gazePacket, gazeEndpoint, true)) {
                                    outputs.sent(gazePacket, true);
                                    lastGazeSendMs = SystemClock.elapsedRealtime();
                                    BridgeState.gazePackets++;
                                    BridgeState.gazeRates.sent(nano, TrackingData.packetTimestamp(gazePacket), 0);
                                }
                            }
                        }
                    } catch (IOException error) {
                        BridgeState.log("GAZE_SEND_FAILED " + error);
                        gaze.clear(); gazeEndpoint = null; gazeRoute = BridgeTransport.RouteId.AMBIGUOUS; lastGazeSendMs = 0;
                        BridgeState.gazeClient = ""; BridgeState.gazeRates.reset();
                        gazeLink = GazeStatus.Link.FAILED; gazeError = error.toString(); nextGazeUi = 0;
                        networkDirty.set(true); forceRejoin.set(true);
                    }
                }
                long uiNow = SystemClock.elapsedRealtime();
                if (uiNow >= nextGazeUi) {
                    BridgeState.gaze = new GazeStatus(gazeLink, gaze.connected() ? gaze.endpoint() : "",
                            gaze.subscriptionId(), gaze.connected() ? gaze.epoch() : 0, gaze.leaseUntilMs(),
                            gaze.sourceNanos(), gaze.sourceValid(), gazeError);
                    nextGazeUi = uiNow + 100;
                }
                final long sendNow = now;
                pump.accept(eyes, faces, nano, sendEye, sendFace, morphologySelection, payload -> {
                    synchronized (transmissionLock) {
                        if (destination != null && rawLocalSelection == transmitMask
                                && enhanceNoticeMask == BridgeState.mode.enhanceNoticeMask() && !cancel.get()) {
                            try {
                                if (!activeTransport.send(activePeerRoute, payload, destination, true)) return;
                                outputs.sent(payload, false);
                                sendingLedger.add(payload); BridgeState.packets++;
                                xDelivery.sent(payload, SystemClock.elapsedRealtimeNanos());
                                BridgeState.rates.sent(SystemClock.elapsedRealtimeNanos(),
                                        payload[0] == TrackingData.EYE_TAG ? TrackingData.packetTimestamp(payload) : 0,
                                        TrackingData.facePacketTimestamp(payload));
                                sendFailures.recordDataSuccess();
                            } catch (IOException error) {
                                sendFailures.recordDataFailure(sendNow);
                                networkDirty.set(true);
                                forceRejoin.set(true);
                                if (sendNow - lastAvatarSendErrorLog[0] >= 5000) {
                                    lastAvatarSendErrorLog[0] = sendNow;
                                    BridgeState.log("AVATAR_SEND_FAILED " + error);
                                }
                            }
                        }
                    }
                });
                // Native frames retain priority. Never send the extension to discovery or gaze peers.
                if (active && sendFace && peer.subscribed() && destination != null && pump.faceValid(nano)) {
                    // E and X take priority. Send the newest finished extension only after native
                    // face data is valid and count it as delivered only if the transport succeeds.
                    byte[] extra = mouth.nextPacket(peer.epoch(), selection);
                    if (extra != null) synchronized (transmissionLock) {
                        if (rawLocalSelection == transmitMask && (transmitMask & 2) != 0 && !cancel.get()
                                && !BridgeState.mode.mouthBlocked) {
                            try {
                                if (activeTransport.send(activePeerRoute, extra, destination, true)) mouth.sent(extra);
                            } catch (IOException e) {
                                if (now - lastAvatarSendErrorLog[0] >= 5000) {
                                    lastAvatarSendErrorLog[0] = now;
                                    BridgeState.log("LOCAL_MOUTH_SEND_FAILED " + e);
                                }
                            }
                        }
                    }
                }
                // Evict only when repeated failed attempts themselves span >= 5s.
                if (endpoint != null && sendFailures.shouldEvict()) {
                    finishLedger(ledger, "SEND_FAILED"); ledger = null;
                    peer.clear(); endpoint = null; peerRoute = BridgeTransport.RouteId.AMBIGUOUS; captureWanted = false;
                    avatarDisconnected = true; peerConnectedSince = 0;
                    sendFailures.reset(); pendingSubAckRetry = false; pendingPingRetry = false;
                    BridgeState.client = ""; BridgeState.clientMessage = R.string.client_send_failed; BridgeState.rates.reset();
                    BridgeState.log("AVATAR_PEER_RELEASED persistent UDP send failure");
                }
                if (pump != observedPump) {
                    expressions = new ExpressionStatus.Accumulator(); observedPump = pump;
                    nativeEye = new NativeEyeStatus.Accumulator();
                }
                expressions.accept(faces, active ? morphologySelection : 0);
                nativeEye.accept(eyes, active ? captureSelection : 0);
                // Publish new observations immediately; unchanged immutable snapshots are reused.
                BridgeState.expressions = expressions.snapshot();
                BridgeState.nativeEye = nativeEye.snapshot(BridgeState.mode.keepPerEyeGaze());
                BridgeState.outputs = outputs.snapshot(localSelection, peer.requestedMask(), selection, peer.epoch(), peer.subscribed());
                byte[] eye = active ? pump.eye() : null;
                long eyeTime = eye == null ? 0 : TrackingData.eyeTimestamp(eye);
                BridgeState.eye = TrackingData.eyeValid(eye) && TrackingData.fresh(nano, eyeTime);
                BridgeState.face = active && pump.faceValid(nano);
                boolean eyeFresh = TrackingData.eyeFresh(eye, nano),
                        morphologyFresh = active && pump.morphologyFresh(nano, morphologySelection);
                if (eyeFresh) lastEyeFresh = nano / 1_000_000L;
                if (morphologyFresh) lastMorphologyFresh = nano / 1_000_000L;
                // Primary avatar health follows primary requirements; auxiliary gaze uses its own delivery clock.
                boolean primaryLive = (!primaryNeedEye || eyeFresh) && (!captureMorphology || morphologyFresh);
                boolean live = sessionWanted && (primaryCaptureSelection != 0 ? primaryLive : eyeFresh);
                if (measuringWake && live && !cancel.get()) {
                    measuringWake = false;
                    BridgeState.lastWakeMs = Math.max(0, nano / 1_000_000L - wakingSince);
                    BridgeState.log("POWER fresh tracking ms=" + BridgeState.lastWakeMs);
                }
                boolean peerAwaitingSubLong = peer.connected() && !peer.subscribed()
                        && peerConnectedSince > 0 && now - peerConnectedSince >= SUBSCRIPTION_WARN_MS;
                boolean avatarSendFailing = peer.connected() && sendFailures.isFailing();
                boolean gazeDelivering = gaze.wanted() && lastGazeSendMs > 0
                        && SystemClock.elapsedRealtime() - lastGazeSendMs <= GAZE_DELIVERY_FRESH_MS
                        && gaze.sourceNanos() > 0 && nano >= gaze.sourceNanos()
                        && nano - gaze.sourceNanos() <= GazeSubscription.MAX_AGE_NS;
                BridgeState.peerAwaitingSub = peerAwaitingSubLong;
                BridgeState.avatarSendFailing = avatarSendFailing;
                BridgeState.error = startError != null && sessionWanted ? startError : "";
                BridgeStatusPolicy.Phase phase = BridgeStatusPolicy.resolve(rawLocalSelection, enhanceBlockedMask,
                        peer.requestedMask(), peer.connected(), peer.subscribed(),
                        peerAwaitingSubLong, avatarDisconnected, avatarSendFailing,
                        gaze.connected(), gaze.wanted(), gazeDelivering, selection, captureSelection, live,
                        sessionWanted ? startErrorKind : BridgeStatusPolicy.ErrorKind.NONE);
                applyPhase(phase);
                if (phase != lastNotifPhase || !BridgeState.client.equals(lastNotifClient)
                        || enhanceNoticeMask != lastNotifNoticeMask) {
                    lastNotifPhase = phase;
                    lastNotifClient = BridgeState.client;
                    lastNotifNoticeMask = enhanceNoticeMask;
                    scheduleNotification(phase, BridgeState.client, enhanceNoticeMask);
                }
                if (now >= nextLog) {
                    double[] hz = BridgeState.rates.hz(SystemClock.elapsedRealtimeNanos());
                    BridgeState.log("STATE " + getResources().getResourceEntryName(BridgeState.status) + " eye=" + BridgeState.eye + " face=" + BridgeState.face
                            + " frames=" + BridgeState.eyeFrames + "/" + BridgeState.faceFrames + " packets=" + BridgeState.packets + " client=" + BridgeState.client + " ringOverruns=" + BridgeState.ringOverruns
                            + " localMask=" + localSelection + " requestedMask=" + peer.requestedMask() + " transmitMask=" + selection
                            + " subscribed=" + peer.subscribed() + " eyeTxHz=" + hz[0] + " faceTxHz=" + hz[1]);
                    BridgeState.log("GAZE client=" + BridgeState.gazeClient + " enabled=" + gaze.wanted()
                            + " packets=" + BridgeState.gazePackets + " txHz=" + BridgeState.gazeRates.hz(SystemClock.elapsedRealtimeNanos())[0]);
                    nextLog = now + 5000;
                    BridgeState.log(xDelivery.report(SystemClock.elapsedRealtimeNanos()));
                }
            }
        } finally {
            waitingForPeer = avatarDisconnected;
            // Drop both independent PICO claims first. Closing the local socket tells the
            // Magisk worker to relinquish its lease. Do not join inference before native STOP.
            final WifiManager.MulticastLock wifi = multicast;
            final ConnectivityManager.NetworkCallback listener = networkCallback;
            try {
                ResourceScope.close(mouth::stopCapture, session, transport,
                        () -> { if (listener != null) unregister(connectivity, listener); },
                        () -> { if (wifi != null && wifi.isHeld()) wifi.release(); },
                        mouth);
            } catch (Exception e) {
                BridgeState.log("CLEANUP " + e);
            }
            finishLedger(ledger, "WORKER_END");
            BridgeState.eye = BridgeState.face = BridgeState.udp = false;
            BridgeState.peerAwaitingSub = false; BridgeState.avatarSendFailing = false;
            BridgeState.client = ""; BridgeState.clientMessage = R.string.client_none;
            BridgeState.rates.reset();
            BridgeState.gazeClient = ""; BridgeState.gazeRates.reset();
            BridgeState.gaze = GazeStatus.idle(GazeStatus.Link.STOPPED);
            BridgeState.expressions = ExpressionStatus.empty();
            BridgeState.nativeEye = NativeEyeStatus.empty(); BridgeState.outputs = OutputStatus.empty();
            BridgeState.log("END worker cleanup complete");
        }
    }

    private void applyPhase(BridgeStatusPolicy.Phase phase) {
        switch (phase) {
            case PAUSED_LOCAL:
                BridgeState.status = R.string.status_paused;
                BridgeState.detail = R.string.detail_paused;
                break;
            case PAUSED_ENHANCE_DISABLED:
                BridgeState.status = R.string.status_paused;
                BridgeState.detail = R.string.detail_paused_enhance_face;
                break;
            case PAUSED_NO_COMMON:
                BridgeState.status = R.string.status_paused;
                BridgeState.detail = R.string.detail_no_common_channels;
                break;
            case PAUSED_GAZE_EYE_OFF:
                BridgeState.status = R.string.status_paused;
                BridgeState.detail = R.string.detail_gaze_eye_off;
                break;
            case STANDBY_DISCOVERY:
                BridgeState.status = R.string.status_waiting;
                BridgeState.detail = R.string.detail_discovery;
                break;
            case STANDBY_WAITING:
                BridgeState.status = R.string.status_waiting;
                BridgeState.detail = R.string.detail_standby_waiting;
                break;
            case RUNNING_SEND_ERROR:
                BridgeState.status = R.string.status_starting;
                BridgeState.detail = R.string.detail_send_recovering;
                break;
            case RUNNING_STREAMING:
                BridgeState.status = R.string.status_running;
                BridgeState.detail = R.string.detail_live_streaming;
                break;
            case RUNNING_GAZE_ONLY_AVATAR_NO_COMMON:
                BridgeState.status = R.string.status_running;
                BridgeState.detail = R.string.detail_gaze_only_avatar_no_common;
                break;
            case RUNNING_GAZE_ONLY_AVATAR_ENHANCE_DISABLED:
                BridgeState.status = R.string.status_running;
                BridgeState.detail = R.string.detail_gaze_only_avatar_enhance_face;
                break;
            case RUNNING_AWAITING_SUB:
                BridgeState.status = R.string.status_running;
                BridgeState.detail = R.string.detail_awaiting_subscription;
                break;
            case RUNNING_GAZE_STREAMING:
                BridgeState.status = R.string.status_running;
                BridgeState.detail = R.string.detail_gaze_streaming;
                break;
            case RUNNING_GAZE_WAITING:
                BridgeState.status = R.string.status_running;
                BridgeState.detail = R.string.detail_gaze_waiting;
                break;
            case RUNNING_READY:
                BridgeState.status = R.string.status_running;
                BridgeState.detail = R.string.detail_live;
                break;
            case RETRY_TRACKING_SETTINGS:
                BridgeState.status = R.string.status_error;
                BridgeState.detail = R.string.detail_retry_tracking;
                break;
            case RETRY_UNSUPPORTED:
                BridgeState.status = R.string.status_error;
                BridgeState.detail = R.string.detail_unsupported;
                break;
            case RETRY_GENERIC:
                BridgeState.status = R.string.status_error;
                BridgeState.detail = R.string.detail_retry;
                break;
            default:
                BridgeState.status = R.string.status_starting;
                BridgeState.detail = R.string.detail_waiting;
                break;
        }
    }

    /**
     * Read on session open and periodically, because publication can follow reconnection.
     * Returns true when the detected
     * mode differs from the one already advertised, so the caller can push the advert immediately.
     */
    private boolean refreshMode() {
        TrackingMode.Info detected = EnhanceDetector.detect();
        if (BridgeState.publishServiceMode(detected)) {
            BridgeState.log("MODE " + TrackingMode.advertise(detected) + " keepPerEyeGaze=" + detected.keepPerEyeGaze()
                    + " eyeBlocked=" + detected.eyeBlocked + " mouthBlocked=" + detected.mouthBlocked);
            return true;
        }
        return false;
    }
    private void finishLedger(DeliveryLedger ledger, String reason) {
        if (ledger != null) BridgeState.log("DELIVERY_END reason=" + reason + " packets=" + ledger.count() + " sha256=" + ledger.finishHex() + " ringOverruns=" + BridgeState.ringOverruns);
    }
    private void stopNow() {
        BridgeState.power = BridgeState.Power.STOPPED;
        resumeAt = pauseAt = 0;
        BridgeState.releaseServiceNetwork();
        BridgeState.status = R.string.status_stopped; BridgeState.detail = R.string.detail_stopped; BridgeState.error = "";
        BridgeState.client = ""; BridgeState.clientMessage = R.string.client_none;
        BridgeState.peerAwaitingSub = false; BridgeState.avatarSendFailing = false;
        BridgeState.rates.reset(); stopForeground(true); stopSelf();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() {
        destroyed = true;
        gate.destroy();
        if (cleanupGuard.isHeld()) cleanupGuard.release();
        headset.close();
        BridgeState.power = BridgeState.Power.STOPPED;
        prefs.unregisterOnSharedPreferenceChangeListener(settingsChanged);
        super.onDestroy();
    }
}
