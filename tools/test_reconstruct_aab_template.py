"""Exercise the production Java reconstructor with the Python overlay producer."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from zipfile import ZipFile

from prepare_aab_template import ABIS, INDEX, REQUIRED, prepare


class ReconstructionTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.classes = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.classes.cleanup)
        root = Path(__file__).resolve().parents[1]
        subprocess.run(["javac", "--release", "17", "-d", cls.classes.name,
                        str(root / "app/src/normal/java/org/love2d/android/OfflineAabTemplate.java"),
                        str(root / "app/src/testOffline/java/org/love2d/android/OfflineAabTemplateCheck.java")], check=True)

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.apk, self.aab, self.overlay, self.result = [Path(tmp.name) / n for n in
                                                        ("runtime.apk", "runtime.aab", "overlay.zip", "result.aab")]
        self.lib = "lib/arm64-v8a/liblove.so"
        self.apk_entries = {f"lib/{abi}/liblove.so": abi.encode() for abi in ABIS}
        self.apk_entries["META-INF/CODELOVE-SOURCE.txt"] = b"rev"
        self.bundle_entries = {n: b"fixture" for n in REQUIRED}
        self.bundle_entries.update({"base/" + n: v for n, v in self.apk_entries.items() if n.startswith("lib/")})
        self.bundle_entries["base/root/META-INF/CODELOVE-SOURCE.txt"] = b"rev"
        self.bundle_entries["BUNDLE-METADATA/other/data"] = b"meta"
        self.write(self.apk, self.apk_entries)
        self.write(self.aab, self.bundle_entries)
        prepare(self.apk, self.aab, self.overlay)

    @staticmethod
    def write(path, entries):
        with ZipFile(path, "w") as archive:
            for name, data in entries.items():
                archive.writestr(name, data)

    def change_overlay(self, change):
        with ZipFile(self.overlay) as archive:
            entries = {name: archive.read(name) for name in archive.namelist()}
        change(entries)
        self.write(self.overlay, entries)

    def reconstruct(self, success):
        run = subprocess.run(["java", "-cp", self.classes.name,
                              "org.love2d.android.OfflineAabTemplateCheck",
                              str(self.apk), str(self.overlay), str(self.result)], capture_output=True)
        self.assertEqual(run.returncode == 0, success, run.stderr.decode())
        if success:
            with ZipFile(self.overlay) as overlay:
                estimate = int(overlay.read(INDEX).decode().splitlines()[0].rsplit("\t", 1)[1])
            self.assertEqual(int(run.stdout.decode().strip()), estimate)
            with ZipFile(self.result) as archive:
                self.assertEqual({name: archive.read(name) for name in archive.namelist()}, self.bundle_entries)
        else:
            self.assertEqual(self.result.stat().st_size, 0)

    def test_roundtrip(self):
        self.reconstruct(True)

    def test_library_digest(self):
        self.apk_entries[self.lib] = b"x" * len(self.apk_entries[self.lib])
        self.write(self.apk, self.apk_entries)
        self.reconstruct(False)

    def test_source_revision(self):
        self.apk_entries["META-INF/CODELOVE-SOURCE.txt"] = b"old"
        self.write(self.apk, self.apk_entries)
        self.reconstruct(False)

    def test_unindexed_library(self):
        self.apk_entries["lib/arm64-v8a/libextra.so"] = b"x"
        self.write(self.apk, self.apk_entries)
        self.reconstruct(False)

    def test_invalid_size_estimate(self):
        def corrupt(entries):
            lines = entries[INDEX].decode().splitlines()
            lines[0] = lines[0].rsplit("\t", 1)[0] + "\t0"
            entries[INDEX] = ("\n".join(lines) + "\n").encode()
        self.change_overlay(corrupt)
        self.reconstruct(False)

    def test_duplicate_index_entry(self):
        self.change_overlay(lambda e: e.__setitem__(INDEX, e[INDEX] + e[INDEX].splitlines()[1] + b"\n"))
        self.reconstruct(False)

    def test_duplicate_native_payload(self):
        self.change_overlay(lambda e: e.__setitem__("base/" + self.lib, b"x"))
        self.reconstruct(False)

    def test_missing_resources(self):
        self.change_overlay(lambda e: e.pop("base/resources.pb"))
        self.reconstruct(False)


if __name__ == "__main__":
    unittest.main()
