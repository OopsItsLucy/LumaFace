"""Small offline fixtures for the release checker. No real APK, DLL or signing key."""

import hashlib
from pathlib import Path
import tempfile
import unittest
import zipfile

from tools.verify_release import verify


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        self.manifest = root / "SHA256SUMS.txt"
        self.app = root / "LumaFace-1.1.0.apk"
        self.magisk = root / "LumaFace-Magisk-1.1.0.zip"
        self.receiver = root / "LumaFace-VRCFT-0.6.7.zip"
        self.app.write_bytes(b"synthetic test payload")
        with zipfile.ZipFile(self.magisk, "w") as archive:
            archive.writestr("module.prop", "id=picoet-enhance\nversion=2.9.0-luma.1.1.0\n")
            archive.writestr("service.sh", "LUMA_APK_SHA=" + self.digest(self.app))
        with zipfile.ZipFile(self.receiver, "w") as archive:
            archive.writestr("module.json",
                             '{"Version":"0.6.7","DllFileName":"UnifiedPicoModule.dll"}')
            archive.writestr("UnifiedPicoModule.dll", b"fixture")
        self.save_manifest()

    @staticmethod
    def digest(path):
        return hashlib.sha256(path.read_bytes()).hexdigest()

    def save_manifest(self):
        self.manifest.write_text("".join(
            f"{self.digest(p)}  {p.name}\n" for p in (self.app, self.magisk, self.receiver)
        ), encoding="utf-8")

    def test_correct_pair(self):
        self.assertEqual(verify(self.manifest)["pc"], "0.6.7")

    def test_corrupt_file(self):
        self.receiver.write_bytes(b"short transfer")
        with self.assertRaisesRegex(ValueError, "SHA-256 mismatch"):
            verify(self.manifest)

    def test_different_apk_even_with_refreshed_manifest(self):
        self.app.write_bytes(b"different signing build")
        self.save_manifest()
        with self.assertRaisesRegex(ValueError, "different APK"):
            verify(self.manifest)

    def test_duplicate_receiver(self):
        with zipfile.ZipFile(self.receiver, "a") as archive:
            archive.writestr("Other.dll", b"fixture")
        self.save_manifest()
        with self.assertRaisesRegex(ValueError, "DLL layout"):
            verify(self.manifest)

    def test_incomplete_or_unexpected_manifest(self):
        lines = self.manifest.read_text(encoding="utf-8").splitlines()
        for example in (lines[1:], lines + lines[:1], ["0" * 64 + "  ../file.apk"] + lines):
            self.manifest.write_text("\n".join(example), encoding="utf-8")
            with self.assertRaises(ValueError):
                verify(self.manifest)
