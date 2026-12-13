# NATIQ 1.0.0 · owner signing

Preflight on the trusted signing host. Check existing Play App Signing, distribution records, keystores, and the highest published code. The candidate uses 4204, after Preview 4203. Stop if a higher code exists or the production lineage is uncertain. A Play upload certificate may differ from the installed app certificate.

Only for a confirmed first release with no existing identity, create a permanent key on an encrypted owner-controlled offline volume, outside Git and the cloud workspace. Let keytool prompt interactively. Use a unique high-entropy password managed separately.

    umask 077
    keytool -genkeypair -storetype PKCS12 -keystore /owner-secure/natiq.p12 -alias natiq -keyalg RSA -keysize 4096 -validity 12000
    keytool -list -v -keystore /owner-secure/natiq.p12 -alias natiq

Retain an independent encrypted offline backup, verify recovery with keytool on the backup, and record the public SHA-256 fingerprint separately. Never paste private material into chat, build logs, a repository, a workflow artifact or a command line.

Use a clean, reviewed checkout. Run the dictionary preparation script and assembleRelease. Verify the dictionaries in the unsigned APK with verify-apk.py. Supply NATIQ_STORE_FILE, NATIQ_KEY_ALIAS, NATIQ_STORE_PASSWORD, NATIQ_KEY_PASSWORD and independently pinned NATIQ_CERT_SHA256 through the signing host's secret manager only during tools/natiq-release/sign.sh /owner-secure/new-output. The signer fails closed without these. Inspect verification.txt and SHA256SUMS. Do not publish before acceptance. Only the verified APK and public checksums belong in a release.

## Migration

Android requires the same package and compatible certificate lineage. Do not uninstall until recovery has been tested. For an old debug Preview, compare apksigner verify --print-certs on both APKs. With a different certificate an in-place update is impossible. Historical Preview lacks the new vault. Export any supported personal dictionary and user palettes separately, preserve originals, and treat history as nontransferable unless a matching old signer can install a migration build. Never assume a device-bound encryption key survives uninstall. Test clean installation on a spare user profile first. After verifying recovery and accepting loss of unexportable data, uninstall the incompatible copy, install the verified signed APK, enable NATIQ under system keyboard settings, select it and restore supported data. The .natiq archive is password protected, merges text clips and vocabulary only if explicitly selected, and excludes clipboard media, unlock state and remote speech consent. Keep a pre-restore copy. Separate platform providers cannot commit in one transaction.
