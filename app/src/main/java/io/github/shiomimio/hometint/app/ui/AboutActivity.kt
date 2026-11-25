@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import androidx.compose.material3.ButtonDefaults
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.shiomimio.hometint.BuildConfig
import io.github.shiomimio.hometint.R

class AboutActivity : ComposeActivity() {
    @Composable
    override fun Content() = AboutScreen(ActivityNav(this))
}

private class License(val title: String, val asset: String)

@Composable
fun AboutScreen(nav: Nav) {
    val ctx = LocalContext.current
    val openSource = stringResource(R.string.open_source)
    var shown by remember { mutableStateOf<License?>(null) }
    val libraries = listOf(
        "Jetpack Compose & Material 3", "AndroidX", "material-color-utilities", "libxposed", "Kotlin", "Material Symbols",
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
                    shapes = shapes,
                    colors = segmentedColors(),
                    leadingContent = { IconRes(R.drawable.ic_info) },
                    supportingContent = { Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") },
                ) { Text(stringResource(R.string.app_name)) }
                "source" -> NavItem(R.drawable.ic_code, stringResource(R.string.source_code), BuildConfig.REPO_URL, shapes) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.REPO_URL)))
                }
                else -> NavItem(R.drawable.ic_gavel, stringResource(R.string.license), "GPL-3.0", shapes) {
                    shown = License("GPL-3.0", "licenses/GPL-3.0.txt")
                }
            }
        }
        group(openSource, libraries.size) { i, shapes ->
            NavItem(R.drawable.ic_license, libraries[i], "Apache-2.0", shapes) { shown = License(libraries[i], "licenses/Apache-2.0.txt") }
        }
    }
    shown?.let { l ->
        val text = remember(l) { runCatching { ctx.assets.open(l.asset).bufferedReader().use { it.readText() } }.getOrDefault("") }
        AlertDialog(
            onDismissRequest = { shown = null },
            title = { Text(l.title) },
            text = { Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { shown = null }) { Text(stringResource(android.R.string.ok)) } },
        )
    }
}
