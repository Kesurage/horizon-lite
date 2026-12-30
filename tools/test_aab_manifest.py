"""Independent protobuf fixture tests for the production Java manifest editor."""
from pathlib import Path
import subprocess
import tempfile
import unittest

NS = "http://schemas.android.com/apk/res/android"
OLD = "com.example.codelove.offlinetemplate"
NEW = "org.example.bundlecheck"
SUFFIX = ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"


def varint(n):
    n &= (1 << 64) - 1
    out = bytearray()
    while n > 127:
        out.append((n & 127) | 128)
        n >>= 7
    return bytes(out + bytes([n]))


def field(n, value):
    if isinstance(value, int):
        return varint(n << 3) + varint(value)
    if isinstance(value, str):
        value = value.encode()
    return varint(n << 3 | 2) + varint(len(value)) + value


def parse(data):
    pos = 0

    def read():
        nonlocal pos
        n = shift = 0
        while True:
            b = data[pos]
            pos += 1
            n |= (b & 127) << shift
            if not b & 128:
                return n
            shift += 7
    out = []
    while pos < len(data):
        tag = read()
        if tag & 7 == 0:
            value = read()
        elif tag & 7 == 2:
            length = read()
            value = data[pos:pos + length]
            pos += length
        else:
            raise ValueError("Unexpected fixture wire type")
        out.append((tag >> 3, value))
    return out


def values(data, n):
    return [v for k, v in parse(data) if k == n]


def one(data, n):
    return values(data, n)[0]


def attr(name, value, ns=NS):
    return field(1, ns) + field(2, name) + field(3, str(value)) + field(5, 123) + field(6,
        field(7, field(6, value)) if isinstance(value, int) else field(2, field(1, value)))


def element(name, attrs=(), children=()):
    return field(1, field(3, name) + b"".join(field(4, a) for a in attrs)
                 + b"".join(field(5, c) for c in children) + field(99, b"unknown"))


def attrs(node):
    return {one(a, 2).decode(): a for a in values(one(node, 1), 4)}


def text(a):
    return one(a, 3).decode()


def compiled_string(a):
    return one(one(one(a, 6), 2), 1).decode()


def children(node, name):
    return [x for x in values(one(node, 1), 5) if one(one(x, 1), 3).decode() == name]


def fixture(renderer_count=1, renderer_value=0):
    perms = [element("uses-permission", [attr("name", "android.permission." + n)])
             for n in ("INTERNET", "VIBRATE", "BLUETOOTH", "RECORD_AUDIO", "WAKE_LOCK")]
    perms += [element(t, [attr("name", OLD + SUFFIX)]) for t in ("permission", "uses-permission")]
    app = element("application", [attr("label", "Template"), attr("icon", "@drawable/game_launcher"),
                                  attr("roundIcon", "@drawable/game_launcher")],
                  [element("activity", [attr("name", "org.love2d.android.GameActivity"), attr("screenOrientation", -1)]),
                   element("provider", [attr("name", "androidx.startup.InitializationProvider"), attr("authorities", OLD + ".androidx-startup")])]
                  + [element("meta-data", [attr("name", "org.love2d.android.EXPORT_RENDERER"),
                                            attr("value", renderer_value)])] * renderer_count)
    return element("manifest", [attr("package", OLD, ""), attr("versionCode", 1), attr("versionName", "1.0")], perms + [app])


class ManifestTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.tmp.cleanup)
        cls.root = Path(cls.tmp.name)
        repo = Path(__file__).resolve().parents[1]
        base = repo / "app/src/normal/java/org/love2d/android"
        test = repo / "app/src/testOffline/java/org/love2d/android/OfflineAabManifestCheck.java"
        subprocess.run(["javac", "--release", "17", "-d", str(cls.root),
                        *[str(base / (n + ".java")) for n in ("OfflineAabManifest", "OfflineApkIdentity", "OfflineBinaryManifest")],
                        str(test)], check=True)

    def rewrite(self, data, orientation, permissions, icon, success=True, renderer=0):
        source, output = self.root / "source.pb", self.root / "output.pb"
        source.write_bytes(data)
        output.unlink(missing_ok=True)
        p = subprocess.run(["java", "-cp", str(self.root), "org.love2d.android.OfflineAabManifestCheck",
                            str(source), str(output), str(orientation), str(permissions), str(icon).lower(), str(renderer)],
                           capture_output=True)
        self.assertEqual(p.returncode == 0, success, p.stderr.decode())
        return output.read_bytes() if success else None

    def test_all_options(self):
        for orientation in (-1, 6, 7):
            for permissions in range(16):
                with self.subTest(orientation=orientation, permissions=permissions):
                    node = self.rewrite(fixture(), orientation, permissions, bool(permissions & 1))
                    root = attrs(node)
                    self.assertEqual(text(root["package"]), NEW)
                    self.assertEqual(compiled_string(root["versionName"]), "2.3.4")
                    self.assertEqual(one(one(one(root["versionCode"], 6), 7), 6), 123)
                    names = {text(attrs(x)["name"]) for x in children(node, "uses-permission")}
                    expected = {"android.permission.WAKE_LOCK", NEW + SUFFIX}
                    expected.update("android.permission." + n for bit, n in enumerate(("INTERNET", "VIBRATE", "BLUETOOTH", "RECORD_AUDIO")) if permissions & (1 << bit))
                    self.assertEqual(names, expected)
                    self.assertEqual(text(attrs(children(node, "permission")[0])["name"]), NEW + SUFFIX)
                    app = children(node, "application")[0]
                    self.assertEqual(compiled_string(attrs(app)["label"]), "Bundle Test Café")
                    self.assertEqual("icon" in attrs(app), bool(permissions & 1))
                    self.assertEqual("roundIcon" in attrs(app), bool(permissions & 1))
                    game = children(app, "activity")[0]
                    self.assertEqual(one(one(one(attrs(game)["screenOrientation"], 6), 7), 6), orientation & ((1 << 64) - 1))
                    self.assertEqual(compiled_string(attrs(children(app, "provider")[0])["authorities"]), NEW + ".androidx-startup")
                    self.assertEqual(one(one(node, 1), 99), b"unknown")

    def test_renderers(self):
        for renderer in (0, 1, 2):
            with self.subTest(renderer=renderer):
                node = self.rewrite(fixture(), 6, 3, True, renderer=renderer)
                app = children(node, "application")[0]
                metadata = children(app, "meta-data")
                self.assertEqual(len(metadata), 1)
                self.assertEqual(text(attrs(metadata[0])["name"]), "org.love2d.android.EXPORT_RENDERER")
                value = attrs(metadata[0])["value"]
                self.assertEqual(text(value), str(renderer))
                self.assertEqual(one(one(one(value, 6), 7), 6), renderer)
        for bad in (-1, 3):
            self.rewrite(fixture(), 6, 3, True, False, renderer=bad)
        for count in (0, 2):
            self.rewrite(fixture(count), 6, 3, True, False)
        for bad in ("opengl", 3):
            self.rewrite(fixture(renderer_value=bad), 6, 3, True, False)

    def test_invalid_input(self):
        self.rewrite(b"\x0a\xff", -1, 15, True, False)
        self.rewrite(fixture(), 99, 15, True, False)
        self.rewrite(fixture(), -1, 16, True, False)


if __name__ == "__main__":
    unittest.main()
