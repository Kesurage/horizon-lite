#!/usr/bin/env python3
"""Verify the actual game bundle payload and decoded manifest in manual CI."""
import argparse
from pathlib import Path
import xml.etree.ElementTree as ET
from zipfile import ZipFile
from prepare_aab_template import sha256, INDEX

NS = "{http://schemas.android.com/apk/res/android}"


def check(original, game, manifest, package, icon):
    root = ET.parse(manifest).getroot()
    assert root.attrib["package"] == package
    assert root.attrib[NS + "versionName"] == "2.3.4"
    assert root.attrib[NS + "versionCode"] == "123"
    app = root.find("application")
    assert app.attrib[NS + "label"] == "Bundle Test Café"
    assert (NS + "icon" in app.attrib) == icon
    assert (NS + "roundIcon" in app.attrib) == icon
    renderer = [a for a in app.findall("meta-data")
                if a.attrib[NS + "name"] == "org.love2d.android.EXPORT_RENDERER"]
    assert len(renderer) == 1 and renderer[0].attrib[NS + "value"] == ("1" if icon else "0")
    activity = next(a for a in app.findall("activity") if a.attrib[NS + "name"] == "org.love2d.android.GameActivity")
    assert activity.attrib[NS + "screenOrientation"] in ("6", "sensorLandscape")
    provider = next(a for a in app.findall("provider") if a.attrib[NS + "name"] == "androidx.startup.InitializationProvider")
    assert provider.attrib[NS + "authorities"] == package + ".androidx-startup"
    permissions = {a.attrib[NS + "name"] for a in root.findall("uses-permission")}
    assert {"android.permission.INTERNET", "android.permission.VIBRATE",
            package + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"} <= permissions
    assert not {"android.permission.BLUETOOTH", "android.permission.RECORD_AUDIO"} & permissions
    with ZipFile(original) as reference, ZipFile(game) as exported:
        names = set(exported.namelist())
        assert INDEX not in names and "base/assets/game.love" not in names
        assert exported.read("base/assets/main.lua") == b"function love.load() end"
        assert exported.read("base/assets/data/test.txt") == b"bundle asset"
        assert exported.read("base/assets/data/" + "á" * 40 + ".txt") == b"UTF-8 asset"
        assert "base/root/META-INF/CODELOVE.txt" in names
        for name in reference.namelist():
            if name.startswith("base/lib/") or (name.startswith("base/assets/") and ("license" in name or "notice" in name)) or name == "base/root/META-INF/CODELOVE-SOURCE.txt" or name == "base/resources.pb":
                if not name.endswith("/"):
                    assert sha256(reference, name) == sha256(exported, name), name
        changed = [n for n in names if n.startswith("base/res/") and n.endswith(".png") and sha256(reference, n) != sha256(exported, n)]
        assert len(changed) == (5 if icon else 0), changed
    print(f"Verified customized bundle {package}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    for arg in ("original", "game", "manifest"):
        parser.add_argument(arg, type=Path)
    parser.add_argument("package")
    parser.add_argument("--icon", action="store_true")
    args = parser.parse_args()
    check(args.original, args.game, args.manifest, args.package, args.icon)
