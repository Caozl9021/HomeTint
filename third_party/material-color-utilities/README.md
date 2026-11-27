# material-color-utilities (vendored)

Source: https://github.com/material-foundation/material-color-utilities, directory `java/`,
commit `f242efc74afc20b15753562d4afc6b6e32eb202b` (2026-11-16).
License: Apache License 2.0, see [LICENSE](LICENSE). Copyright Google LLC.

Why vendored: the copy bundled in Material Components 1.14 predates `ColorSpec`, so it cannot
produce the 2025 and 2026 colour specs that the settings app offers.

Changes made (all mechanical, no behaviour changes):

- Packages moved from `blend`, `contrast`, `dislike`, `dynamiccolor`, `hct`, `palettes`,
  `quantize`, `scheme`, `score`, `temperature`, `utils` to `io.github.shiomimio.hometint.mcu.<same name>`,
  imports rewritten accordingly.
- Error Prone annotations (`@CanIgnoreReturnValue`, `@CheckReturnValue`, `@Var`) and their
  imports removed; they only drive compile-time checks.

- A modification notice after the original licence header of every file (Apache License 2.0, section 4(b)).

The files are regenerated, not edited by hand. `build.gradle.kts` is HomeTint's: it compiles them as the
`:mcu` module, with upstream's own warnings kept out of HomeTint's build.
