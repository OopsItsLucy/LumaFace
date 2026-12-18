![LumaFace · PICO 4 Pro to VRCFaceTracking](docs/images/lumaface.svg)

**English** · [Deutsch](README.de.md) · [简体中文](README.zh-CN.md) &nbsp; / &nbsp; **[Download v1.0.1](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.1)** · [Test report](docs/TESTS.md) · [Build guide](docs/BUILD.md)

# LumaFace for PICO 4 Pro

Puff out one cheek, switch sides, then stick your tongue out diagonally. LumaFace uses the PICO mouth camera to estimate these expressions on the headset. It sends tracking values for your eyes, face, tongue and cheeks directly to a VRCFaceTracking module. Your PC runs your usual PCVR stream and VRCFT. No PC Studio or desktop training tool is required.

**Already on Test 2?** You have all three files. This first regular release keeps their exact bytes. The paired headset builds still show `1.0.1-test.1` and the Windows receiver shows `0.6.6`.

## v1.0.1 · Smoother tongue movement

Receiver **0.6.6** eases upward movement and coordinates the bend with extension to keep the tip clear of the lips. The PICO still runs the camera model. The correction works on numeric values in VRCFT and can be turned off. The new response has passed simulated tests and still needs an in-game check. [Adjust the response](packaging/RECEIVER.md).

**[↓ Windows ZIP · 0.6.6](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/LumaFace-VRCFT-0.6.6.zip)**

## Upgrading from Beta 1 or Test 1?

Keep the working APK and Magisk module together on your PICO. **Only the Windows receiver needs updating.** It works with both the original Beta 1 pair and the 1.0.1-test.1 pair.

1. Back up your receiver settings. Import **[LumaFace-VRCFT-0.6.6.zip](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/LumaFace-VRCFT-0.6.6.zip)** intact in VRCFaceTracking. Quit VRCFT from the system tray and reopen it. Check for **LumaFace · Unified PICO 0.6.6**.
2. Select **Fast profile**. In the new APK, turn off **Settings → Tongue and cheeks → Use PICO tongue extension** so the receiver gets both measurements. Beta 1 already sends both. Keep your saved calibration. For Wi-Fi, leave **USB only** off.
3. In a mirror, go from a horizontal tongue to a slow upward diagonal. Try the other side, then move diagonally down and retract. Look for an unexpected lift or a gap at the lip. Check normal speech too.

[Previous receiver 0.6.5](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1-test.1/LumaFace-VRCFT-0.6.5.zip)

**New installation?** The three install files are listed below. Use the exact APK and Magisk pair from this release. The text inside the Magisk ZIP predates the new Windows module. Follow this guide for the PC and use **0.6.6**.

**Before installing on the headset** · The PicoET base targets 5.13.7. Both library checks passed on one headset reporting 5.13.8. This does not establish support across builds. One restart during testing left a black screen. A power-button restart restored Android and the tracking service required a separate restart. The cause of the black screen remains unknown. Keep the original module available and run the firmware check first. [Test report](docs/TESTS.md)

![Home screen in English with firmware check, model selection and live expression preview](docs/images/home-en.png)

## Get the matching set

You need a rooted **PICO 4 Pro** with Magisk, a Windows PC running **VRCFaceTracking 5.4.5 or 6**, and an avatar that supports each direction you want to use.

| Test package | Where it goes |
| --- | --- |
| [`LumaFace-1.0.1-test.1.apk`](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/LumaFace-1.0.1-test.1.apk) | Install on the PICO. Check firmware before replacing your existing module. |
| [`LumaFace-Magisk-1.0.1-test.1.zip`](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/LumaFace-Magisk-1.0.1-test.1.zip) | Update PicoET-Enhance. The module checks the exact APK before passing camera frames. |
| [`LumaFace-VRCFT-0.6.6.zip`](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/LumaFace-VRCFT-0.6.6.zip) | Import the intact archive in VRCFaceTracking. |
| [`SHA256SUMS-1.0.1-PC-0.6.6.txt`](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/SHA256SUMS-1.0.1-PC-0.6.6.txt) | Check all three downloads. |

## Install

### 1 · Keep your working setup recoverable

Back up your current Magisk ZIP and VRCFT configuration. Turn off LAN camera broadcast in PicoET. Stop the old PicoFacialBridge, PC Studio and other tracking clients. Sideload the APK and select **Firmware check**. Use **Settings → Language** to switch between English, German and Simplified Chinese. The APK reads two PICO libraries locally without requesting root.

| Message | Next step |
| --- | --- |
| **PICO files match** | Both libraries match the supported base. Step 2 is required only for headset setup. |
| **Firmware mismatch** | Stop. Keep your working module. Do not install the LumaFace Magisk ZIP. |
| **Unable to verify** | The app could not read one or both libraries. The Magisk installer checks both again as root. Proceed only if it accepts both. Never bypass these checks. |

### 2 · Set up the local camera

In Magisk, select **Modules → Install from storage** and choose the matching Magisk ZIP. This replaces the existing `picoet-enhance` module under the same ID. If the check fails, stop. On success, reboot and wait about 20 seconds after Android finishes booting before opening any tracking clients.

Keep LAN camera broadcast off. The included PicoET settings panel is optional and may still appear in the launcher. LumaFace is the only tracking app to start for normal use. When upgrading an existing setup, check that eye and mouth expression inference are both enabled and **Full rate · 90 / 90 Hz** is selected in PicoET. Stop tracking before applying changes.

### 3 · Connect VRCFaceTracking

1. Disable other PICO receivers including the original UnifiedPicoModule. Leave PC Studio closed.
2. Open **Module Registry → Install Module from .zip**. Import the VRCFT ZIP as downloaded. Give **LumaFace · Unified PICO** eye and face ownership.
3. Fully quit and reopen VRCFT. Use the same trusted LAN on the PC and the headset. If needed, allow private-network UDP traffic on port 9030 for VRCFT. Do not expose this port to the internet.
4. Enable both system tracking settings on the headset. Open LumaFace, tap **Start tracking** and grant both permissions. Leave **USB only** off for Wi-Fi and Virtual Desktop. Once connected, you can put LumaFace in the background.

## Pick a mode

| Mode | Purpose |
| --- | --- |
| **Standard** | No calibration. Uses Wolala’s pretrained model after [DINOv3 license](PicoFacialBridge/bridge/src/main/assets/LICENSE-DINOV3.md) acceptance. CPU load can limit the rate of additional expressions. |
| **Fast profile** | For the highest update rate. A short headset-only calibration learns your poses. You can choose **PICO only** at the model prompt and still set up a fast profile. |
| **Use native PICO data only** | Check eye, jaw and base face tracking with the camera extension paused. |

## Teach LumaFace your expressions

Choose **Set up fast profile → Calibrate**. Wear the headset in your usual position. Left and right follow **your perspective**. Get into position during the purple countdown. Hold still during the green **Hold now** interval. A clean pass takes about 48 seconds.

1. Relax, open your mouth, smile and pucker. These poses help the profile distinguish speech and smiles from a visible tongue.
2. Puff only the left cheek, only the right, then both. Keep your jaw centred.
3. Stick your tongue straight out, then move it left, right, up and down.
4. Try all four diagonal directions. These and tongue roll are optional. If two poses look too similar, repeat the highlighted one more distinctly.

| Left cheek | Tongue up and right |
| --- | --- |
| ![Left cheek calibration target](docs/images/calibration-cheek.png) | ![Diagonal tongue calibration target](docs/images/calibration-tongue.png) |

*These are calibration targets captured in an Android emulator with generated frames. The camera rate in these screenshots describes the test input.*

## Check the result

**One PICO 4 Pro over USB** · The Fast profile averaged 88.3 new local mouth results per second over 140 seconds. Standard averaged 9.6 over 60 seconds. A two-second Fast sample dropped to 12.5. [Setup and test limits](docs/TESTS.md)

The bars show your cheeks and the dot follows your tongue. Compare the preview, the VRCFT values and finally your avatar. In Settings you can flip cheeks, horizontal tongue movement and vertical tongue movement separately.

| Indicator | What it counts |
| --- | --- |
| Eyes | Fresh, valid PICO eye samples. |
| Mouth | Fresh native mouth results from PICO. |
| Camera | Local IR frames arriving at the app. |
| Extra | New model predictions. The line below shows the rate sent to VRCFT. |

Recheck after a few minutes of PCVR streaming. VRCFT and VRChat have their own update rates. Sending 90 samples in one second does not guarantee 90 visible avatar updates.

In earlier releases, combining the two measurements kept one wearer’s tongue extended during sideways movement in VRChat. The new upward response still depends on calibration and avatar support.

<details>
<summary><strong>Troubleshooting</strong></summary>

- **No camera signal** · Use the APK and Magisk ZIP from the same release. Reboot with all old clients stopped. Keep PICO mouth inference enabled and select Standard or a valid fast profile.
- **Eyes only** · Check PICO face permissions, the face switch in LumaFace and VRCFT module ownership. Eye-only subscriptions pause the extra mouth stream.
- **Camera is fast, Extra is slow** · Try the fast profile. Smoothing adjusts responsiveness. Start with 110% sensitivity and 25 ms smoothing.
- **Preview works, avatar does not** · Check `CheekPuffLeft`, `CheekPuffRight`, `TongueOut`, `TongueLeft`, `TongueRight`, `TongueUp` and `TongueDown` in VRCFT and your avatar. A single shared cheek shape cannot represent both sides separately.
- **No connection** · Check Wi-Fi client isolation, firewall, the USB-only toggle and any old bridge process. See [USB mode and transport details](docs/ARCHITECTURE.md).
- **Language** · The new app, settings and calibration support three languages. The inherited advanced diagnostics use English or Chinese.

</details>

## Privacy and rollback

**Only changed the PC?** Restore your previous receiver ZIP and saved configuration, then restart VRCFT. Leave the headset alone. If needed, use the [original Beta 1 release](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.0-beta.1).

Raw mouth frames stay on the headset. The fast profile stores derived features and coefficients in private app storage. Delete them from Settings. Tracking values on the LAN are unencrypted and unauthenticated. Use a trusted network.

To revert, stop LumaFace and disable its VRCFT module. Reinstall your saved original Magisk ZIP and reboot. Check the original LAN camera switch before opening your old bridge. Restore the original receiver and configuration.

[Share a headset test](https://github.com/OopsItsLucy/LumaFace/issues/new?template=headset-en.yml) · A firmware mismatch is useful feedback too. Please leave out camera images and personal profiles.

## Source and credits

[Architecture and packet format](docs/ARCHITECTURE.md) · [Build](docs/BUILD.md) · [Verification and limitations](docs/TESTS.md) · [Licenses and sources](NOTICE.md)

An independent experimental adaptation of [WolalaQAQ’s PicoEnhance](https://github.com/WolalaQAQ/PicoEnhance). Thanks to WolalaQAQ, thoricelli and the contributors to PicoET-Enhance, PicoFacialBridge, UnifiedPicoModule and VRCFaceTracking.
