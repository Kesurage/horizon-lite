# Offline Android game export

CodeLove exports independently signed Android APKs for LÖVE games on the device, without hosting, a build server or an installed Android SDK.

## Exporting a game

Open a project containing `main.lua`, save your changes and select the **Android APK** option in the export format chooser. Edit the identity rows (game name, application ID, version name and code), optionally choose an image with a launcher-icon preview and select the native architecture. If no custom image is selected, the exported manifest omits both application icon attributes and Android supplies its native default icon. Tap an existing custom icon to replace it or restore the default. The fixed primary action generates the APK; saving configuration remains a secondary action; .love export is available directly in the format chooser. Generate or restore the game's PKCS#12 signing key, then save the APK through Android's document picker. CodeLove also exports standard `.love` archives.

## APK architecture

Select Universal (default) to preserve all native architectures in the bundled template, or choose ARM64 (`arm64-v8a`), ARMv7 (`armeabi-v7a`) or `x86_64` for a smaller device-specific APK. The selection is saved per project. Single-architecture exports include the ABI in the suggested filename. Only the native library directory for the chosen ABI is retained before alignment and signing; a missing or incomplete LÖVE/SDL runtime is rejected. Keep Universal for broad distribution when unsure.

## Size estimate and export progress

The Android settings panel estimates the retained runtime size for the selected ABI plus the saved project size, before project compression. The final signed APK may differ due to compression, icon replacement, alignment and signature overhead. The estimate uses SAF metadata in the background; if a provider does not report file sizes, the estimate is unavailable without blocking export.

Generation shows four real stages (archive, runtime preparation, assembly, signing and verification). The rounded progress bar represents completed stages, not elapsed time. After the signed APK is ready, Android opens the destination picker. Saving has a separate byte-based progress indicator and a final verification step, without artificial delays.

After the saved APK is verified, CodeLove offers to open the Android package installer using the selected document. Installation is optional and requires Android's confirmation; if the user declines or a document provider cannot hand off the file, the saved APK remains available for manual installation. If Android requires permission to install unknown apps, the user can grant it in system settings. Export errors display the failed stage, exception category and relevant recovery guidance, with a copyable report that excludes exception messages, paths, passwords and signing-key information.

The AndroidX dynamic receiver permission declaration and its matching use are rewritten to the game's application ID alongside the Startup provider authority, avoiding collisions between independently signed exported games. Previously exported APKs are not changed automatically.

## Adaptive launcher icons

When a custom image is selected, on Android 8 (API 26) and newer the standalone game uses an adaptive launcher icon with the selected square image as an inset foreground and an opaque neutral dark background. The launcher selects its own mask; the editor preview uses the same adaptive layers on supported devices. Older versions use the original five PNG densities. The existing icon selection works for both formats, without an additional image or a separate resource-table rewrite. Without a custom image the preview uses PackageManager.getDefaultActivityIcon(); the launcher may display its own variant. The existing template PNGs remain available for custom icon replacement, but are not selected by the default export. The background of custom adaptive icons is fixed; separately editable layers and themed monochrome icons are not part of this release.

## Editor notifications

Export and signing feedback use CodeLove's in-window notices, including over the configuration and signing dialogs. Text wraps without the native Android toast line limit; messages too tall for the current window can be scrolled and dismissed. Native notifications are retained for transient external archive/restart handoffs that finish their activity.

## Android orientation and permissions

The APK panel saves orientation and permissions per project. Automatic keeps the existing LÖVE window/orientation behavior. Horizontal and Vertical lock the exported runtime to the corresponding sensor orientation (both directions of that axis). These settings affect the exported APK, not the source project or the editor's own orientation.

Internet and Vibration are enabled by default; Bluetooth and Microphone are opt-in. The exporter removes unchecked permission declarations from the bundled binary manifest before signing. Bluetooth manages existing template declarations only; this does not add Bluetooth APIs or new Android permissions. Microphone access still requires Android runtime consent when enabled; a disabled microphone returns without requesting access. Other manifest permissions and features remain unchanged. The .love export does not embed Android-only settings.

## Signing and backups

- Keys are associated with the Android application ID, not the project folder.
- New keys require a password of at least 12 characters. CodeLove does not store the password.
- Local keys are kept in the app's private no-backup directory. Keep a separate `.p12` backup and its password before uninstalling CodeLove or clearing its data.
- Existing keys are not automatically overwritten. Restore a key when the application ID has no local signing identity.
- For game updates, retain the application ID and signing identity and increase the version code.

## Implementation

The export pipeline is located in `app/src/normal/java/org/love2d/android/`.

1. CI bundles an unsigned standalone LÖVE runtime template in CodeLove.
2. `GameExportArchive` reads the project via SAF, requires `main.lua`, validates paths and limits, and prepares a temporary `.love` archive.
3. `OfflineGameApk.writeUnsignedAssets` embeds the game, updates the manifest and icon, preserves native library alignment and adds `META-INF/CODELOVE.txt`.
4. `OfflineApkSigner` signs the APK with the game's PKCS#12 identity and verifies its signature.
5. `GameExportApk` saves the APK to the user-selected destination and verifies the written bytes.

Export does not modify the original project files. Exported games contain the standalone runtime, not the CodeLove editor or Sora Editor.

## Recovering an unavailable project

A persisted Android folder grant does not guarantee that the directory still exists. CodeLove checks the saved SAF project before restoring it. If a folder is moved, renamed, removed or its grant is unavailable, the editor remains usable and offers to select the project again. The previous registration is retained until a new selection replaces it; no settings, signing keys or project files are deleted by this recovery.

Regression checks on Android (use a disposable project, never a real signing key or valuable project):
- Select a project inside a granted folder, close CodeLove, rename or move the granted parent externally, then reopen. The editor must open without crashing and offer reselection.
- Repeat with a deleted project, a revoked grant, and a still-valid folder. The valid project must restore normally.
- Rename the granted folder while CodeLove is open, then return to the editor. Directory listing must report the access failure rather than crash; open unsaved tabs must not be discarded automatically.
- Install an updated CodeLove APK over an existing installation with an unavailable saved project. Confirm startup succeeds, settings remain unchanged, and a test signing identity remains accessible. Re-select a valid project and verify playback and export.

## Compatibility

The offline export flow, game installation and updates, and signing-key backup and restoration have been tested in CI and on Android, including a game with images and audio. Compatibility with every game and device is not guaranteed.

LÖVE may display a version warning if `t.version` in `conf.lua` differs from the bundled runtime. This does not necessarily indicate an export failure. CodeLove does not automatically change that setting.

AAB export uses the separate format-specific panel and offline pipeline described in [exportacao-aab.md](exportacao-aab.md). AAB export is under development in 1.2.4.

See [dependency inventory and validation](dependency-audit.md) and [runtime licensing and rebuild instructions](rebuild-and-relink.md).
