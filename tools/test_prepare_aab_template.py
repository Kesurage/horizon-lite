from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile

from prepare_aab_template import ABIS, DEBUG_PREFIX, HEADER, INDEX, REQUIRED, prepare


class TemplateTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.apk, self.bundle, self.output = [Path(self.tmp.name) / n for n in
                                               ("runtime.apk", "runtime.aab", "overlay.zip")]
        self.libs = {f"lib/{abi}/liblove.so": abi.encode() for abi in ABIS}
        self.provenance = "META-INF/CODELOVE-SOURCE.txt"
        self.notice = "assets/runtime-licenses.txt"
        self.apk_entries = {**self.libs, self.provenance: b"revision", self.notice: b"license"}
        self.bundle_entries = {n: b"fixture" for n in REQUIRED}
        self.bundle_entries.update({"base/" + n: b for n, b in self.libs.items()})
        self.bundle_entries.update({"base/root/" + self.provenance: b"revision",
                                    "base/" + self.notice: b"license",
                                    DEBUG_PREFIX + "symbols": b"optional",
                                    "BUNDLE-METADATA/other/data": b"preserve"})

    def write_inputs(self):
        for path, data in ((self.apk, self.apk_entries), (self.bundle, self.bundle_entries)):
            with ZipFile(path, "w") as archive:
                for name, content in data.items():
                    archive.writestr(name, content)

    def test_shared_libraries_and_metadata(self):
        self.write_inputs()
        self.assertEqual(prepare(self.apk, self.bundle, self.output), 3)
        with ZipFile(self.output) as overlay:
            index = overlay.read(INDEX).decode().splitlines()
            self.assertEqual(overlay.namelist()[0], INDEX)
            header, estimate = index[0].rsplit("\t", 1)
            self.assertEqual(header, HEADER)
            self.assertGreater(int(estimate), 0)
            self.assertEqual({r.split("\t")[2] for r in index[1:]}, {"base/" + n for n in self.libs})
            expected = {n for n in self.bundle_entries if not n.startswith(("base/lib/", DEBUG_PREFIX))}
            self.assertEqual(set(overlay.namelist()), expected | {INDEX})
            for name in expected:
                self.assertEqual(overlay.read(name), self.bundle_entries[name])

    def test_estimate_uses_compressed_runtime(self):
        lib = "lib/arm64-v8a/liblove.so"
        payload = b"x" * 100000
        self.apk_entries[lib] = payload
        self.bundle_entries["base/" + lib] = payload
        self.write_inputs()  # Stored input entries, like native libraries in APKs.
        prepare(self.apk, self.bundle, self.output)
        with ZipFile(self.output) as overlay:
            estimate = int(overlay.read(INDEX).decode().splitlines()[0].rsplit("\t", 1)[1])
            self.assertLess(estimate, len(payload) // 10)

    def test_mismatched_library(self):
        self.bundle_entries["base/lib/arm64-v8a/liblove.so"] = b"different"
        self.write_inputs()
        with self.assertRaisesRegex(ValueError, "Native library differs"):
            prepare(self.apk, self.bundle, self.output)
        self.assertFalse(self.output.exists())

    def test_missing_abi_library(self):
        del self.bundle_entries["base/lib/arm64-v8a/liblove.so"]
        self.write_inputs()
        with self.assertRaisesRegex(ValueError, "sets differ"):
            prepare(self.apk, self.bundle, self.output)

    def test_missing_notice(self):
        del self.bundle_entries["base/" + self.notice]
        self.write_inputs()
        with self.assertRaisesRegex(ValueError, "notice differs"):
            prepare(self.apk, self.bundle, self.output)

    def test_signed_bundle_rejected(self):
        self.bundle_entries["META-INF/TEST.RSA"] = b"signature"
        self.write_inputs()
        with self.assertRaisesRegex(ValueError, "unsigned AAB"):
            prepare(self.apk, self.bundle, self.output)

    def test_missing_manifest(self):
        del self.bundle_entries["base/manifest/AndroidManifest.xml"]
        self.write_inputs()
        with self.assertRaisesRegex(ValueError, "required"):
            prepare(self.apk, self.bundle, self.output)


if __name__ == "__main__":
    unittest.main()
