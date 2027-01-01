# Master Calculator 1.1.0

Native Android calculator and client-side encrypted photo/video cloud vault. Package `com.aistudio.calculatorvault.xyznmq`. Android 8+.

Long-press **=** (or use menu → Private space) to start. For the first run, configure Firebase. Google sign-in identifies the account; a unique password of 12+ characters unlocks the vault. Save the generated recovery key before continuing. A shortcut PIN is optional and only opens the password screen.

## Firebase setup — required for cloud functionality

1. Create or select a Firebase project. Register an Android app with package `com.aistudio.calculatorvault.xyznmq`.
2. Add the SHA-1 and SHA-256 of the **actual APK signing certificate** (see the fingerprint list supplied with your APK). Do not add another app's signing fingerprint.
3. Enable Google under Authentication → Sign-in method. Set support email. Create a default Firestore database. This build defaults to encrypted Firestore chunks on the Spark plan; Cloud Storage is optional (requires billing) and can be selected by adding "use_cloud_storage": true at the top level of the imported JSON after provisioning the bucket and rules. Free database quotas limit the total photo/video capacity.
4. Add the supplied Firestore/Storage rules using the console or Firebase CLI. Rules here intentionally cover only this app's v2 path; if using an existing shared project, merge the specific matches into existing rules instead of replacing them.
5. Download a new `google-services.json` with web OAuth client configured. Long press **=**, select Import google-services.json. Alternatively place the file under `app/src/main/assets/google-services.json` (not committed) before building, for seamless startup/restore.
6. Sign in on the app, create the password, record recovery key, import a non-sensitive sample image, confirm backed-up status, then test with another device or reinstall. Reimport the SAME Firebase config and sign in with the SAME Google account + password.
7. Verify cross-account isolation using separate Google accounts. Only manually remove originals once backup and restore have been verified.

## Build

Use Java 17 and Android SDK API 35; Gradle 8.7. Run `gradle :app:assembleDebug` or set `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` and run `gradle :app:assembleRelease`. An unsigned release can be signed offline with apksigner. Keep the signing key private and preserve it for every update. The new signing key cannot update an older APK signed with another key.

`bash tests/run.sh` checks the pure Java calculator and cryptographic functions.

## Limitations

Cloud connection cannot work until Firebase is configured and deployed. No automatic deletion of gallery originals. Import limit 24 MiB/file; uploads require app open and network. An incomplete upload is shown as a pending entry that can be removed before retrying import. Video playback uses a temporary private plaintext cache file removed on closing/locking/relaunch; OS-level compromise is outside this app's security boundary. Files, names, MIME types and thumbnails are encrypted with AES-256-GCM and distinct random IVs, with UID/object-specific authenticated data. The random vault key is wrapped separately using PBKDF2-HMAC-SHA256 (600,000 iterations) and AES-GCM with independent salts for password/recovery; Google alone cannot decrypt it. Album link IDs, size of encrypted objects and deletion status are visible to Firebase. Password loss and recovery-key loss together are unrecoverable. This is not a security-audited product; use sample files while verifying your project. No migration of the old incomplete prototype's data or old signing identity is assumed.
