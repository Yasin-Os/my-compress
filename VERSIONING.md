# Versioning & Self-Update Release Policy

`My Compressor` (`com.yasin.mycompress`) uses an in-app self-update system backed by the separate public releases repository [`Yasin-Os/my-compress-releases`](https://github.com/Yasin-Os/my-compress-releases) while keeping the source repository (`Yasin-Os/my-compress`) private.

## Mandatory `versionCode` Rule

1. **Every build shipped to users MUST strictly increment `versionCode`** in `app/build.gradle.kts` (`defaultConfig.versionCode`).
   - Historical progression:
     - `v0.1.0` → `versionCode = 1`
     - `v0.2.0` → `versionCode = 2`
     - `v0.3.0` → `versionCode = 3`
     - `v0.4.0` → `versionCode = 4`
     - `v0.5.0` → `versionCode = 5`
     - `v0.6.0` → `versionCode = 6`
     - `v0.7.0` → `versionCode = 7`
   - Never reuse or decrement `versionCode`. Both Android's `PackageInstaller` and the in-app update comparator (`remote.versionCode > installedVersionCode`) rely on strictly monotonically increasing `versionCode` integers.
2. **Keep `versionName` synchronized** across:
   - `app/build.gradle.kts` (`versionName = "X.Y.Z"`)
   - `CrashReporter.kt` diagnostic log header (`My Compressor vX.Y.Z Diagnostic Log`)
   - `latest.json` in `Yasin-Os/my-compress-releases`
3. **Preserve the pinned signing keystore (`app/keystore/my-compress-debug.jks`) & `applicationId` (`com.yasin.mycompress`):**
   - Android verifies that every in-app update APK has the exact same `applicationId` and signing certificate as the installed app. Never regenerate or replace `app/keystore/my-compress-debug.jks` across builds.

## Public Release Channel (`latest.json` Schema)

The app checks only:

```text
GET https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/latest.json
```

Schema:

```json
{
  "versionCode": 7,
  "versionName": "0.7.0",
  "apkUrl": "https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/dist/my-compress-v0.7.0-arm64-v8a.apk",
  "sha256": "<64-char lowercase hex SHA-256 of the APK>",
  "notes": "Short plain-language what's-new summary"
}
```

### Security & Privacy Invariants

- **Strict Host & Path Allowlist:** `AppUpdateParser.validateAllowedUpdateUrl` rejects any scheme other than `https`, any host other than `raw.githubusercontent.com`, and any path outside `/Yasin-Os/my-compress-releases/`.
- **Zero Network Calls When Off:** Turning **Auto-check for updates** OFF in *Settings → App Update* disables both launch checks and manual downloads (`0` network packets sent).
- **Mandatory SHA-256 Verification:** Downloaded APKs stream into `cacheDir/apk_updates/*.apk.part` while computing SHA-256. Any digest mismatch deletes the file immediately and never invokes Android's package installer.
