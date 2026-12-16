# Release notes & signing

## v0.3.1 (interface polish + AI handler)

- Run/preview auto-saves every dirty tab silently — no more save prompt on play
- Settings: update-check row and all GitHub/Discord links removed; footer is
  licenses + version only
- App icon replaced with the original Horizon-Lite logo (adaptive + legacy
  launchers, in-app brand logo); SAF documents icon follows
- AI handler: new Gemini-only quick agent beside the main assistant — error
  detection/fix patches (Gemma 4 26B/31B), asset management (Gemini 3.5 Flash
  Lite), optional web search grounding; strictly needs a Gemini API key
- Interface: dialog enter/exit animations app-wide, press-feedback scale on
  header buttons, warm-paper bright theme matching the amber HUD

## v0.1.0-horizons (first horizon-lite build)

Based on CodeLove 1.3.0 (commit 610587b) with:

- horizons framework + Don't-Starve-like starter game template
- typed new-file creation with auto-structure
- new identity: `com.kesurage.horizonslite` (installs alongside CodeLove)

## Signing

`signing/horizons-release.jks` is the release key for this personal project
(PKCS12, alias `horizons`, store/key password `horizonslite2026` — same values
live in `.github/workflows/build-apk.yml`). It is committed ON PURPOSE so every
CI build produces the same signature and updates install over each other.

The certificate is valid **until 2056 (30 years)** — beyond the 25-year floor
Google requires so updates keep installing on old and new Android alike.
Every release APK is signed with all three schemes:

- **v1 (JAR signing)** — Android 6.0 and older (API < 24)
- **v2 (APK Signature Scheme v2)** — Android 7.0+
- **v3 (APK Signature Scheme v3)** — Android 9.0+, enables key rotation

CI enforces this: `apksigner verify --verbose` must show v1+v2+v3 before the
APK is uploaded or attached to a release. (v4 is skipped: it is incremental
and device-tied, not needed for installs.)

Per-game identities exported on device (`GameSigningKeyStore`) use the same
rules: 30-year certificates, v1+v2+v3, verified after signing.

Consequences: anyone with repo access can build a signed horizon-lite APK.
If you ever want private signing, delete the keystore, generate a new one
(for example
`keytool -genkeypair -keystore horizons-release.jks -alias horizons -keyalg RSA -keysize 4096 -validity 10950 -storetype PKCS12`
— 10950 days ≈ 30 years) and move the four `CODELOVE_RELEASE_*` values into
GitHub Actions secrets.

## Update channel

The in-app updater checks GitHub Releases of `Kesurage/horizon-lite`
(latest release → APK download). Publish updates by tagging:

```bash
git tag v0.1.1 && git push origin v0.1.1   # CI builds + attaches the APK
```

Bump `app.version_code` / `app.version_name` in `gradle.properties` first
(version_code must increase for Android updates).
