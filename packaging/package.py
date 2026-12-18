#!/usr/bin/env python3
"""Pair a signed APK with the local-only Magisk module and the isolated VRCFT receiver.
All paths are explicit. The upstream policy, service binaries and firmware guards are preserved.
"""

from pathlib import Path
import argparse, hashlib, json, os, re, shutil, stat, zipfile

BASE_SHA = "fa49360a50825fb2043d95fd328f96640213a887f6bc8750e75272768ad2498b"
VERSION = "1.0.1-test.1"
HERE = Path(__file__).resolve().parent


def sha(data):
    return hashlib.sha256(data).hexdigest()


def once(body, before, after):
    if body.count(before) != 1:
        raise ValueError(f"Unexpected upstream template for {before!r}")
    return body.replace(before, after)


# Write fixed timestamps and explicit Unix modes. A case-sensitive path and
# a flat receiver layout matter to Magisk and the VRCFT ZIP installer.
def entry(z, name, body, executable=False):
    if name.startswith("/") or ".." in Path(name).parts or name in z.namelist():
        raise ValueError(name)
    if isinstance(body, str):
        body = body.encode("utf-8")
    info = zipfile.ZipInfo(name, (2026, 12, 18, 0, 0, 0))
    info.external_attr = (stat.S_IFREG | (0o755 if executable else 0o644)) << 16
    info.compress_type = zipfile.ZIP_DEFLATED
    info.create_system = 3
    z.writestr(info, body)


def pack_magisk(base, local, out, digest):
    if sha(base.read_bytes()) != BASE_SHA:
        raise ValueError("Unexpected upstream Magisk archive")
    with zipfile.ZipFile(base) as original, zipfile.ZipFile(out, "w") as archive:
        for name in original.namelist():
            data = original.read(name)
            if name in ("bin/ptj_ipc_daemon", "bin/picoet-camera"):
                data = (local / Path(name).name).read_bytes()
                if not data.startswith(b"\x7fELF\x02\x01") or data[18:20] != b"\xb7\0":
                    raise ValueError("Expected AArch64 ELF")
            elif name == "module.prop":
                data = f"""id=picoet-enhance
name=PicoET-Enhance - LumaFace Local
version=2.9.0-luma.{VERSION}
versionCode=41
author=OopsItsLucy / PicoET-Enhance contributors
description=PICO 4 Pro. Local LumaFace camera and native eye/face processing. Replaces PicoET-Enhance 2.9.0 LAN camera mode. Use only with the matching APK. Reboot after installation. Experimental.
"""
            elif name == "service.sh":
                guard = once((local / "supervise.sh").read_text(), "@APK_SHA@", digest)
                data = once(
                    data.decode(),
                    "# A saved opt-in is reconciled independently of expression tuning. No flag means off.",
                    guard + "\n# Reconcile only the local adapter for the paired APK.",
                )
                key = '    "$MODDIR/bin/picoet-camera" reconcile'
                data = once(data, key, "    luma_check\n" + key)
            elif name == "uninstall.sh":
                data = once(
                    data.decode(),
                    'rmdir "$state"',
                    'rm -f "$state/lumaface.uid" "$state/lumaface.uid.new"\nrmdir "$state"',
                )
            elif name == "customize.sh":
                # Append only. The original two SHA-256 checks and permission operations are byte-identical.
                data += b'\nui_print "- LumaFace beta: replaces LAN camera with a local-only mouth channel."\nui_print "- Install the matching LumaFace APK and reboot. Keep other tracking apps closed at boot."\n'
            elif name == "README.md":
                entry(archive, "UPSTREAM.md", data)
                data = (HERE / "QUICKSTART.md").read_bytes()
            entry(archive, name, data, name.startswith("bin/") or name.endswith(".sh"))
        entry(
            archive,
            "LUMAFACE-NOTICE.txt",
            "LumaFace local-only camera adapter. MIT license.\nCopyright (c) 2026 OopsItsLucy\nDerived from PicoET-Enhance 2.9.0. Original licenses and notices included.\nPaired APK SHA-256: "
            + digest
            + "\n",
        )
    with zipfile.ZipFile(out) as z, zipfile.ZipFile(base) as stock:
        assert not z.testzip()
        assert z.read("customize.sh").startswith(stock.read("customize.sh"))
        assert z.read("service.sh").count(digest.encode()) == 1
        for name in [
            "hashes.sh",
            "picoet.sh",
            "sepolicy.rule",
            "bin/picoet-inject",
            "lib/libpicoet_hook.so",
            "lib/libptj_source.so",
            "lib/libpicoet_camera_jpeg.so",
        ]:
            assert z.read(name) == stock.read(name), name


# The host provides Core and SDK itself. Shipping duplicate host assemblies
# can break module loading, so the ZIP must contain exactly one DLL.
def pack_receiver(pc, out):
    meta = json.loads((pc / "module.json").read_text())
    config = json.loads((HERE / "UnifiedPicoModule.json").read_text())
    assert config["Source"] == "Bridge" and config["Bridge"]["Protocol"] == "BridgeSplit"
    assert config["Tongue"]["Enabled"] is False
    dll = meta["DllFileName"]
    with zipfile.ZipFile(out, "w") as z:
        entry(z, dll, (pc / "bin/Release/net10.0" / dll).read_bytes())
        for name in [
            "module.json",
            "LICENSE",
            "THIRD_PARTY_NOTICES.md",
            "THIRD_PARTY_NOTICES_zh.md",
        ]:
            entry(z, name, (pc / name).read_bytes())
        entry(z, "UnifiedPicoModule.json", (HERE / "UnifiedPicoModule.json").read_bytes())
        entry(z, "README.md", (HERE / "RECEIVER.md").read_bytes())
        entry(
            z,
            "LUMAFACE-NOTICE.txt",
            "LumaFace receiver extensions. MIT license.\nCopyright (c) 2026 OopsItsLucy\nBased on UnifiedPicoModule 0.6.0. Original licenses and notices included.\n",
        )
    with zipfile.ZipFile(out) as z:
        assert not z.testzip() and z.read(dll).startswith(b"MZ")
        assert [x for x in z.namelist() if x.endswith(".dll")] == [dll]


def receiver_path(pc, out):
    version = json.loads((pc / "module.json").read_text())["Version"]
    if not re.fullmatch(r"[0-9]+[.][0-9]+[.][0-9]+", version):
        raise ValueError("Invalid receiver version")
    return out / f"LumaFace-VRCFT-{version}.zip"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--receiver-only", action="store_true", help="Package only the PC receiver")
    for arg in ("apk", "base", "local", "pc", "out"):
        parser.add_argument("--" + arg, type=Path, required=arg in {"pc", "out"})
    opt = parser.parse_args()
    pair = (opt.apk, opt.base, opt.local)
    if opt.receiver_only:
        if any(pair):
            parser.error("--receiver-only does not take headset inputs")
        opt.out.mkdir(exist_ok=True, parents=True)
        receiver = receiver_path(opt.pc, opt.out)
        pack_receiver(opt.pc, receiver)
        receiver.chmod(0o644)
        print(sha(receiver.read_bytes()), "  ", receiver.name, sep="")
        return
    if not all(pair):
        parser.error("A paired build requires --apk, --base and --local")
    digest = sha(opt.apk.read_bytes())
    with zipfile.ZipFile(opt.apk) as apk:
        assert apk.testzip() is None
        assert "assets/pico_mouth50_lite_v2.onnx" in apk.namelist()
        assert (
            sha(apk.read("assets/pico_mouth50_lite_v2.onnx"))
            == "9e357658935f57f3c3573abba783db047db155984d892e1b387a4de1287ac8a0"
        )
        assert "assets/LICENSE-DINOV3.md" in apk.namelist()
        assert not any(
            n.endswith((".pgm", ".jks", ".keystore", "samples.bin", "patterns.bin"))
            for n in apk.namelist()
        )
    opt.out.mkdir(exist_ok=True, parents=True)
    app = opt.out / f"LumaFace-{VERSION}.apk"
    magisk = opt.out / f"LumaFace-Magisk-{VERSION}.zip"
    receiver = receiver_path(opt.pc, opt.out)
    pack_magisk(opt.base, opt.local, magisk, digest)
    pack_receiver(opt.pc, receiver)
    shutil.copyfile(opt.apk, app)
    for artifact in [app, magisk, receiver]:
        artifact.chmod(0o644)
        print(sha(artifact.read_bytes()), "  ", artifact.name, sep="")


if __name__ == "__main__":
    main()
