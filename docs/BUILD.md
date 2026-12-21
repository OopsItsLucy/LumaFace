# Build LumaFace from source

[English setup](../README.md) · [Deutsche Anleitung](../README.de.md) · [中文安装说明](../README.zh-CN.md) · [Architecture](ARCHITECTURE.md) · [Tests](TESTS.md)

This archive contains **PICO 1.1.0** and **VRCFT 0.6.7**. Only pair an APK with the Magisk ZIP made from the same signed APK. These steps build locally and do not install anything on your headset or computer.

## Build the PC receiver on its own

With Python 3.11+, Git and the .NET 10 SDK, use this command at the repository root.

```bash
python3 tools/build.py receiver
```

The result is `dist/LumaFace-VRCFT-0.6.7.zip`. The helper also prints its SHA-256 digest. This target skips the Android model, signing keys and Magisk. Release builds omit revision and symbol metadata tied to the checkout. Use a Debug build for symbols. Different SDK or dependency versions can still change a local hash.

## Toolchain

The tested environment was Apple Silicon, Python 3.12, JDK 17 and .NET SDK 10.0.405. The Python build helper discovers the Android NDK toolchain for the current host. Other build hosts have not been independently validated for this beta.

| Component | Required version or role |
| --- | --- |
| Python | 3.11 or later, standard library only, assertions enabled |
| Git, curl, Bash | Download pinned inputs and run the Java tests |
| JDK | 17, including javac and keytool |
| Android SDK | Platform 35, build-tools 35.0.0, NDK 26.1.10909125, CMake 3.22.1 |
| Gradle | Use the included 8.9 wrapper with its pinned distribution checksum |
| .NET | SDK 10 for the VRCFT module, Core and SDK references |
| Device target | ARM64, minimum Android API 29. The PICO bridge targets Android 10. |

## Building the matched set

Extract the source archive and open its top-level directory. The checkout already contains the required camera source files. The helper uses absolute paths for signing. Set `ANDROID_HOME`, `JAVA_HOME` and put your JDK, Git, curl, Bash, Python and .NET on `PATH`.

```bash
python3 tools/build.py --help
```

Read the [DINOv3 license](../PicoFacialBridge/bridge/src/main/assets/LICENSE-DINOV3.md) before downloading, using or distributing the bundled model. The `--accept-dinov3` flag confirms acceptance for a local model build. The standard APK contains licensed weights even if you only select Fast profile at runtime. You can run the host tests without downloading these weights.

### Sign with your own key

Keep the keystore and its backup outside the repository. Never paste credentials into source files, command history or public issues. Supply your existing keystore path, or create a personal signing key with the following example in Bash. Choose an unused absolute filename. Keep this key so Android can accept future updates signed by you.

```bash
read -r -p "New keystore path outside the checkout: " BRIDGE_KEYSTORE_FILE
export BRIDGE_KEYSTORE_FILE
export BRIDGE_KEY_ALIAS=bridge
keytool -genkeypair -storetype PKCS12 -keystore "$BRIDGE_KEYSTORE_FILE" \
  -alias "$BRIDGE_KEY_ALIAS" -keyalg RSA -keysize 3072 -validity 10000
```

Use a secret manager or read the password without echo. For a keystore with a separate key password, also supply `BRIDGE_KEY_PASSWORD`. The bridge uses the store password by default.

```bash
read -r -s -p "Keystore password: " BRIDGE_KEYSTORE_PASSWORD
printf '\n'
export BRIDGE_KEYSTORE_PASSWORD
python3 tools/build.py all --accept-dinov3
unset BRIDGE_KEYSTORE_PASSWORD BRIDGE_KEY_PASSWORD
```

Output is written to `dist/`. The helper checks the APK signature before hashing the APK and building the matching module. The public release renames the three-file manifest to `SHA256SUMS-1.1.0-PC-0.6.7.txt`. For a local consistency check run `(cd dist && shasum -a 256 -c SHA256SUMS.txt)` or use `sha256sum -c` on Linux. For Windows you can inspect a file with `Get-FileHash -Algorithm SHA256`.

[verify_release.py](../tools/verify_release.py) reads the three files without installing or extracting them. It checks the hashes against the manifest, compares the full APK digest with the Magisk service script and verifies the receiver version and DLL layout. Obtain the manifest from a trusted source. Matching checksums alone cannot authenticate a publisher or determine firmware compatibility.

```bash
# Built locally
python3 tools/verify_release.py dist/SHA256SUMS.txt

# Or place all four public downloads in one folder
python3 tools/verify_release.py /path/to/downloads/SHA256SUMS-1.1.0-PC-0.6.7.txt
```

**Never combine a locally rebuilt APK with the published Magisk ZIP.** The module checks the entire APK file. Signing, code changes and even build metadata change the digest. A different signing certificate also prevents an in-place Android update. Avoid uninstalling a working app without considering the loss of private calibration data.

## What the helper does

| Command after `python3 tools/build.py` | Action |
| --- | --- |
| `inputs --accept-dinov3` | Fetch the two hashed inputs. Check the existing model card data and license. |
| `native` | Generate the controller and daemon sources and compile the two ARM64 executables. |
| `receiver` | Fetch and build the pinned VRCFT 5.4.5 source and compile the .NET module and package its importable ZIP. |
| `test` | Build the receiver and run the package, Java and .NET host suites. No signing key required. |
| `app --accept-dinov3` | Build and verify the signed release APK. |
| `emulator-build --accept-dinov3` | Build separate replay fixtures and an instrumentation APK for a disposable ARM64 emulator. |
| `all --accept-dinov3` | Build components, run host tests, sign the APK and create both ZIPs and checksums. |

The SDK checkout is under `.deps/vrcft5`. To reuse a clean checkout, set `VRCFT_SDK_SOURCE` to its absolute path. Its commit must be `7add14873e398c4095d06913cdeee7a01fc43fab`. Only the two host reference DLLs are copied to the ignored `UnifiedPicoModule/.sdk/` build directory. The receiver archive contains exactly one DLL and its configuration.

[tools/build.py](../tools/build.py) records the source URLs and expected digests. The default Magisk input is [PicoET-Enhance 2.9.0](https://github.com/WolalaQAQ/PicoET-Enhance/releases/tag/v2.9.0). The default ONNX input is [Wolala's mouth50-lite-v2](https://huggingface.co/Wolala/picoet-mouth-models/tree/mouth50-lite-v2). The build uses the Gradle and NuGet repositories declared by the component projects.

[packaging/package.py](../packaging/package.py) verifies the upstream ZIP, preserves the two firmware checks and original hook libraries, checks the ARM64 executable headers, injects the final APK digest into the supervisor and enforces the VRCFT layout. Do not use Python optimization flags that disable assertions.

## Changing the code

- Edit [the local camera generator](../local-camera/controller.py) and [local camera core](../local-camera/local_core.cpp). Generated copies in `local-camera` are overwritten on the next build.
- The [Android app](../PicoFacialBridge/bridge/src/main/java/dev/pico/facialprobe) uses package ID `dev.pico.lumaface` while keeping the original Java namespace for JNI. Localized UI strings are in `res/values`, `res/values-de` and `res/values-zh`.
- The [Fast mapping](../UnifiedPicoModule/Mapping/FastTongueMotion.cs) applies the optional response after decoding. [Receiver settings](../packaging/RECEIVER.md) include a 0.6.5 compatibility preset.
- The [C# decoder](../UnifiedPicoModule/Protocol/HeadsetMouth.cs) and [Android encoder](../PicoFacialBridge/bridge/src/main/java/dev/pico/facialprobe/MouthMath.java) must agree on every byte. Extend the [protocol tests](../PicoFacialBridge/tests/LumaMathTest.java) and the [receiver tests](../UnifiedPicoModule/tools/TongueTests/Program.cs) together.
- The Android version reads 1.1.0 with version code 110. The receiver has its own version 0.6.7 and the base Magisk module has version code 42 under the existing `picoet-enhance` ID. The three release filenames and SHA-256 list identify the release.

See [the test instructions](TESTS.md) for a disposable emulator and the exact host revisions used during verification.
