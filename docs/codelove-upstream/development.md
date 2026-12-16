# Development and validation

CodeLove's `main` branch is the stable public source. Use a temporary branch when the risk justifies isolation, then validate, consolidate related changes and remove the branch after integration. Preserve the published history and source revision references.

## Manual CI

The three workflows are deliberately dispatched manually. The maintainer starts builds in GitHub Actions; do not create commits solely to trigger CI. The `build` workflow accepts an optional `build_name` input for the run title; the mode is included automatically (for example, `Development — Editor improvements`). Leaving the name empty produces `Development — CodeLove` or `Release — CodeLove`.

| Workflow | Scope |
| --- | --- |
| build | Development or full release validation (choose mode). |
| export-tests | Offline APK export regression suite, including signing identity and backup/restore, assets and APK validation. |
| export-smoke-test | Independent developer-side Gradle export and isolated signed test APK. |

Both build modes compile a signed Release-variant APK and matching unsigned APK/AAB runtime templates. Both verify APK signatures, manifests, editor/runtime separation, the reconstructed and customized AABs, per-game signing, bundletool validation and derived APK identity/assets, and packaged license and source notices.

- **development** (default): signed APK for device testing only. Does not generate publication audit reports, archive-only rebuilds, relink artifacts, standalone release AAB artifacts or native debug symbol archives. Temporary AAB templates and validation bundles are still built and checked.
- **release**: signed APK, corresponding source candidate, full dependency and license validation, archive-only rebuild, modified LGPL library test and native symbols. AAB output is optional in this mode.

Do not publish a development artifact as a release. Publish the corresponding source and required notices from the exact validated release revision. The release mode still includes a Debug rebuild of the extracted archive; it no longer builds a redundant separate Debug job.

The workflows use Ubuntu's packaged CMake and Ninja rather than executing a downloaded installation script. The Gradle distribution has its official SHA-256 pinned. The source-notice collector retries the official Maven Central mirror on transport failure and still verifies the downloaded archive checksum. A failure of both mirrors or a checksum mismatch remains a build failure.

## Local checks without an Android build

From the repository root, with Python 3 and Pillow installed:

```sh
python3 tools/test_prepare_game_export.py
python3 tools/test_offline_apk_fixture.py
```

The `offline_apk_fixture.py` script is a developer-only test helper. It repackages the sample game archive in an APK fixture; it does not replace the Android application's production export pipeline, and its output is unsigned and unaligned.

Keep test scripts, dependency inventories, release source packaging and license/relink tools in the repository. Do not add signing keys, credentials or generated APKs to source control. Debug builds use the Android Gradle Plugin's default local debug key; official CI builds use the separate release signing credentials. Release-specific evidence belongs with the exact published release; historical evidence should not be relabelled as a new audit.

Before ending a maintenance cycle, check for obsolete files, unused code, redundant workflows, dependency and licensing changes, and outdated documentation. Keep release evidence and remove only obsolete temporary branches and test artifacts. Android UI and runtime changes still require a maintainer-dispatched build and device testing before a release. See [rebuild and relink instructions](rebuild-and-relink.md) and [dependency audit](dependency-audit.md).
