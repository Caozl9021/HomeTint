// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint, licensed under the GNU GPL v3 (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.shiomimio.hometint.BuildConfig
import io.github.shiomimio.hometint.R

class AboutActivity : ComposeActivity() {
    @Composable
    override fun Content() = AboutScreen(ActivityNav(this))
}

@Composable
fun AboutScreen(nav: Nav) {
    val ctx = LocalContext.current
    val openSource = stringResource(R.string.open_source)
    // Everything packed into the APK (all Apache-2.0); NOTICE in the repository has the details.
    val libraries = listOf(
        "Jetpack Compose & Material 3", "AndroidX", "Kotlin & kotlinx.coroutines", "material-color-utilities",
        "libxposed", "Material Symbols", "JSpecify & JetBrains Annotations", "Guava listenablefuture",
    )
    val app = buildList {
        add("version")
        if (BuildConfig.REPO_URL.isNotBlank()) add("source")
        add("license")
    }
    Page(title = stringResource(R.string.about), onBack = nav.back) {
        group(null, app.size) { i, shapes ->
            when (app[i]) {
                "version" -> SegmentedListItem(
                    verticalAlignment = listItemAlignment(),
                    shapes = shapes,
                    colors = segmentedColors(),
                    leadingContent = { IconRes(R.drawable.ic_info) },
                    supportingContent = { Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · " + stringResource(R.string.copyright)) },
                ) { Text(stringResource(R.string.app_name)) }
                "source" -> NavItem(R.drawable.ic_code, stringResource(R.string.source_code), BuildConfig.REPO_URL, shapes) {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.REPO_URL))) }
                }
                // GPL-3.0 "appropriate legal notices": copyright (above), no warranty, may be shared, how to read it.
                else -> NavItem(R.drawable.ic_gavel, stringResource(R.string.license), stringResource(R.string.license_summary), shapes) {
                    nav.open(Dest.License(LicenseText.GPL.id))
                }
            }
        }
        group(openSource, libraries.size) { i, shapes ->
            NavItem(R.drawable.ic_license, libraries[i], "Apache-2.0", shapes) { nav.open(Dest.License(LicenseText.APACHE.id)) }
        }
    }
}
