#!/usr/bin/env python3
"""Build a matched LumaFace release without installing anything on a headset or PC.

Every command runs relative to this checkout. Network downloads are restricted
to known inputs, checked against a SHA-256 digest or a Git commit. The user
provides a signing identity through the bridge's environment variables.
"""

import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
DEPS = ROOT / ".deps"
ANDROID = ROOT / "PicoFacialBridge"
ASSETS = ANDROID / "bridge/src/main/assets"
MODULE = ROOT / "UnifiedPicoModule"
CAMERA = Path("PicoET-Enhance/camera-source")
APK = ANDROID / "bridge/build/outputs/apk/release/bridge-release.apk"
BASE = DEPS / "picoet.zip"
WEIGHTS = ASSETS / "pico_mouth50_lite_v2.onnx"
SDK_COMMIT = "7add14873e398c4095d06913cdeee7a01fc43fab"
VRCFT = "https://github.com/benaclejames/VRCFaceTracking.git"
BASE_URL = (
    "https://github.com/WolalaQAQ/PicoET-Enhance/releases/download/"
    "v2.9.0/magisk-picoet-enhance-v2.9.0.zip"
)
MODEL_URL = (
    "https://huggingface.co/Wolala/picoet-mouth-models/resolve/"
    "mouth50-lite-v2/pico_mouth50_lite_v2.onnx"
)
BASE_HASH = "fa49360a50825fb2043d95fd328f96640213a887f6bc8750e75272768ad2498b"
MODEL_HASH = "9e357658935f57f3c3573abba783db047db155984d892e1b387a4de1287ac8a0"
LICENSE_HASH = "25d122eb8f5b880fd23c736fb6ea8018ee45c12237e00b8a86d14c653904999e"
METADATA_HASH = "a7237fac46fc5ca6e1e1a75ff011224a00e551bc919b7fcaa148c7461c987882"


def run(*args, cwd=ROOT, capture=False):
    """Use argument arrays, never interpolate a shell command or print secrets."""
    result = subprocess.run(
        [str(x) for x in args],
        cwd=cwd,
        check=True,
        stdout=subprocess.PIPE if capture else None,
        text=True,
    )
    return result.stdout.strip() if capture else None


def require(condition, note):
    if not condition:
        raise SystemExit(note)


def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def verify(path, expected):
    require(path.is_file() and digest(path) == expected, f"Missing or unexpected file: {path}")


def download(url, output, sha):
    # Reject an altered cache entry instead of silently replacing local files.
    if not output.exists():
        output.parent.mkdir(exist_ok=True, parents=True)
        with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
            candidate = Path(tmp) / "input"
            run(
                "curl",
                "--fail",
                "--silent",
                "--show-error",
                "--location",
                "--retry",
                "2",
                "--proto",
                "=https",
                "--proto-redir",
                "=https",
                "-o",
                candidate,
                url,
            )
            verify(candidate, sha)
            candidate.replace(output)
    verify(output, sha)


def inputs():
    verify(ASSETS / "LICENSE-DINOV3.md", LICENSE_HASH)
    verify(ASSETS / "pico_mouth50_lite_v2.json", METADATA_HASH)
    download(MODEL_URL, WEIGHTS, MODEL_HASH)
    download(BASE_URL, BASE, BASE_HASH)


def sdk_source():
    """Fetch one VRCFT revision. Leave any user-supplied checkout untouched."""
    supplied = os.getenv("VRCFT_SDK_SOURCE")
    folder = Path(supplied).resolve() if supplied else DEPS / "vrcft5"
    if not supplied and not folder.exists():
        DEPS.mkdir(exist_ok=True)
        with tempfile.TemporaryDirectory(dir=DEPS) as tmp:
            checkout = Path(tmp) / "vrcft"
            run("git", "init", "--quiet", checkout)
            run("git", "fetch", "--quiet", "--depth=1", VRCFT, SDK_COMMIT, cwd=checkout)
            run("git", "checkout", "--quiet", "--detach", SDK_COMMIT, cwd=checkout)
            checkout.rename(folder)
    require((folder / "VRCFaceTracking.Core").is_dir(), "Cannot find VRCFT Core")
    require(
        run("git", "rev-parse", "HEAD", cwd=folder, capture=True) == SDK_COMMIT,
        f"VRCFT SDK source must be {SDK_COMMIT}",
    )
    require(
        not run(
            "git", "status", "--porcelain", "--untracked-files=normal", cwd=folder, capture=True
        ),
        "Use a clean VRCFT SDK checkout.",
    )
    return folder


def receiver():
    # Build Core/SDK for compile-time references only. No host files enter the ZIP.
    src = sdk_source()
    sdk = MODULE / ".sdk"
    artifacts = sdk / "build"
    run(
        "dotnet",
        "build",
        src / "VRCFaceTracking.Core/VRCFaceTracking.Core.csproj",
        "-c",
        "Release",
        "--artifacts-path",
        artifacts,
        "--nologo",
    )
    for name in ("VRCFaceTracking.Core", "VRCFaceTracking.SDK"):
        shutil.copyfile(
            artifacts / "bin" / name / "release" / (name + ".dll"), sdk / (name + ".dll")
        )
    run("dotnet", "build", MODULE / "UnifiedPicoModule.csproj", "-c", "Release", "--nologo")


def android_home():
    home = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
    require(home, "Set ANDROID_HOME to the Android SDK.")
    return Path(home)


def compiler():
    ndk = os.getenv("ANDROID_NDK_HOME")
    path = Path(ndk) if ndk else android_home() / "ndk/26.1.10909125"
    require(
        (path / "source.properties").exists()
        and "26.1.10909125" in (path / "source.properties").read_text(),
        "Use Android NDK r26b (26.1.10909125).",
    )
    name = "clang++.exe" if os.name == "nt" else "clang++"
    choices = list(path.glob("toolchains/llvm/prebuilt/*/bin/" + name))
    require(len(choices) == 1, "Could not identify a unique NDK compiler.")
    return choices[0]


def native(replay=False):
    # Rebuild only the two local camera executables. Upstream firmware guards,
    # hook, injector and shared-memory shim stay byte-for-byte identical.
    run(sys.executable, "local-camera/controller.py")
    flags = [
        compiler(),
        "--target=aarch64-linux-android29",
        "-O3",
        "-std=c++17",
        "-Wall",
        "-Wextra",
        "-Werror",
        "-fvisibility=hidden",
        "-fstack-protector-strong",
        "-fPIE",
        "-pie",
        "-Wl,-z,relro,-z,now,-z,noexecstack,--exclude-libs,ALL",
        "-static-libstdc++",
        "-s",
        "-I" + str(CAMERA),
        "-I" + str(CAMERA / "core"),
    ]
    run(
        *flags,
        "local-camera/daemon.cpp",
        CAMERA / "platform.cpp",
        CAMERA / "tracking_demand.cpp",
        "local-camera/local_core.cpp",
        "-lbinder_ndk",
        "-ldl",
        "-o",
        "local-camera/ptj_ipc_daemon",
    )
    run(
        *flags,
        "local-camera/controller.cpp",
        CAMERA / "platform.cpp",
        "-ldl",
        "-o",
        "local-camera/picoet-camera",
    )
    if replay:
        run(*flags, "tests/producer.cpp", "-ldl", "-o", "tests/producer")
        verify(BASE, BASE_HASH)
        with zipfile.ZipFile(BASE) as stock:
            (DEPS / "libptj_source.so").write_bytes(stock.read("lib/libptj_source.so"))


def android(test=False):
    require(
        os.getenv("BRIDGE_KEYSTORE_FILE") and os.getenv("BRIDGE_KEYSTORE_PASSWORD"),
        "Set BRIDGE_KEYSTORE_FILE and BRIDGE_KEYSTORE_PASSWORD. See docs/BUILD.md.",
    )
    tasks = [":bridge:assembleRelease"]
    if test:
        tasks += [":bridge:assembleReleaseAndroidTest"]
    wrapper = ANDROID / ("gradlew.bat" if os.name == "nt" else "gradlew")
    run(wrapper, "--max-workers=4", *tasks, cwd=ANDROID)
    signer = "apksigner.bat" if os.name == "nt" else "apksigner"
    run(android_home() / "build-tools/35.0.0" / signer, "verify", "--verbose", APK)


def host_tests():
    build = DEPS / "tests"
    build.mkdir(exist_ok=True, parents=True)
    run(sys.executable, "-m", "unittest", "discover", "-s", "tests", "-p", "test_release.py")
    run("bash", "tests/run-host-tests.sh", cwd=ANDROID)
    for project, extra in (("TongueTests", [build / "managed.json"]), ("BridgeTcpTests", [])):
        run("dotnet", "run", "--project", MODULE / "tools" / project, "-c", "Release", "--", *extra)


def package():
    # Pair only after signing. The digest covers the entire APK, including its
    # signing block. Even a re-signed build needs its own matching module ZIP.
    dist = ROOT / "dist"
    manifest = run(
        sys.executable,
        "packaging/package.py",
        "--apk",
        APK,
        "--base",
        BASE,
        "--local",
        "local-camera",
        "--pc",
        MODULE,
        "--out",
        dist,
        capture=True,
    )
    for line in manifest.splitlines():
        sha, file = line.split()
        verify(dist / file, sha)
    (dist / "SHA256SUMS.txt").write_bytes((manifest + "\n").encode())
    print(manifest)
    run(sys.executable, "tools/verify_release.py", dist / "SHA256SUMS.txt")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "target", choices=["all", "inputs", "native", "receiver", "test", "app", "emulator-build"]
    )
    parser.add_argument(
        "--accept-dinov3",
        action="store_true",
        help="You have read and agree to the model license in the APK assets.",
    )
    args = parser.parse_args()
    require(sys.version_info >= (3, 11) and __debug__, "Use Python 3.11+ without -O.")
    os.chdir(ROOT)
    target = args.target
    emu = target == "emulator-build"
    if target in {"all", "inputs", "app", "emulator-build"}:
        require(args.accept_dinov3, "Read LICENSE-DINOV3.md before using --accept-dinov3.")
        inputs()
    if target in {"all", "native", "emulator-build"}:
        native(emu)
    if target in {"all", "receiver", "test", "emulator-build"}:
        receiver()
    if target == "receiver":
        # A Windows mapping change never needs Android keys, model weights,
        # firmware libraries, or an installation on a connected headset.
        run(sys.executable, "packaging/package.py", "--receiver-only",
            "--pc", MODULE, "--out", ROOT / "dist")
    if target in {"all", "test"}:
        host_tests()
    if emu:
        run(sys.executable, "tests/patterns.py")
        run("dotnet", "build", "tests/Loop/Loop.csproj", "-c", "Release", "--nologo")
    if target in {"app", "all", "emulator-build"}:
        android(emu)
    if target == "all":
        package()


if __name__ == "__main__":
    main()
