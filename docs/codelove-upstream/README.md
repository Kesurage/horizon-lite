<div align="center">

<img src="assets/icon-codelove.png" alt="CodeLove icon" width="136" />

# CodeLove

**Create with Lua. Play with LÖVE.**

A native Lua and LÖVE development environment for Android.

<p>
  <img src="https://img.shields.io/badge/Android-6.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white&labelColor=242436" alt="Android 6.0+" />
  <img src="https://img.shields.io/badge/Lua-A78BFA?style=for-the-badge&logo=lua&logoColor=white" alt="Lua" />
  <img src="https://img.shields.io/badge/L%C3%96VE-242436?style=for-the-badge" alt="LÖVE" />
  <img src="https://img.shields.io/badge/source%20version-1.3.0-A78BFA?style=for-the-badge&labelColor=242436" alt="Source version 1.3.0" />
  <a href="https://discord.gg/YGR2f76urQ"><img src="https://img.shields.io/badge/Discord-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Join the CodeLove Discord" /></a>
</p>

[Downloads](https://github.com/joa-no/CodeLove/releases) · [Community](#community) · [Screenshots](#screenshots) · [Features](#features) · [Installation](#installation) · [Build from source](#build-from-source) · [Licenses](#licenses--credits)

</div>

---

## Screenshots

<table>
  <tr>
    <td align="center"><img src="screenshots/editor.jpg" alt="Code editor" width="260" /></td>
    <td align="center"><img src="screenshots/project-explorer.jpg" alt="Project explorer" width="260" /></td>
  </tr>
  <tr>
    <td align="center"><strong>Code Editor</strong></td>
    <td align="center"><strong>Project Explorer</strong></td>
  </tr>
  <tr>
    <td align="center"><img src="screenshots/export.jpg" alt="APK export" width="260" /></td>
    <td align="center"><img src="screenshots/settings.jpg" alt="Settings" width="260" /></td>
  </tr>
  <tr>
    <td align="center"><strong>APK Export</strong></td>
    <td align="center"><strong>Settings</strong></td>
  </tr>
</table>

## About CodeLove

CodeLove combines a native Android interface, Sora Editor and the [LÖVE](https://love2d.org/) runtime. It is a code-first environment, not a visual game engine.

## Features

- Lua and LÖVE syntax highlighting, autocomplete, parameter hints, auto-pairs, indentation and line numbers.
- File tabs, explicit saving and direct project-folder access through Android's Storage Access Framework (SAF).
- Create, move, rename and delete files and folders.
- Run and restart projects with the integrated LÖVE runtime, or open `.love` archives directly and import them as editable projects.
- Inspect live logs, FPS, average frame time and the active renderer using a movable, resizable in-game console with adjustable background opacity.
- Select OpenGL or Vulkan for previews on supported devices.
- Check GitHub for official updates automatically or from Settings; downloads are verified before Android requests installation.
- Export `.love` archives, standalone signed APKs and Android App Bundles (`.aab`) offline.
- Portrait and landscape layouts, with adjustable split panels and automatically saved panel proportions in landscape mode.
- Slim, discreet editor scrollbars with full-size touch targets.
- Light/dark/system themes, six selectable interface accent colors, and English, Portuguese and Spanish localization.

CodeLove works directly with your selected project folder.

## Community

Join the [official CodeLove Discord](https://discord.gg/YGR2f76urQ) to ask questions, share your projects, suggest improvements and connect with other Lua and LÖVE developers. Settings includes direct links to Discord and the GitHub repository.

## Installation

Download and install the signed `app-release.apk` from [GitHub Releases](https://github.com/joa-no/CodeLove/releases/latest).

- **Minimum Android version:** Android 6.0 (API 23).
- **Architectures:** ARM64, ARMv7 and x86_64.

Android may require permission to install APKs from your browser, file manager or CodeLove itself when installing a verified in-app update. Compatibility with every device has not been verified. Back up your projects and signing keys before uninstalling a previous build; debug and official release signatures differ.

## Exporting games

Export standard `.love` files, standalone Android APKs or Android App Bundles directly on your device, without a build server. APKs can be installed directly; AABs are intended for app-store distribution and cannot be installed directly. Keep a secure backup of each game's signing key (`.p12`) and password. For game updates, retain the application ID and signing identity and increase the version code. Google Play App Signing may use a different distribution certificate. See the [APK export guide](docs/exportacao-apk.md) and [AAB export guide](docs/exportacao-aab.md). Store acceptance remains subject to the store's requirements.

## Built with

| Component | Technology |
| :-- | :-- |
| Android | Java, native Views |
| Editor | Sora Editor 0.24.7 |
| Scripting | Lua |
| Game runtime | LÖVE |
| Native integration | C/C++, CMake, Android NDK |
| Build system | Gradle |
| CI | GitHub Actions |

## Build from source

Requirements: JDK 17, Android SDK platform 37, NDK 27.3.13750724, CMake 3.21+, Python 3.9+, curl and a configured Android SDK environment.

```bash
git clone --recurse-submodules https://github.com/joa-no/CodeLove.git
cd CodeLove
```

Follow the [build and relink instructions](docs/rebuild-and-relink.md) to prepare the runtime template and compile CodeLove. For the exact release source, including native submodules and Sora Editor, use the corresponding source archive provided with the release rather than GitHub's automatic source ZIP.

Debug builds use the Android Gradle Plugin's automatically managed local debug key. Debug signatures may differ between build environments; never use a debug key for public releases.

See [development and validation](docs/development.md) for the test tools and manually dispatched CI workflows.

## Project structure

```text
app/src/main/       Shared Android and native runtime integration
app/src/normal/     CodeLove editor, workspace and offline exporter
app/src/embed/      Standalone game runtime
app/src/testOffline/ SDK-free Java checks
tools/              Export validation and source packaging tools
docs/               Developer documentation
.github/workflows/  Development CI and validation
```

See the [dependency inventory and validation](docs/dependency-audit.md) for technical details.

## Licenses & credits

Original CodeLove editor and tooling contributions: [GPL-3.0-only](LICENSE). Original CodeLove contributions to the standalone game runtime: [zlib](LICENSE-runtime.txt). LÖVE and all third-party components retain their respective terms and credits. See [licensing scope](LICENSING.md), [original notices](license.txt), and the documents available offline under **Settings → Licenses and credits → Licenses**. See also the [Terms of service](TERMS.md) for the GitHub edition.

The corresponding source, SHA-256 checksums and revision inventory are available in `codelove-source.zip` alongside the official APK on [GitHub Releases](https://github.com/joa-no/CodeLove/releases). See [rebuild and relink instructions](docs/rebuild-and-relink.md).

CodeLove is a modified distribution based on LÖVE and is not affiliated with or endorsed by the LÖVE project.

---

<div align="center">

**CodeLove — your Lua workspace, anywhere.**

<sub>Created by <a href="https://github.com/joa-no">joa-no</a> · Powered by <a href="https://love2d.org/">LÖVE</a></sub>

</div>
