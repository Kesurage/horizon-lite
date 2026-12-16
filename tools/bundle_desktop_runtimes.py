#!/usr/bin/env python3
"""horizons-lite — bundle the official LÖVE 11.5 desktop runtimes into app assets.

Downloads once in CI (build-apk.yml) into app/src/normal/assets/desktop-runtimes/:
  - win64/  — the official love-11.5-win64.zip contents (love.exe + dlls)
  - linux/  — the official love-11.5-x86_64.AppImage

After this, PC and Linux export are FULLY OFFLINE on the phone:
no cloud-build needed, no PC friend needed. The app fuses the game into
these binaries directly on device (love.exe + .love concatenation).

Files land under assets/desktop-runtimes/ (untracked; CI regenerates them),
keeping the repo itself free of large binaries.
"""
import pathlib
import shutil
import subprocess
import sys
import urllib.request
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app" / "src" / "normal" / "assets" / "desktop-runtimes"
WIN_URL = "https://github.com/love2d/love/releases/download/11.5/love-11.5-win64.zip"
LINUX_URL = "https://github.com/love2d/love/releases/download/11.5/love-11.5-x86_64.AppImage"


def fetch(url: str, dest: pathlib.Path) -> None:
    for attempt in range(3):
        try:
            urllib.request.urlretrieve(url, dest)
            if dest.stat().st_size > 1_000_000:
                return
        except Exception as error:  # noqa: BLE001 - retry any network error
            print(f"retry {attempt + 1} for {url}: {error}")
            dest.unlink(missing_ok=True)
    raise SystemExit(f"could not fetch {url}")


def bundle_windows() -> None:
    win_dir = ASSETS / "win64"
    if win_dir.is_dir():
        shutil.rmtree(win_dir)
    win_dir.mkdir(parents=True)
    archive = ASSETS / "love-win64.zip"
    fetch(WIN_URL, archive)
    with zipfile.ZipFile(archive) as zf:
        for member in zf.namelist():
            if member.endswith("/"):
                continue
            target = win_dir / pathlib.Path(member).name
            with zf.open(member) as src, open(target, "wb") as out:
                shutil.copyfileobj(src, out)
    archive.unlink()
    love_exe = win_dir / "love.exe"
    if not love_exe.is_file() or love_exe.stat().st_size < 100_000:
        raise SystemExit("win64 bundle incomplete: love.exe missing or tiny")
    print("win64 runtime:", sum(f.stat().st_size for f in win_dir.iterdir()) // 1024, "KB")


def bundle_linux() -> None:
    linux_dir = ASSETS / "linux"
    linux_dir.mkdir(parents=True, exist_ok=True)
    app_image = linux_dir / "love.AppImage"
    if app_image.is_file() and app_image.stat().st_size > 1_000_000:
        print("linux AppImage already bundled, skipping")
        return
    fetch(LINUX_URL, app_image)
    if app_image.stat().st_size < 1_000_000:
        raise SystemExit("linux AppImage too small — download failed")


if __name__ == "__main__":
    ASSETS.mkdir(parents=True, exist_ok=True)
    bundle_windows()
    bundle_linux()
    subprocess.run(["ls", "-la", str(ASSETS / "win64")], check=False)
    subprocess.run(["ls", "-la", str(ASSETS / "linux")], check=False)
    print("desktop runtimes bundled OK")
