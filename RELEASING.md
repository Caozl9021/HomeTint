# Releasing

Checklist for the first public release (1.0.0) and later ones.

## Version and changelog

1. `gradle.properties`: set `hometint.versionName` (first release: `1.0.0`) and raise `hometint.versionCode`.
   Before the first release the name stays at 0.x; the code only ever goes up.
2. `CHANGELOG.md`: date the version.

## GitHub (source repository `ShiomiMio/HomeTint`)

1. Repository secrets for signing: `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`,
   `SIGNING_KEY_PASSWORD`. Every release must be signed with the same key, or users have to uninstall before
   updating. Never commit the keystore or `keystore.properties`.
2. Tag `v<version>` and push; the workflow builds and creates a draft release with the APK and the module zip.
3. Optional: add `updateJson=<raw URL of an update.json>` to `module/module.prop` for root-manager update checks.

## LSPosed module repository (modules.lsposed.org)

The package name `io.github.shiomimio.hometint` follows the repository's rule for authors without their own
domain (`io.github.<GitHub username>`).

1. First time: open an issue in `Xposed-Modules-Repo/submission` titled `[submission] io.github.shiomimio.hometint`.
   A bot creates `Xposed-Modules-Repo/io.github.shiomimio.hometint` and invites you as a maintainer.
2. In that repository (no source code there):
   - `SUMMARY` and `README.md`: copy from [docs/lsposed-repo](docs/lsposed-repo).
   - Description: `HomeTint`; Home page: `https://github.com/ShiomiMio/HomeTint` (set both in the browser; the
     API can't change them).
   - Other meta files the site understands are listed in the example repository linked from the submission README;
     check it when the repository is created.
3. Each release: create a release with tag `<versionCode>-<versionName>` (e.g. `148-0.4.8`, from `gradle.properties`),
   title = version name, body = the changelog entry, and the signed APK from the GitHub release attached. Create it
   together with the APK: the bot only picks up releases created with their APK.
