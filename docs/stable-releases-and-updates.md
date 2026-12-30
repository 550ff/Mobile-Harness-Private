# Stable Releases and In-App Updates

## Permanent signing identity

The signing keystore is held outside the public repository. The release workflow reads five repository Actions secrets: `MH_UPLOAD_KEYSTORE_BASE64`, `MH_UPLOAD_STORE_PASSWORD`, `MH_UPLOAD_KEY_ALIAS`, `MH_UPLOAD_KEY_PASSWORD`, and `MH_UPLOAD_CERT_SHA256`. The workflow verifies the keystore certificate fingerprint before signing and fails closed if any secret is missing or mismatched.

Never commit the keystore, its passwords, or a base64 copy to the repository. The previously exposed `mobile-harness-signing-v1` signing identity is compromised and must not be used for new releases. The new signing identity is permanent: keep a secure offline backup and do not replace it after publishing the first signed APK.

## Release process

1. Configure all five `MH_UPLOAD_*` secrets under **Settings → Secrets and variables → Actions**.
2. Merge the release branch to `main`.
3. Once CI (`Validate online Android builds`) passes, the release workflow builds and signs the online APK, verifies the certificate SHA-256 fingerprint, attaches `mobile-harness-update.json` to the GitHub release, and publishes the public update manifest to `main/app-update.json`.

## In-app updates

- Public releases do not require a GitHub login to check or download updates. The app reads `https://raw.githubusercontent.com/550ff/Mobile-Harness-Private/main/app-update.json` and downloads APKs from public HTTPS GitHub release URLs.
- Users can trigger **Settings → Check for updates** at any time.
- Downloads require HTTPS, an exact declared size, SHA-256 verification, matching package/version, and matching signing certificate.
- Installation is handed to Android PackageInstaller. Android may ask for install permission or final confirmation.
- Failed downloads are discarded before installation.

## CI builds and preview debug package

- Pull request CI runs unit tests, lint, debug assembly, and release assembly.
- On `rebuild/forge-studio-v2`, CI also uploads a disposable debug-signed preview APK artifact (`forge-studio-preview-<sha>`, 14-day retention) that can be installed directly for device testing. It uses the `.custom` application ID and is not a production update package.

## One-time migration from v1.0.15

Releases signed with the new protected keystore use a different signing certificate than the exposed `v1.0.15` key. Android cannot install the new release over an app signed by the old certificate. Before installing the new stable release:

1. Export a backup from **Settings → Backup & Restore**.
2. Verify the backup file exists and keep any backup password safe.
3. Uninstall the old app only after verifying the backup.
4. Install the new signed release, restore the backup, and reconnect GitHub if needed.

All subsequent releases signed with the same new key install in place.
