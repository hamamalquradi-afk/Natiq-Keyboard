# NATIQ 1.0.3 · owner signing

Preflight on the trusted signing host. Check existing Play App Signing, distribution records, keystores, and the highest published code. The candidate uses 4207, after production 4205. Stop if a higher code exists or the production lineage is uncertain. A Play upload certificate may differ from the installed app certificate.

Use only the existing 4096-bit owner key. The signer pins certificate SHA-256 493606e11b2ded557fa7ee878f932ef20e6852d7a7501acdc4923ed41f512856. Install the verified signed update over production without uninstalling or clearing data.

Retain an independent encrypted offline backup, verify recovery with keytool on the backup, and record the public SHA-256 fingerprint separately. Never paste private material into chat, build logs, a repository, a workflow artifact or a command line.

Use a clean, reviewed checkout. Verify the CI artifact checksum and place the unsigned APK under app/build/outputs/apk/release/. Verify the dictionaries in the unsigned APK with verify-apk.py. Supply NATIQ_STORE_FILE, NATIQ_KEY_ALIAS, NATIQ_STORE_PASSWORD, NATIQ_KEY_PASSWORD and independently pinned NATIQ_CERT_SHA256 through the signing host's secret manager only during tools/natiq-release/sign.sh /owner-secure/new-output. The signer fails closed without these. Inspect verification.txt and SHA256SUMS. Do not publish before acceptance. Only the verified APK and public checksums belong in a release.

## Migration

Android requires the same package and compatible certificate lineage. Do not uninstall until recovery has been tested. For an old debug Preview, compare apksigner verify --print-certs on both APKs. With a different certificate an in-place update is impossible. Historical Preview lacks the new vault. Export any supported personal dictionary and user palettes separately, preserve originals, and treat history as nontransferable unless a matching old signer can install a migration build. Never assume a device-bound encryption key survives uninstall. Test clean installation on a spare user profile first. After verifying recovery and accepting loss of unexportable data, uninstall the incompatible copy, install the verified signed APK, enable NATIQ under system keyboard settings, select it and restore supported data. The .natiq archive is password protected, merges text clips and vocabulary only if explicitly selected, and excludes clipboard media, unlock state and remote speech consent. Keep a pre-restore copy. Separate platform providers cannot commit in one transaction.
