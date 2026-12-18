# Beta 1 verification

[English](../README.md) · [Deutsch](../README.de.md) · [简体中文](../README.zh-CN.md) · [How it works](ARCHITECTURE.md) · [Build guide](BUILD.md)

## What is still unknown

**No physical PICO 4 Pro was connected.** The 5.13.8S firmware, startup of the original PICO hook under Magisk, real permissions, headset camera quality, independent movement on a wearer, thermal behaviour during PCVR streaming and actual VRChat output have not been verified. This is why the release is marked experimental. The application cannot guarantee 90 distinct observations per second on a headset.

## What was exercised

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

## Timing observations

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

### Android replay

Use only a fresh, disposable **AOSP Android 10 ARM64 AVD** with root-capable ADB. The runner replaces LumaFace test preferences, uses a temporary pairing file and creates local port mappings. It checks the serial, emulator property, architecture, root status and absence of an installed Magisk modules directory first. Never point it at a real headset.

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

### Two VRCFT hosts

The build helper fetches 5.4.5 into `.deps/vrcft5` unless an external SDK path is supplied. Prepare the second host in a fresh directory as follows.

```bash
git init .deps/vrcft6
git -C .deps/vrcft6 fetch --depth=1 https://github.com/benaclejames/VRCFaceTracking.git 3d36379253d26961560d84acecd01d509aea467a
git -C .deps/vrcft6 checkout --detach FETCH_HEAD
```

On Apple Silicon with Xcode command line tools, run the following against a **trusted** local ZIP. A module is executable code. The optional installer test checks the resolved data and temporary directories before invoking the installer.

```bash
python3 tests/hosts_macos.py dist/LumaFace-VRCFT-1.0.0-beta.1.zip
```

For Windows, use the included upstream PowerShell compatibility runner with both source directories and the module DLL. This runs the compatibility suite without the optional macOS ZIP import check.

```powershell
./UnifiedPicoModule/tools/test-compatibility.ps1 -LegacySdkSource ../.deps/vrcft5 -NativeSdkSource ../.deps/vrcft6 -ModuleDll bin/Release/net10.0/UnifiedPicoModule.dll
```

## First physical test checklist

1. Keep the known-good module and configuration. Stop on any firmware mismatch. Record the PICO OS build, APK version and VRCFT version.
2. Start the bridge and verify independent blinking and jaw movement. Confirm the two native counters and the VRCFT connection.
3. Test one inflated cheek at a time, then both. Smile, speak and move the jaw sideways to check for false positives.
4. Test tongue out, each cardinal direction and all four diagonals. Return to neutral between poses. Compare the headset preview, receiver and avatar separately.
5. Compare Standard and Fast. Repeat the test during normal streaming and after ten minutes. Record the four counters and sent rate. Stop if tracking becomes unstable or the headset overheats.
6. Stop tracking. Check that the additional directions release. Restart and confirm that the saved fast profile can be used after reconnecting.

For a public report, share versions, mode, the four rates and a short description of the failed motion. Leave out camera images, personal calibration files, serial numbers, IP addresses, signing material and account details.
