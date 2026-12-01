// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.data.LibraryRef

/** Licences offered for a library (their usual short names), each with a line on what it allows. */
private val LICENSES = listOf("CC0 1.0", "CC BY 4.0", "CC BY-SA 4.0", "CC BY-NC 4.0", "CC BY-NC-SA 4.0", "Apache-2.0", "MIT")

/** The option that asks for the author's own terms. */
private const val OTHER = "\u0000other"

@Composable
private fun licenseSummary(license: String): String? = when (license) {
    "CC0 1.0" -> stringResource(R.string.license_cc0)
    "CC BY 4.0" -> stringResource(R.string.license_cc_by)
    "CC BY-SA 4.0" -> stringResource(R.string.license_cc_by_sa)
    "CC BY-NC 4.0" -> stringResource(R.string.license_cc_by_nc)
    "CC BY-NC-SA 4.0" -> stringResource(R.string.license_cc_by_nc_sa)
    "Apache-2.0" -> stringResource(R.string.license_apache)
    "MIT" -> stringResource(R.string.license_mit)
    else -> null
}

/**
 * Choosing a library's licence: the common ones, each saying what it allows; the author's own terms (kept as an option
 * of its own once written); or "Other…" to write them.
 */
@Composable
fun LicenseDialog(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var writing by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.library_license)
    if (writing) {
        TextInputDialog(
            title = title, initial = current.takeIf { it !in LICENSES }.orEmpty(), confirm = stringResource(R.string.save),
            check = { cleanLine(it, LibraryRef.LICENSE_MAX) }, onDismiss = onDismiss,
        ) { onPick(it) }
        return
    }
    val own = current.takeIf { it.isNotEmpty() && it !in LICENSES }
    val summaries = LICENSES.associateWith { licenseSummary(it) }
    ChoiceDialog(
        title = title,
        options = LICENSES.map { it to it } + listOfNotNull(own?.let { it to it }) + (OTHER to stringResource(R.string.license_other)),
        selected = current.ifEmpty { null },
        confirm = stringResource(R.string.select),
        onDismiss = onDismiss,
        supporting = { summaries[it] },
    ) { choice -> if (choice == OTHER) writing = true else onPick(choice) }
}
