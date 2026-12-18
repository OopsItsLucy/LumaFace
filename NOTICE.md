# Credits, licenses and build inputs

[English](README.md) · [Deutsch](README.de.md) · [简体中文](README.zh-CN.md)

LumaFace is an independent community project by OopsItsLucy. The [MIT license](LICENSE) covers original LumaFace code, graphics and documentation. The bundled model and third-party components keep their own terms. This project is unaffiliated with PICO, VRChat, VRCFaceTracking, Meta and the upstream maintainers.

## Upstream projects

Thanks to **WolalaQAQ** for the [PicoEnhance project family](https://github.com/WolalaQAQ/PicoEnhance), and to **thoricelli** and the other original contributors. The same upstream revisions underpin both Beta 1 and this preview.

| Component | Origin | Included notices |
| --- | --- | --- |
| Android native bridge and original tracking transport | [PicoFacialBridge at 8870e11](https://github.com/WolalaQAQ/PicoFacialBridge/tree/8870e1153bbbead7f8419ed572333bee48595c0b) | [MIT](PicoFacialBridge/LICENSE) · [Notices](PicoFacialBridge/THIRD_PARTY_NOTICES.md) |
| Camera controller, IPC and system integration | [PicoET-Enhance v2.9.0](https://github.com/WolalaQAQ/PicoET-Enhance/tree/022fb076e1ccd7a1f22e3e87fc200e5bbba9b9e2) | [MIT](PicoET-Enhance/LICENSE) · [Notices](PicoET-Enhance/THIRD_PARTY_NOTICES.md) |
| Receiver, mapping, settings and compatibility suite | [UnifiedPicoModule 0.6.0](https://github.com/WolalaQAQ/UnifiedPicoModule/tree/2f848b5d4b8182255d82857399b1b18e44aad85c) | [MIT](UnifiedPicoModule/LICENSE) · [Notices](UnifiedPicoModule/THIRD_PARTY_NOTICES.md) · [中文](UnifiedPicoModule/THIRD_PARTY_NOTICES_zh.md) |

The Magisk archive is based on the [published 2.9.0 ZIP](https://github.com/WolalaQAQ/PicoET-Enhance/releases/tag/v2.9.0). The build uses selected upstream camera sources, replaces the controller and daemon, adds local app pairing, and retains the original injector, hook, vendor-file checks, settings panel, third-party notices and library licenses. The headset supplies its own PICO system libraries. The inherited `UPSTREAM.md` inside the ZIP documents the original project. For current LumaFace setup, follow the [project guide](README.md) and [Windows receiver notes](packaging/RECEIVER.md). The Magisk ZIP retains its original in-box guide so the tested archive stays byte-identical. Its PC receiver reference predates 0.6.5.

## Model and runtime

The Standard mode includes **[Wolala's pico_mouth50_lite_v2](https://huggingface.co/Wolala/picoet-mouth-models/tree/mouth50-lite-v2)**. Its weights were distilled from DINOv3-based teachers. The [DINOv3 license](PicoFacialBridge/bridge/src/main/assets/LICENSE-DINOV3.md) applies to these materials. It accompanies the model in the APK. Read the [upstream model card](PicoFacialBridge/bridge/src/main/assets/licenses/MouthModel.md) and [channel metadata](PicoFacialBridge/bridge/src/main/assets/pico_mouth50_lite_v2.json). The card's PC Studio instructions describe a different integration. LumaFace runs inference locally.

- Microsoft ONNX Runtime for Android 1.24.3 · [MIT license](PicoFacialBridge/bridge/src/main/assets/licenses/ORT-LICENSE) · [Third-party notices](PicoFacialBridge/bridge/src/main/assets/licenses/ORT-ThirdPartyNotices.txt)
- Gradle wrapper · [Gradle license](PicoFacialBridge/gradle/wrapper/GRADLE-LICENSE.txt) · [Notice](PicoFacialBridge/gradle/wrapper/GRADLE-NOTICE.txt)
- VRCFaceTracking · [5.4.5 source](https://github.com/benaclejames/VRCFaceTracking/tree/7add14873e398c4095d06913cdeee7a01fc43fab) · [6.0 source](https://github.com/benaclejames/VRCFaceTracking/tree/3d36379253d26961560d84acecd01d509aea467a). The PC ZIP contains the module and configuration only, with documentation and notices. SDK and host binaries are supplied by VRCFT.

## Release verification

Use `SHA256SUMS-1.0.1-PC-0.6.6.txt` for [LumaFace v1.0.1](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.1). All three payloads are byte-identical to [Test 2](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.1-test.2). The APK and Magisk archive retain their paired 1.0.1-test.1 build identifiers. The receiver is 0.6.6. Its in-box guide still links to the Test 2 release with the same files. Use `SHA256SUMS-1.0.1-test.1-PC-0.6.5.txt` for the [1.0.1-test.1 release](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.1-test.1). The [Beta 1 pre-release](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.0-beta.1) has separate checksums for its earlier binaries. The APK's signing certificate SHA-256 fingerprint is `8e51b7eed41020e12f901ce46bcc98fc836a04d384c29b03af71345052afaee8`. This public fingerprint identifies the signing certificate. It differs from the per-file hash used by the local pairing check.

Screenshots are from an Android emulator. Calibration targets are shown with generated input. The public source, source archive and installable packages exclude personal calibration data, raw face recordings and signing keys.
