# How LumaFace moves one expression from the PICO to VRCFT

[English](../README.md) · [Deutsch](../README.de.md) · [简体中文](../README.zh-CN.md) · [Build](BUILD.md) · [Tests](TESTS.md)

The system has two independent paths. The original PICO path supplies gaze, eyelids, pupils, brows, jaw and base expressions. A second path computes additional tongue and cheek values. The native stream stays active even if inference is too slow, the local camera is unavailable or the user is calibrating.

```text
PICO 4 Pro
  PICO eye / face service ── native results ──► BridgeService ── E, X ─────┐
            │                                       ▲                   │
            └─ mouth IR ──► PTJIPC5 ──► LUM1 ──► LocalMouth ── LFM1 ─────┤
                                                 │                      │
                                    live preview + private profile      │
                                                                         │
  selected BridgeSplit peer ◄──── subscription ──────── UDP or TCP ───────┤
                                                                         ▼
Windows                                  LumaFace VRCFT module → VRCFT → VRChat
```

## From the camera to the Android app

1. [The supervisor](../local-camera/supervise.sh) checks the installed APK path, its SHA-256 digest and the Android user-0 app UID. A matching APK enables local camera reconciliation. The original PicoET checks still require the supported PICO libraries and an idle tracking service for the initial attachment.
2. [The controller generator](../local-camera/controller.py) makes focused edits to the pinned upstream sources. It disables the camera LAN, results and eye feeds. It also clears the daemon's consumed image slots before reuse. The unchanged companion panel may still show controls for upstream features. Requests to turn on these network feeds return `local_only`.
3. [The local camera core](../local-camera/local_core.cpp) connects to the abstract Unix socket `dev.pico.lumaface.mouth.v1` only from the device. It checks the kernel peer UID, app data directory owner and root-owned pairing file. The APK accepts a producer with UID 0. Root processes are inside this trust boundary.
4. The upstream file-backed IPC passes a 400 × 400 GRAY8 mouth image. The local adapter keeps at most one partially sent frame and disconnects a blocked consumer after 80 ms. The generated daemon releases its tracking demand on the first update with no consumers. The local-only build removes the upstream five-second grace period. The camera adapter has no image network listener.
5. [LocalMouth](../PicoFacialBridge/bridge/src/main/java/dev/pico/facialprobe/LocalMouth.java) owns three reusable image buffers. The reader fills one, the inference worker may own another and a third may wait. New arrivals replace a waiting frame. Images older than 100 ms at ingestion or with duplicate sensor times are dropped. Connection and model changes invalidate pending work.

### LUM1 local framing

All integers are little-endian. The fixed 48-byte header contains ASCII `LUM1`, version 1 and header size (two uint16 fields), image length 160000 and capture epoch (two uint32 fields), followed by four uint64 fields for session, source sequence, sensor nanoseconds and monotonic copy nanoseconds. Exactly 160000 image bytes follow. The network transport never sees this buffer.

## Two on-device inference modes

**Standard** uses [PicoModel](../PicoFacialBridge/bridge/src/main/java/dev/pico/facialprobe/PicoModel.java) with ONNX Runtime for Android. It maps the uncompressed model in the APK, allocates direct reusable buffers, and uses the CPU with two intra-op threads, one inter-op thread and spinning disabled. [JNI normalization](../PicoFacialBridge/shared/src/main/cpp/probe.cpp) divides the native grayscale image by 255 without a mirror. Input is `frame` with shape `[1, 1, 400, 400]`. The adapter reads channels 32–40 and 43 from `blendshapes`. The app never downloads a model while tracking.

**Fast profile** is a small per-wearer kernel regressor implemented in [FastProfile](../PicoFacialBridge/bridge/src/main/java/dev/pico/facialprobe/FastProfile.java). It uses the incoming image directly. A bounded bright-region adjustment, log compression and a 24 × 24 grid produce normalized contrast and local detail planes. The resulting 1,152 features are compared with at most 51 reference vectors. The median distance across different poses sets the kernel scale. Regularized fitting solves all channels together.

[PoseSession](../PicoFacialBridge/bridge/src/main/java/dev/pico/facialprobe/PoseSession.java) uses sensor timestamps. Each pose has 1.85 seconds of preparation and a 0.95-second hold. A gap above 170 ms restarts that hold. The final quarter is reserved for a validation check, with the first three supplying independent averages. This can catch an unsteady hold. It cannot establish how the model will perform on another day or a different face.

The first four poses are negatives. The next eight cover left, right and bilateral cheek puff, tongue out and the four cardinal directions. Four diagonal poses and tongue roll are optional. If the nearest stored pose is too distant, the app requests a better fit and releases extra values. An atomic, versioned profile file in private no-backup storage carries a corruption checksum. These features can still be sensitive. Never attach a profile to a public issue.

[MouthMath](../PicoFacialBridge/bridge/src/main/java/dev/pico/facialprobe/MouthMath.java) applies direction thresholds, presence gating, per-axis flips, gain and adaptive smoothing. It subtracts opposing directions on each axis so a diagonal can have one vertical and one horizontal component. In Standard mode native tongue-out acts as a floor. A strong native puff may restore **both** cheeks if image estimates are weak. Side selection comes from the images. Pushing the jaw sideways does not select a cheek.

## LFM1 network extension

[BridgeService](../PicoFacialBridge/bridge/src/main/java/dev/pico/facialprobe/BridgeService.java) keeps the negotiated E and X stream intact. The optional packet is sent to the already selected peer while a face subscription and valid native face data exist. UDP carries one packet per datagram. TCP uses the existing BridgeSplit framing. No second PC listener or training process is needed.

| Offset | Type | Field |
| --- | --- | --- |
| 0 | 4 ASCII bytes | `LFM1` |
| 4 | uint32 | Active channel mask. 2 means face. 3 means eyes and face. |
| 8 | uint64 | Negotiated nonzero epoch |
| 16 | uint64 | Sensor time in nanoseconds |
| 24 | float32 | Milliseconds since the camera copy on the headset |
| 28 | uint32 | Ten channel validity bits, in the order below |
| 32 | 10 × float32 | Finite weights in [0,1]. Disabled fields must be zero. |

All 72 bytes use little-endian encoding. In order, the weights are `TongueOut`, `TongueLeft`, `TongueRight`, `TongueUp`, `TongueDown`, `CheekPuffLeft`, `CheekPuffRight`, `CheekSuckLeft`, `CheekSuckRight`, `TongueRoll`. Standard sends validity mask 1023. Fast defaults to 126, or 638 with roll. Bit 0 is clear, so the receiver keeps PICO's native `TongueOut` from the current face frame. The unused LFM1 float at byte 32 must still be zero. A valid zero would override PICO and retract the tongue. The profile's extension estimate still gates its directional output. When the wearer disables **Use PICO tongue extension**, Fast sends 127 or 639 as in Beta 1. A zero mask explicitly clears the extra result.

[HeadsetMouth](../UnifiedPicoModule/Protocol/HeadsetMouth.cs) rejects mismatched masks, epochs, replayed sensor IDs, malformed weights and stale input. The sender drops results at 180 ms. The receiver uses an estimated clock offset and a 200 ms freshness limit, and also requires a fresh native face. [The receiver](../UnifiedPicoModule/Sdk/UnifiedPicoTrackingModule.cs) applies valid weights only when it owns face tracking. When extras expire, native channels resume and extension-only directions are released. `Tongue.Enabled=false` disables the inherited PC Studio listener. The in-band LFM1 path remains enabled.

### Receiver mapping for Fast profile

The default headset switch **Use PICO tongue extension** keeps the original PICO value as the sole source of length. Turn the switch **off** for both length measurements. The original Beta 1 Fast profile already sends both. The Windows module never sees the camera image or trains a model. The PC adapts those numeric values to the avatar. Edit the installed `UnifiedPicoModule.json` only with VRCFT closed. Back up your settings before changing or replacing a module.

- `CombineFastTongueOut` selects the greater of native extension and profile extension weighted by measured direction or roll. The weight rises smoothly from zero to one between 0.18 and 0.50. Disabling it restores the profile overlay and disables the lip adjustment.
- `EnhanceFastDiagonals` activates the display mapping. Its upward assistance starts at `FastUpStartPercent` (8) and reaches full strength at `FastUpFullPercent` (28) for a clear sideways gesture. Both percentages describe sensor input. Use values between 0 and 100 at least five points apart. An invalid pair resets to 8 and 28. The downward ramp stays at 7.5 to 22.5 percent. The jaw does not drive the curve. Turning this setting off passes through raw directions while keeping combined extension available.
- `FastUpSmoothingMs` sets a 42 ms time constant. Set it to zero to disable smoothing. Valid settings range from 0 to 120 ms. Each new sensor timestamp updates the positive Y response with `1 − exp(−Δt / τ)`. A return toward centre limits residual elevation to four times the current target. Zero and downward input clear upward history immediately. Only the additional lateral boost ramps in with the tilt. Raw horizontal reversals remain immediate.
- `GuardFastTongueLip` is enabled by default when both switches above are on. With a strong profile extension, a vertical gesture can provide length even when a native reading drops out. A brief same-sign dip can reuse some of the previous vertical confidence while the profile still reports extension. The filter stores no length. Neutral, reversal and loss of profile confidence cancel this support. Bending the tongue raises the display extension by up to 0.22 beyond the selected measurement. Tilt and the additional horizontal boost fade with the original selected length between 0.53 and 0.79. Using the unboosted length avoids feeding the correction back into itself. This helps rigs whose tongue moves past the lips in a second animation stage. It can overextend other avatars.

The [decoder](../UnifiedPicoModule/Protocol/HeadsetMouth.cs) checks freshness and masks before [the SDK adapter](../UnifiedPicoModule/Sdk/UnifiedPicoTrackingModule.cs) applies [Fast motion](../UnifiedPicoModule/Mapping/FastTongueMotion.cs). A repeated poll cannot advance the filter. A different epoch, clock rewind or a gap of 100 ms or more starts from the new observation. Expiry, teardown or a change to Standard, PICO-only, native length, external MFR or an unowned face clears the filter. These modes keep their existing channel mappings. A missing vertical signal never creates a vertical direction. See the [settings and rollback guide](../packaging/RECEIVER.md).

## What happens when the wearer presses the power button

[HeadsetPower](../PicoFacialBridge/bridge/src/main/java/dev/pico/facialprobe/HeadsetPower.java) belongs to the foreground service. It watches Android [screen broadcasts](https://developer.android.com/reference/android/content/Intent#ACTION_SCREEN_OFF), [interactive state](https://developer.android.com/reference/android/os/PowerManager#isInteractive()) and the default display. VR is an active display mode. Changing activities, starting Virtual Desktop or opening an overlay keeps the session alive. Display-off, doze, suspended states and Android shutdown all request a pause.

[TrackingGate](../PicoFacialBridge/bridge/src/main/java/dev/pico/facialprobe/TrackingGate.java) keeps the user's request separate from the current display state. The main thread serializes service commands, display transitions and worker completion.

| Event | Action |
| --- | --- |
| Display goes to sleep | Cancel pending work, release the PICO session, end any pending calibration, close local image delivery, release transport resources and clear readings. A [bounded cleanup lock](https://developer.android.com/reference/android/os/PowerManager.WakeLock#acquire(long)) lasts at most two seconds. |
| Display stays asleep | A previously started service keeps a lightweight foreground listener. It holds no ongoing CPU or multicast lock, tracking session or image subscription. The Magisk supervisor can remain installed and idle. |
| Wake during cleanup | Finish releasing the old worker before starting a new one. The wake request survives duplicate or interleaved notifications. |
| Wake after Start | Wait for usable LAN in network mode. USB can start without Wi-Fi. Retry a waking PICO service after 200, 450, 900 and 1,800 ms, then at five-second intervals. Drain the first non-empty batch of each reopened native ring before exposing fresh values. |
| Stop | A manual stop prevents automatic restart. An explicit PC stop is remembered across sleep until a peer subscribes again. A new boot still requires Start. |

The dashboard measures app cleanup and time to the first fresh native values after wake. Only the last cycle is kept in memory. Those numbers cannot measure LED power, the PC's receive rate or the final avatar response. PICO controls the emitters and other clients may hold independent requests.

### Recovering a restarted bridge

The [0.6.7 UDP receiver](../UnifiedPicoModule/Transport/BridgeUdpSource.cs) checks a quiet split stream after 550 ms by repeating the existing nonzero subscription. A live response preserves the epoch. After another 350 ms of silence, it clears the old frame and requests a fresh handshake at the same endpoint. The receiver can also recover from sleep between the mode announcement and the first acknowledgement, or before the first sensor sample. Unicast retries run every half second for the first eight seconds. Changing the peer still requires normal discovery. A zero-mask pause stays quiet. TCP, legacy streams and the wire format keep their previous behavior. Wake timings depend on Wi-Fi, firmware and the PC polling loop.

## Networking and trust

The default [receiver config](../packaging/UnifiedPicoModule.json) uses BridgeSplit and UDP 9030. Native data and inferred expressions can reveal personal information. Discovery and data exchange on this LAN protocol have no encryption or peer authentication. Use a trusted network. Do not forward the port from a router.

For an optional local USB test, an authorized ADB connection is required. Stop tracking and VRCFT, select **USB only** in the app, and change `Bridge.Transport` to `"Tcp"` in the installed module's `UnifiedPicoModule.json`. Leave `Bridge.Port` and `Bridge.IP` at `null` for the TCP loopback defaults. Run `adb -d forward tcp:19030 tcp:19030` on the PC with one connected headset. Restart the app's tracking and VRCFT. Restore `"Udp"`, switch USB only off and use `adb -d forward --remove tcp:19030` to undo this mapping.

[Other test boundaries and headset checklist](TESTS.md) · [Third-party material](../NOTICE.md)
