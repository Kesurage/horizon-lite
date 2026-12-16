# Rebuilding and relinking CodeLove and the game runtime

For the current public [CodeLove 1.2.0 release](https://github.com/joa-no/CodeLove/releases/tag/v1.2.0), download and verify the corresponding source archive, inventory and checksums from that specific release. Do not substitute a previous release's archive or GitHub's automatic source ZIP.

The following historical validation is retained for provenance. The [CodeLove 1.0.0 release](https://github.com/joa-no/CodeLove/releases/tag/v1.0.0) includes the matching source archive, inventory and checksums from build #563. The unmodified archive rebuild and modified-library tests passed in CI; the separately identified modified-library test APK was also tested on Android.

## Identify the source

Read `META-INF/CODELOVE-SOURCE.txt` from the APK as a ZIP archive. It records the exact CodeLove revision and pinned native submodules. Checkout that revision, not the latest branch:

```sh
git clone https://github.com/joa-no/CodeLove.git
cd CodeLove
git checkout <revision-from-apk>
git submodule update --init --recursive
```

Requirements: JDK 17, Android SDK platform 37, Android NDK 27.3.13750724, CMake 3.21+ and Python 3.9+. For exact release build inputs see app/build.gradle, gradle/wrapper/gradle-wrapper.properties and .github/workflows/main.yml.

## Standalone runtime / OpenAL Soft

OpenAL Soft source is in `app/src/main/cpp/megasource/libs/openal-soft`. Its original COPYING is included in the native notices; preserve applicable LGPL terms. Modify the library there and rebuild the standalone runtime with the same Android ABI configuration. Follow the workflow's placeholder creation and `assembleEmbedNoRecordRelease` command. Replace the embedded game with the original game assets using the offline export tooling. Keep the original game content and notices, and sign the rebuilt APK with a key you control.

## CodeLove editor / Sora Editor

Sora Editor 0.24.7 is used only in the editor. Its upstream source is https://github.com/Rosemoe/sora-editor/tree/0.24.7. A local build of the compatible modified library can be used in place of the normalImplementation Maven dependency; the optional Gradle property `-Pcodelove.localSoraAar=/absolute/path/editor-release.aar` substitutes a locally built AAR. Its pinned upstream transitive dependencies are declared explicitly. The test below validates this route. Build both unsigned offline templates and generate the shared AAB overlay as shown below, then `assembleNormalRecordDebug` or an independently signed release. Do not use the official CodeLove private signing key; a different signature normally requires a separate installation or uninstalling the original. Back up projects and game signing keys before uninstalling anything.

## Source distribution

When distributing the release binaries, supply the corresponding source and build/relink materials through the same release location, including the exact submodule sources and relevant library sources and build inputs, with preserved notices. A default GitHub source ZIP may omit submodules and is not sufficient by itself. The interface-compatible modified Sora and OpenAL rebuild and Android smoke test passed in build 555. The official release provides the matching source archive, SHA256SUMS and source-inventory.json alongside the signed APK. Do not rely on expiring Actions artifacts. A game distributor must also preserve the runtime notices and meet applicable redistribution requirements for the actual game APK. No obligation to publish independently authored game content merely because it was created with CodeLove is asserted.

See https://www.gnu.org/licenses/old-licenses/lgpl-2.1.en.html (especially section 6) and the original OpenAL Soft COPYING. No new license restrictions, network service, or access to private signing keys are introduced by these instructions.

## Corresponding source package

The release CI generates a `codelove-source-candidate` artifact from the exact checkout and its native submodules, with the Sora source under `third-party/sora-editor/`. Verify `SHA256SUMS` and `source-inventory.json` before using it. Extract and enter the `codelove/` directory; the native submodule contents are already present, so no Git checkout is needed for that part. Do not run the provenance-generation script in a Git-less archive; the original revision inventory supplies provenance for the archive. Build #563 passed the archive-only rebuild and modified-library checks; this is technical evidence, not legal certification. Current source candidates contain no CodeLove signing key. Debug builds use the Android Gradle Plugin's automatically managed local debug key; release signing secrets are never part of this package. Historical source packages may still contain the former public test key.

The candidate includes the three generated inputs: source revision metadata, NDK runtime notice and exact Maven source notice supplement. For an unmodified archive rebuild, use `bash tools/rebuild_source_candidate.sh <candidate-directory> <empty-extraction-directory>` from the checkout, or follow the script's commands in the extracted codelove directory. The rebuild uses a configured Android SDK/NDK and resolves Gradle dependencies as needed; it does not require a private signing key or the original Git checkout. The unmodified compilation test is not a claim of bit-identical output; the modified-library smoke test is documented separately.

## Modified library test (CI)

After the unmodified archive rebuild, run `bash tools/test_lgpl_relink.sh <extracted-directory> <test-output-directory>` from the original checkout (or use the script from the extracted source). It edits the extracted Sora CodeEditor source to add a harmless marker method, and the OpenAL renderer identification string. It builds Sora's AAR with its own Gradle wrapper, substitutes that AAR only in the editor, and rebuilds the runtime using the modified OpenAL source. It checks the resulting DEX and all shipped OpenAL ABI binaries for markers and ensures Sora is absent from the embedded game runtime. The test APK uses application ID org.codelove.relinktest and the build environment's local debug key; it is not the official release. The test changes are deliberately isolated and never enter the official APK or the source archive. To build your own modified version, make your changes in the extracted source, run Sora's :editor:assembleRelease task, and use the local AAR property when building CodeLove. The maintainer subsequently tested the separate APK on Android and reported normal operation; the exported StarGuard.apk was inspected and contained modified OpenAL binaries for all three ABIs and no Sora classes. See dependency-audit.md for evidence.

The test APK and its exported games are validation artifacts, not official release binaries. Their embedded revision refers to the original source checkout; the isolated test changes are described and reproduced by tools/test_lgpl_relink.sh. Distribute official binaries with the matching unmodified source package and relevant notices.

For a fresh Git checkout, run the following from the repository root on a configured Linux Android build host. An extracted release source archive already contains the generated inputs; skip their regeneration when building from that archive.

```sh
python3 tools/write_source_revision.py
python3 tools/prepare_ndk_runtime_notice.py "$ANDROID_HOME/ndk/27.3.13750724"
python3 tools/collect_jvm_source_notices.py
mkdir -p app/src/embed/assets app/src/normal/assets/offline
python3 - <<'PY'
from zipfile import ZipFile
with ZipFile('app/src/embed/assets/game.love', 'x') as game:
    game.writestr('main.lua', "error('CodeLove template placeholder')")
PY
bash ./gradlew assembleEmbedNoRecordRelease bundleEmbedNoRecordRelease \
  '-Papp.name=CodeLove Offline Template' \
  '-Papp.application_id=com.example.codelove.offlinetemplate' \
  '-Papp.version_name=1.0.0' '-Papp.version_code=1'
cp app/build/outputs/apk/embedNoRecord/release/app-embed-noRecord-release-unsigned.apk app/src/normal/assets/offline/embed-unsigned.apk
rm -f app/src/normal/assets/offline/embed-aab-overlay.zip
python3 tools/prepare_aab_template.py \
  app/src/normal/assets/offline/embed-unsigned.apk \
  app/build/outputs/bundle/embedNoRecordRelease/app-embed-noRecord-release.aab \
  app/src/normal/assets/offline/embed-aab-overlay.zip
rm app/src/embed/assets/game.love
python3 tools/check_embed_template.py app/src/normal/assets/offline/embed-unsigned.apk
bash ./gradlew assembleNormalRecordDebug
```

Use a clean checkout/extraction, without release signing environment variables when building the unsigned template. The NDK notice script expects the pinned Linux NDK; install it first. Source notice generation requires access to Maven Central and curl. The template placeholder is not a real game. Generate the AAB overlay from the matching unsigned APK and AAB every time the runtime is rebuilt, including after modifying native libraries. Do not reuse an overlay from a different build. The generated overlay is not part of the source archive. An extracted source candidate already contains the generated supplement; do not regenerate it for an unmodified rebuild. This is a developer/CI step only, not an Android runtime network requirement.

The published 1.0.0 source archive corresponds to build #563. The template version `1.0.0` in the example above is an isolated fixture identity, not the editor release version. For every release, generate and publish the matching source archive from the exact revision used to build the signed APK. See [development and validation](development.md) for the manual CI entry points.
