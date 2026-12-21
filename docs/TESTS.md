# Verification · LumaFace 1.1.0 and VRCFT receiver 0.6.7

[English](../README.md) · [Deutsch](../README.de.md) · [简体中文](../README.zh-CN.md) · [How it works](ARCHITECTURE.md) · [Build guide](BUILD.md)

## Release v1.1.0 · Standby

**Physical check still needed.** The short power-button press is the target of this update. The new APK, local daemon, Android display events and VRCFT code were exercised in software. A simulator cannot establish how long PICO firmware keeps the IR emitters on. There is no new in-headset VRChat measurement for this release. The [earlier hardware results](#physical-test-on-one-pico-4-pro) belong to the builds named there.

| Area | Observed result |
| --- | --- |
| Upgrade | On an ARM64 Android 10 emulator, a signed upgrade from version code 101 to 110 kept the synthetic Fast profile and preference file byte-for-byte identical. The signing certificate and requested permissions are unchanged. |
| Android lifecycle | The earlier app held its tracking CPU lock after screen-off. The new service released its worker, local socket, transport and locks. Four fast cycles with no vendor sensor service returned to listening each time. Going Home kept the session alive. Manual Stop stayed off. |
| Camera and transport | Five forwarded TCP and five UDP sleep/wake cycles each reached zero daemon tracking demand, released the mouth connection and rejoined with a new epoch. The producer's copy count stopped advancing during sleep. An explicit PC STOP stayed in effect across wake until a new subscription. |
| No Wi-Fi at wake | The worker waited with no local image listener or ongoing tracking lock, resumed after LAN recovery and could be cancelled while waiting. |
| Receiver | In a loopback comparison, a split UDP headset slept just after subscription and before any native sample. One run with 0.6.6 needed about 29 seconds after wake to subscribe again. The same setup with 0.6.7 subscribed in under a second. These are individual software observations. Actual recovery depends on the network, sensor service and VRCFT. |
| Display and prediction | The Android replay switched the real default display on and off three times, checked fresh local model output and retained calibration. The guided Fast profile matched 17 held-out synthetic poses. The native extension mask and combined measurements were checked separately. |
| Java and native tests | The session gate covered 1,000 rapid cycles plus cancellation, duplicate events, a failed startup and stale native rings. The C++ worker passed 50 request cycles, sleep during a pending start and a failed stop followed by a successful retry. Existing Java tests include 595 LumaFace pose, filter and transport assertions. |
| PC module | 60 managed checks including ARM64 replays, seven TCP checks, 20 checks with VRCFT 5.4.5 and 36 with 6.0. Both host installers ran in isolated profiles on Apple Silicon. The host fixtures run the relevant code on macOS, outside the Windows desktop UI. |
| Release | APK v2 signature, complete APK hash inside Magisk, archive contents, unchanged firmware guards and module IDs checked. Five small fixture tests cover valid and invalid sets, including a rehashed but incorrectly paired APK. |

The full service comparison used a disposable Android 10 AVD with test-only declarations for the two missing PICO permission names. The image source was synthetic. A system service on a physical PICO was never emulated. The public instrumentation replay exercises the power observer, session gate, camera and profile directly, without those declarations. No test permissions, synthetic profiles or generated camera fixtures enter the release APK. In one heavily loaded development run the Standard model produced only seven valid frames during the 4.1-second check. The unchanged assertion passed on repetition. Host speed can vary substantially. Synthetic input tests routing and timing, not recognition quality on a real face.

## Previous release v1.0.1

This first regular release uses the three installable files from [Test 2](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.1-test.2) with matching SHA-256 digests. The component version numbers are unchanged. Existing Test 2 installations need no update. The results and limitations below apply to these same files.

## Previous Windows receiver 0.6.6

**Status** · The new Windows mapping has passed controlled tests. An in-game comparison of 0.6.6 is pending. The physical observations below concern earlier receivers and the unchanged headset pair. Compare the same avatar, profile and streaming settings when reporting a result.

| Check | Result |
| --- | --- |
| Headset files | The v2 APK signature passed. The APK and Magisk ZIP have the same bytes and names as Test 1. The Magisk pairing digest matches. |
| Host tests | 595 LumaFace Java assertions plus inherited Java tests, 58 managed cases and seven TCP cases. Replaying 190 Standard and 370 Fast packets from the ARM64 emulator brings the managed suite to 59 cases. |
| ZIP install on isolated VRCFT hosts | 20 checks on 5.4.5 and 36 on 6.0. The v6 suite compares the OSC bytes for lift, reversal, all four diagonals and release. Tests use the pinned host code on macOS, with a temporary profile. |
| Timing and fallback | The same 100 ms upward step at 30, 60, 90 and 120 sensor samples per second reaches the same response. Repeated polls add no movement. Tests cover resets, missing channels, new epochs, gaps and custom or older settings. |
| Compatibility | Explicit settings reproduce the 0.6.5 reference outputs, including both signs, jaw and cheek channels. |

### Two repeatable input sequences

The [managed tests](../UnifiedPicoModule/tools/TongueTests/Program.cs) generate the following numeric samples. These values describe controlled SDK output. They cannot establish latency, visual quality or expression accuracy in a game.

- **Rising diagonal at 90 Hz** · Native extension 0.90, Fast extension 0.92, right 0.65. Increase upward input from 0 to 0.30 in steps of 0.075. The largest single change in output height fell from 0.416 with receiver 0.6.5 to 0.140 with 0.6.6. Both settle at 0.80 up and 0.80 right.
- **Fluctuating vertical gesture** · Set native extension to 0, Fast extension to 0.95 and horizontal movement to 0. Vary vertical input around 0.30 by ±0.06 for 128 samples at 90 Hz. The new response stays above 0.90 extension. A separate zero or reversed weak input clears the assist immediately.

### Mirror check

Use the Fast profile, disable **Use PICO tongue extension** and keep other face receivers closed. Start with a relaxed face and normal speech. Move horizontally, lift slowly on each side, move down to each corner, then retract. Check that the tongue stays visible across the lip without tilting during a purely horizontal pose. If it extends too far, try `GuardFastTongueLip=false`. An avatar's own animation and limits can still cause clipping. See [settings and rollback](../packaging/RECEIVER.md).

## Physical test on one PICO 4 Pro

The test headset reported 5.13.8. Both firmware hashes matched the existing 5.13.7 baseline. Results are from one wearer and one calibration, not a guarantee of other devices, builds or avatars. The test did not require a separate face model on the PC.

| Route | Observation | Boundary |
| --- | --- | --- |
| Beta 1 over forwarded USB, Standard, 60 s | 77.2 eye, 80.25 native mouth and 9.6 fresh local results per second | A pre-trained CPU model can limit local throughput |
| Beta 1 over forwarded USB, Fast, 140 s | 89.7 eye, 89.0 native mouth and 88.3 fresh local results per second | A two-second window dropped to 12.5 local results per second |
| Fast cheek hold | Left hold 100% / 15%, right hold 0% / 100% | Peaks per channel over consecutive holds, not an accuracy score |
| Fast tongue and eyes | Four cardinal and four diagonal inputs reached the USB receiver. Gaze in four directions and blinking worked. | A single-eye wink was skipped. Directions in VRChat were less distinct. |
| 1.0.1-test.1 over Wi-Fi | 79 transmitter status samples after connection averaged 89.7 eye and 89.4 native face packets per second, including Virtual Desktop use | These are sender counters. USB remained attached for diagnostics. A separate 64-second observation counted 86.9 extra packets per second. Packet counts and rendered updates are different quantities. |

In VRChat the first Fast profile could move the tongue inside the mouth. Keeping native extension allowed straight protrusion, but PICO dropped to zero on an upward diagonal. The Fast model reported 85 to 95 percent extension during a three-second hold. Receiver 0.6.3 combined the two inputs and the wearer confirmed that the tongue stayed out to the side. The vertical component remained weak. Receiver 0.6.4 added an optional curve for that case. The wearer found the corrected upper right usable but noticed upward movement started too early. Receiver 0.6.5 therefore uses a smooth 5 to 23 percent ramp independent of the jaw angle. The 0.6.5 receiver was transferred to the Windows PC and the headset reconnected. There was no independent capture of the final avatar output for each direction. These adjustments are based on one wearer’s input. Test it on your own rig with normal speech and an idle face as well as deliberate poses.

**Startup incident.** After a module update, a reboot resulted in a black screen and a Qualcomm diagnostic USB device. The headset booted after a power-button restart. The tracking service then reported a setup error. Reapplying the saved dual mode with tracking clients stopped restored the camera and both 90 Hz targets. The two Magisk archives have identical camera and hook binaries. The cause of the black screen has not been established. Keep the known-good module available, do not bypass the two firmware checks and test the Windows-only update first if you already use Beta 1.

## Verification of the 1.0.1-test.1 release

- 595 Java assertions for the LumaFace math and protocol, plus the inherited Java suites. Android APK v2 signature and matching APK hash in the Magisk ZIP checked. The stored profile fingerprint stayed unchanged during the APK update.
- Receiver 0.6.5 passed 51 managed checks and seven TCP checks. With saved synthetic ARM64 replay, 52 managed checks passed, including 190 Standard and 370 Fast packets. The replay originates from the earlier emulator run. It contains no personal calibration.
- Isolated VRCFT 5.4.5 passed 20 checks and VRCFT 6 passed 35. The added v6 tests pass straight, diagonal, neutral and native-length-only vectors through the host's actual binary OSC serializer. The host runner and fixtures are separate from a real Windows session.
- The UDP loopback harness verified that an active stream is retried after two seconds of silence while preserving explicit pause, session rotation and stale-epoch rejection.

### Release and source comparison

The published pair uses the same signed APK and Magisk archive as the headset trial. The in-box Magisk text describes the older Windows receiver used at the start of that trial. Use [receiver 0.6.5](https://github.com/OopsItsLucy/LumaFace/blob/v1.0.1-test.1/packaging/RECEIVER.md) for the combined extension and adjustable diagonals. The installer and the pinned APK are unchanged.

A clean checkout passed the Java, managed and TCP checks. All 1,156 compiled .NET method bodies matched the trial DLL byte for byte. Compiling against a fresh build of the pinned host references changed build identifiers and debug metadata. With the original reference binaries the receiver ZIP matched the trial ZIP's SHA-256 exactly. The APK signature, embedded model hash, firmware guards and pairing digest were checked separately. The tests cover loading and OSC output on isolated VRCFT hosts. Verify the last step on your own avatar.

## Original Beta 1 lab results

The remaining lab results describe the original Beta 1 before the physical test. They are retained separately for comparison.

### What was exercised

The release was compiled on Apple Silicon. Android tests ran on an **Android 10 / API 29 ARM64 emulator**. They exercise the real local camera daemon, PTJIPC5 producer interface, Android inference code and transport. A test-only producer feeds timed input. The eye, pupil and native face samples for transport tests are fixtures. The emulator has no PICO Binder service, no physical camera and no Magisk installation.

| Check | Result |
| --- | --- |
| Release packaging | APK v2 signature verified. The module pins the final APK digest. Wrong-digest pairing rejected, matching digest accepted. The upstream firmware checks, SELinux rules, injector and shared libraries were compared with the base ZIP. |
| Android UI | Opened the English, German and Simplified Chinese launcher. Missing vendor libraries produced an inconclusive firmware check. |
| Pure Java | 570 extra checks covering frames, cadence, filtering, axes, interrupted holds, similar poses, storage failure, checksum and protocol. The inherited tracking and socket tests also passed. |
| Android inference | Ran the bundled ONNX model and the personal profile. Checked monotonically increasing IDs, eye-only exclusion, duplicate suppression, stopping and reconnecting. |
| On-device wizard | Completed 17 generated poses, saved and decoded the profile, checked unseen variants of every synthetic pattern and deleted the test profile. |
| Managed VRCFT tests | 48/48 without the optional replay and 49/49 with Android replay. 7/7 TCP checks. |
| VRCFT 5.4.5 | 20/20 isolated compatibility cases including the official local ZIP installer. |
| VRCFT 6.0 | 33/33 isolated cases including the local ZIP installer, module loader and native face output. The diagonal, separate cheek, jaw, gaze, blink and roll fixture reached the binary OSC encoder. |

The compatibility suites use the real host components in disposable profiles. They do not start a Windows GUI or VRChat. The macOS 6.0 fixture realigns a Mach-O string table in a **test-only copy** of the upstream OSC library before loading it. This file is excluded from all packages. The published receiver contains one DLL.

### Timing observations

These are **individual measurement windows** from a replay paced at 90 samples per second on an emulator. Standard runs on the CPU. Fast uses the local pose regressor. A measurement is a count of distinct results within a trailing second. It is not a sustained average, an accuracy percentage or an XR2 benchmark.

| Run | Camera input | Standard estimates | Fast estimates |
| --- | ---: | ---: | ---: |
| Signed APK, normal replay | 90 Hz | 38 Hz | 90 Hz |
| Rebuilt source, generated replay | 90 Hz | 44 Hz | 90 Hz |

During heavy host contention, a separate run fell to 3 Standard and 87 Fast results in the sampled seconds. An early calibration test hit its test timeout during repeated gaps. The app deliberately restarts a pose when sensor input stalls for over 170 ms. The public harness allows 135 seconds for the guided test. The app's hold timing and minimum frame requirements are unchanged.

For the signed APK, the isolated PC process observed 629 distinct LFM1 samples over forwarded TCP and 630 over UDP in approximately seven seconds per route. The test read snapshots in the receiver. These numbers include scheduling effects and do not measure Wi-Fi reliability or the VRChat renderer. The tests also check that the pupil, native jaw and extra directions coexist.

### Source to release comparison

The first source commit retains the production code used for packaging. Later changes improve comments and formatting. A comparison of the annotated build with the packaged code found identical outputs for 92 Java classes compiled without debug data, both native camera executables and all 1,144 .NET method bodies. Git metadata, signing and native build identifiers can still change archive hashes. Use the release checksum list for the published artifacts.

## Repeat the checks

### Host checks

With the [toolchain](BUILD.md) available, run from the project root.

```bash
python3 tools/build.py test
```

The C# and Java checks use loopback sockets and generated data. The Java-only subset can be run with `bash PicoFacialBridge/tests/run-host-tests.sh`. For the managed suite, the extra replay test is enabled by the emulator runner below.

### Native camera request lifecycle

The optional host test uses PicoET’s asynchronous worker and a simulated service operation. With a C++17 compiler and POSIX threads, run these commands from the repository root.

```bash
mkdir -p .deps/tests
c++ -O2 -std=c++17 -pthread -I PicoET-Enhance/camera-source \
  tests/standby_demand.cpp PicoET-Enhance/camera-source/tracking_demand.cpp \
  -o .deps/tests/standby_demand
.deps/tests/standby_demand
```

### Android replay

Use only a fresh, disposable **AOSP Android 10 ARM64 AVD** with root-capable ADB. The runner briefly switches the emulator display off and on, replaces LumaFace test preferences, uses a temporary pairing file and creates local port mappings. It checks the serial, emulator property, architecture, root status and absence of an installed Magisk modules directory first. Never point it at a real headset.

With your signing environment set as in the build guide, replace the example serial with your disposable AVD's identifier.

```bash
python3 tools/build.py emulator-build --accept-dinov3
export ANDROID_SERIAL=emulator-5554
adb -s "$ANDROID_SERIAL" root
adb -s "$ANDROID_SERIAL" wait-for-device
bash tests/emulator.sh
```

[The pattern generator](../tests/patterns.py) produces non-photographic grids. The wizard sees eight variants per pose during calibration. Four more variants per pose are reserved for the second pass. [The test producer](../tests/producer.cpp) follows the displayed target only in the calibration fixture. This checks software routing, training, storage and labels. It does not show that a real IR image contains enough detail for a particular expression.

[The receiver fixture](../tests/Loop/Program.cs) supplies an explicit local route for each test. The script reserves host UDP 29034 for the emulator and selects an available TCP forward dynamically. Reports are written under `.deps/replay`. Test APKs, fixture frames and private data do not enter the release APK.

The last case in [the runner](../tests/emulator.sh) runs `runStandby` from the test APK. It checks display callbacks, teardown, fresh output and manual Stop with the actual local camera client and a synthetic source. The UI can return to the emulator lock screen. No Magisk installation or reboot is needed.

### Two VRCFT hosts

The build helper fetches 5.4.5 into `.deps/vrcft5` unless an external SDK path is supplied. Use actual checkout directories for both hosts. A symlink can break transitive SDK references in MSBuild. Prepare the second host in a fresh directory as follows.

```bash
git init .deps/vrcft6
git -C .deps/vrcft6 fetch --depth=1 https://github.com/benaclejames/VRCFaceTracking.git 3d36379253d26961560d84acecd01d509aea467a
git -C .deps/vrcft6 checkout --detach FETCH_HEAD
```

On Apple Silicon with Xcode command line tools, run the following against a **trusted** local ZIP. A module is executable code. The optional installer test checks the resolved data and temporary directories before invoking the installer.

```bash
python3 tests/hosts_macos.py dist/LumaFace-VRCFT-0.6.7.zip
```

For Windows, use the included upstream PowerShell compatibility runner with both source directories and the module DLL. This runs the compatibility suite without the optional macOS ZIP import check.

```powershell
./UnifiedPicoModule/tools/test-compatibility.ps1 -LegacySdkSource ../.deps/vrcft5 -NativeSdkSource ../.deps/vrcft6 -ModuleDll bin/Release/net10.0/UnifiedPicoModule.dll
```

## Headset checklist

1. Keep the known-good module and configuration. Stop on any firmware mismatch. Record the PICO OS build, APK version and VRCFT version.
2. Start the bridge and verify independent blinking and jaw movement. Confirm the two native counters and the VRCFT connection.
3. Test one inflated cheek at a time, then both. Smile, speak and move the jaw sideways to check for false positives.
4. Test tongue out, each cardinal direction and all four diagonals. Return to neutral between poses. Compare the headset preview, receiver and avatar separately.
5. Compare Standard and Fast. Repeat the test during normal streaming and after ten minutes. Record the four counters and sent rate. Stop if tracking becomes unstable or the headset overheats.
6. Stop tracking. Check that the additional directions release. Restart and confirm that the saved fast profile can be used after reconnecting.

For a public report, share versions, mode, the four rates and a short description of the failed motion. Leave out camera images, personal calibration files, serial numbers, IP addresses, signing material and account details.
7. With tracking active, briefly press the power button. Record when the display goes dark and when the IR lights appear to go off, if observable. Wake after a few seconds. Check **Auto standby → Details**, then note when VRCFT and the avatar recover. These are different measurements.
8. Repeat with a short tap sequence and after a minute asleep. Switch to Virtual Desktop while awake. Stop manually and verify that waking alone does not restart tracking.
9. If the light stays on, compare a run after stopping LumaFace manually and closing other tracking clients. Share the OS and module versions, the connection type and the two app timings. Keep camera images, addresses and personal profiles private.
