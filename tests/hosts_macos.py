#!/usr/bin/env python3
"""Exercise both pinned VRCFT hosts and their ZIP installers in disposable profiles.

Apple Silicon only. For Windows see UnifiedPicoModule/tools/test-compatibility.ps1.
Pass only a trusted local receiver archive. A module is executable code.
"""

import json
import os
from pathlib import Path
import platform
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
DEPS = ROOT / ".deps"
V5 = "7add14873e398c4095d06913cdeee7a01fc43fab"
V6 = "3d36379253d26961560d84acecd01d509aea467a"


def checked(*args, **kwargs):
    return subprocess.run([str(x) for x in args], check=True, **kwargs)


def native_fixture(src, destination):
    """Align the Mach-O symbol string table of the test copy on Apple Silicon.

    The upstream 6.0 Rust library can fail dyld validation after strip. Move
    only the string table into existing padding in the link-edit section.
    No OSC code, SDK source or released module is written by this step.
    """
    checked("xcrun", "strip", "-x", "-o", destination, src)
    data = bytearray(destination.read_bytes())
    pos = 32
    offset = size = limit = pointer = None
    for _ in range(struct.unpack_from("<I", data, 16)[0]):
        command, length = struct.unpack_from("<II", data, pos)
        if command == 2:
            offset, size = struct.unpack_from("<II", data, pos + 16)
            pointer = pos + 16
        if command == 29:
            limit = struct.unpack_from("<I", data, pos + 8)[0]
        pos += length
    if not (offset and size and limit and pointer):
        raise ValueError("Unexpected local fixture layout")
    pad = (-offset) % 8
    if pad:
        if offset + size + pad > limit or any(data[offset + size : limit]):
            raise ValueError("Cannot safely align this test copy")
        data[offset + pad : offset + size + pad] = data[offset : offset + size]
        data[offset : offset + pad] = bytes(pad)
        struct.pack_into("<I", data, pointer, offset + pad)
        destination.write_bytes(data)
    checked("codesign", "-s", "-", "--force", destination)
    checked("codesign", "--verify", destination)


def test(version, commit, package):
    src = DEPS / f"vrcft{version}"
    head = subprocess.check_output(["git", "-C", src, "rev-parse", "HEAD"], text=True).strip()
    if head != commit or subprocess.check_output(["git", "-C", src, "status", "--porcelain"]):
        raise ValueError(f"Prepare a clean {src} checkout at {commit}")
    project = ROOT / "UnifiedPicoModule/tools/CompatibilityTests/CompatibilityTests.csproj"
    output = Path(tempfile.mkdtemp(prefix=f"host-{version}-", dir=DEPS))
    profile = output / "profile"
    dll = output / "UnifiedPicoModule.dll"
    with zipfile.ZipFile(package) as archive:
        dll.write_bytes(archive.read(dll.name))
    checked(
        "dotnet",
        "build",
        project,
        "-c",
        "Release",
        "--artifacts-path",
        output,
        f"-p:HostSource={src}",
        f"-p:ModuleDll={dll}",
        f"-p:NativeHost={str(version==6).lower()}",
        "--nologo",
    )
    folder = output / "bin/CompatibilityTests/release"
    if version == 6:
        native_fixture(
            src / "VRCFaceTracking/runtimes/osxarm64/fti_osc.dylib", folder / "fti_osc.dylib"
        )
    else:
        shutil.copyfile(src / "fti_osc.dylib", folder / "fti_osc.dylib")
    # Both .NET and Core Foundation may resolve application-data directories.
    # The test checks the resolved paths again before invoking the installer.
    for name in ("config", "Library/Preferences", "Library/Application Support", ".config", "tmp"):
        (profile / name).mkdir(parents=True, exist_ok=True)
    env = os.environ.copy()
    for key in ("APPDATA", "LOCALAPPDATA", "XDG_CONFIG_HOME"):
        env[key] = str(profile / "config")
    for key in ("TMPDIR", "TEMP", "TMP"):
        env[key] = str(profile / "tmp")
    env.update(HOME=str(profile), CFFIXED_USER_HOME=str(profile), LUMA_TEST_ZIP=str(package))
    result = output / "results.json"
    checked("dotnet", folder / "CompatibilityTests.dll", result, cwd=profile, env=env)
    report = json.loads(result.read_text())
    if report["failures"] or not any(
        r["name"] == "local-package-manifest-dll-and-settings" for r in report["results"]
    ):
        raise RuntimeError("Host compatibility check failed")
    print(f'VRCFT {report["core"]} · {len(report["results"])} passed · {result}')


if __name__ == "__main__":
    if platform.system() != "Darwin" or platform.machine() != "arm64" or len(sys.argv) != 2:
        raise SystemExit("On Apple Silicon run python3 tests/hosts_macos.py <trusted-receiver.zip>")
    for v, rev in ((5, V5), (6, V6)):
        test(v, rev, Path(sys.argv[1]).resolve())
