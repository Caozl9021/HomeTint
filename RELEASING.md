# Releasing

Checklist for the first public release (1.0.0) and later ones.

## Version and changelog

1. `gradle.properties`: set `hometint.versionName` (first release: `1.0.0`) and raise `hometint.versionCode`.
   Before the first release the name stays at 0.x; the code only ever goes up.
2. `CHANGELOG.md`: date the version.
3. Look at the settings app once more: `tools/ui_regress.sh check` on the HomeTint_API37 emulator lists the pages that
   look different from the last `baseline` (take one from the previous release); look at each listed page's PNG in
   build/ui-regress/check.

## GitHub (source repository `ShiomiMio/HomeTint`)

1. Repository secrets for signing: `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`,
   `SIGNING_KEY_PASSWORD`. Every release must be signed with the same key, or users have to uninstall before
   updating. Never commit the keystore or `keystore.properties`.
   The release key is `signing/hometint.p12` (alias `hometint`, `CN=ShiomiMio`, certificate SHA-256
   `79:62:35:4C:C2:20:18:3E:08:C3:FA:4C:AA:A9:FE:EE:53:AD:0C:E8:4A:F0:F1:81:89:D9:0C:4A:95:58:1C:19`); its passwords
   are in `keystore.properties`. Keep both backed up outside the project.
2. Tag `v<version>` and push; the workflow builds and creates a draft release with both APKs (online and offline) and the community server jar.

## LSPosed module repository (modules.lsposed.org)

The package name `moe.shiomi.hometint` is under the author's own domain, shiomi.moe. The repository asks for proof
of that before a submission is approved: a TXT record on the root domain (shiomi.moe, not a subdomain) with the value
`lsposed-modules-repo-verification=ShiomiMio` (the GitHub username that submits). Set it at the domain's DNS host
before step 1. (Without a domain of one's own the rule is the `io.github.<GitHub username>` prefix, which HomeTint
used before 0.6.0.)

1. First time: open an issue in `Xposed-Modules-Repo/submission` titled `[submission] moe.shiomi.hometint`.
   A bot creates `Xposed-Modules-Repo/moe.shiomi.hometint` and invites you as a maintainer.
2. In that repository (no source code there):
   - `SUMMARY` and `README.md`: copy from [docs/lsposed-repo](docs/lsposed-repo).
   - Description: `HomeTint`; Home page: `https://github.com/ShiomiMio/HomeTint` (set both in the browser; the
     API can't change them).
   - Other meta files the site understands are listed in the example repository linked from the submission README;
     check it when the repository is created.
3. Each release: create a release with tag `<versionCode>-<versionName>` (e.g. `148-0.4.8`, from `gradle.properties`),
   title = version name, body = the changelog entry, and one signed APK from the GitHub release attached (the offline one: it requests no permissions; the online one stays on the GitHub release). Create it
   together with the APK: the bot only picks up releases created with their APK.
