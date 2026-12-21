#!/usr/bin/env python3
"""Check a downloaded LumaFace set without installing or extracting anything.

Give this script the SHA256SUMS file next to the three installers. Get the
manifest from a trusted source. This checks file integrity and pairing only.
Android verifies the app signature and Magisk checks firmware separately.
"""

import argparse
import hashlib
import json
from pathlib import Path
import re
import zipfile


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def field(archive, name):
    """Read only one small text entry. Refuse ambiguous duplicates."""
    require(archive.namelist().count(name) == 1, f"Missing or duplicate {name}")
    require(archive.getinfo(name).file_size <= 256 * 1024, f"Oversized {name}")
    return archive.read(name).decode("utf-8")


def verify(manifest):
    patterns = {
        "app": r"LumaFace-([0-9]+\.[0-9]+\.[0-9]+(?:-[a-z]+\.[0-9]+)?)\.apk",
        "magisk": r"LumaFace-Magisk-([0-9]+\.[0-9]+\.[0-9]+(?:-[a-z]+\.[0-9]+)?)\.zip",
        "pc": r"LumaFace-VRCFT-([0-9]+\.[0-9]+\.[0-9]+)\.zip",
    }
    require(manifest.stat().st_size <= 2048, "Unexpected manifest size")
    paths, versions, digests = {}, {}, {}
    for line in manifest.read_text(encoding="utf-8-sig").splitlines():
        # Accept the plain filenames emitted by packaging/package.py only.
        entry = re.fullmatch(r"([a-f0-9]{64})  ([a-zA-Z0-9.-]+)", line)
        require(entry, "Invalid manifest line")
        digest, name = entry.groups()
        for kind, pattern in patterns.items():
            match = re.fullmatch(pattern, name)
            if match:
                require(kind not in paths, f"Duplicate {kind} entry")
                paths[kind] = manifest.parent / name
                versions[kind], digests[kind] = match[1], digest
                break
        else:
            raise ValueError(f"Unexpected filename {name}")
    require(paths.keys() == patterns.keys(), "Need the APK, Magisk and VRCFT files")
    require(versions["app"] == versions["magisk"], "Headset versions differ")
    for kind, path in paths.items():
        require(path.is_file() and not path.is_symlink(), f"Missing regular file {path.name}")
        with path.open("rb") as stream:
            actual = hashlib.file_digest(stream, "sha256").hexdigest()
        require(actual == digests[kind], f"SHA-256 mismatch for {path.name}")

    with zipfile.ZipFile(paths["magisk"]) as archive:
        props = field(archive, "module.prop").splitlines()
        require("id=picoet-enhance" in props, "Unexpected Magisk ID")
        require("version=2.9.0-luma." + versions["app"] in props, "Unexpected Magisk version")
        script = field(archive, "service.sh").splitlines()
        pair = [line for line in script if line.startswith("LUMA_APK_SHA=")]
        require(pair == ["LUMA_APK_SHA=" + digests["app"]], "Magisk expects a different APK")
    with zipfile.ZipFile(paths["pc"]) as archive:
        meta = json.loads(field(archive, "module.json"))
        require(isinstance(meta, dict) and meta.get("Version") == versions["pc"],
                "Unexpected receiver version")
        require(meta.get("DllFileName") == "UnifiedPicoModule.dll", "Unexpected receiver name")
        dlls = [x for x in archive.namelist() if x.lower().endswith(".dll")]
        require(dlls == ["UnifiedPicoModule.dll"], "Unexpected DLL layout")
    return versions


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path, help="Local SHA256SUMS*.txt file")
    try:
        versions = verify(parser.parse_args().manifest)
    except (OSError, ValueError, zipfile.BadZipFile, RuntimeError) as error:
        parser.exit(1, f"STOP · {error}\n")
    print(f"OK · SHA-256 × 3 · APK + Magisk {versions['app']} · VRCFT {versions['pc']}")


if __name__ == "__main__":
    main()
