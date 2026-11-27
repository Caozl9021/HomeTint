// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

// Theme, spacing tokens and window measures shared by every page.
package io.github.shiomimio.hometint.app.ui

import android.annotation.SuppressLint
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.shiomimio.hometint.app.NightMode
import io.github.shiomimio.hometint.app.Theming
import io.github.shiomimio.hometint.app.UiPrefs

@Composable
fun isDark(): Boolean = when (UiPrefs.night) {
    NightMode.SYSTEM -> isSystemInDarkTheme()
    NightMode.LIGHT -> false
    NightMode.DARK -> true
}

@Composable
fun HomeTintTheme(dark: Boolean, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val mode = UiPrefs.colorMode
    val style = UiPrefs.style
    val scheme = remember(dark, mode, style) { Theming.scheme(ctx, dark, mode, style) }
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), content = content)
}

/**
 * Material 3 spacing system tokens (m3.material.io/styles/spacing/tokens; space100 = 8 dp). Material says to use them
 * for custom layouts instead of hard-coded values; Compose Material 3 has no public API for them yet.
 */
object Spacing {
    val Space25 = 2.dp
    val Space50 = 4.dp
    val Space100 = 8.dp
    val Space150 = 12.dp
    val Space200 = 16.dp
    val Space250 = 20.dp
    val Space300 = 24.dp
    val Space600 = 48.dp
    val Space700 = 56.dp
}

/**
 * The app's language: a key for results built with strings outside composition, so they follow a per-app language
 * change (the activities handle it themselves, configChanges="locale|layoutDirection", instead of being recreated).
 */
@Composable
fun localeKey(): Any = LocalConfiguration.current.locales

/**
 * This window's width, which m3's breakpoints are about (in a split, the pane's). Before the first layout the window
 * container can still read 0; the configuration's width (the same window's) stands in for that frame.
 */
@SuppressLint("ConfigurationScreenWidthHeight")
@Composable
fun windowWidthDp(): Dp {
    val width = LocalWindowInfo.current.containerDpSize.width
    return if (width > 0.dp) width else LocalConfiguration.current.screenWidthDp.dp
}

/** Window margins (m3 breakpoints): 16 dp compact, 24 dp from medium (600 dp) up. */
@Composable
fun windowMargin(): Dp = if (windowWidthDp() >= MEDIUM_WIDTH) Spacing.Space300 else Spacing.Space200

/** Where m3's medium window class starts. */
val MEDIUM_WIDTH = 600.dp

/**
 * Page background: Surface container, with lighter list items (Surface bright) on it, and the app bar keeping this
 * colour on scroll (the app bar guideline's transparent configuration). The owner's choice over the stock filling bar
 * on a Surface page, which "looks like plain M3, not Expressive".
 */
@Composable
fun pageColor(): Color = MaterialTheme.colorScheme.surfaceContainer
