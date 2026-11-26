// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app

import android.app.UiModeManager
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import io.github.shiomimio.hometint.mcu.dynamiccolor.ColorSpec
import io.github.shiomimio.hometint.mcu.dynamiccolor.DynamicColor
import io.github.shiomimio.hometint.mcu.dynamiccolor.DynamicScheme
import io.github.shiomimio.hometint.mcu.dynamiccolor.MaterialDynamicColors
import io.github.shiomimio.hometint.mcu.dynamiccolor.Variant
import io.github.shiomimio.hometint.mcu.hct.Hct
import io.github.shiomimio.hometint.mcu.scheme.SchemeContent
import io.github.shiomimio.hometint.mcu.scheme.SchemeExpressive
import io.github.shiomimio.hometint.mcu.scheme.SchemeFidelity
import io.github.shiomimio.hometint.mcu.scheme.SchemeFruitSalad
import io.github.shiomimio.hometint.mcu.scheme.SchemeMonochrome
import io.github.shiomimio.hometint.mcu.scheme.SchemeNeutral
import io.github.shiomimio.hometint.mcu.scheme.SchemeRainbow
import io.github.shiomimio.hometint.mcu.scheme.SchemeTonalSpot
import io.github.shiomimio.hometint.mcu.scheme.SchemeVibrant
import org.json.JSONObject

/**
 * The app's colour scheme: the system's dynamic colours, or a scheme generated from the system seed colour with a
 * chosen Material colour spec (2021 / 2025 / 2026) via material-color-utilities.
 */
object Theming {
    private const val OVERLAY_KEY = "theme_customization_overlay_packages"
    private const val PALETTE = "android.theme.customization.system_palette"
    private const val STYLE = "android.theme.customization.theme_style"

    fun scheme(ctx: Context, dark: Boolean, mode: ColorMode, style: SchemeStyle): ColorScheme {
        val spec = when (mode) {
            ColorMode.SYSTEM -> return if (dark) repairDark(ctx, dynamicDarkColorScheme(ctx)) else dynamicLightColorScheme(ctx)
            ColorMode.SPEC_2021 -> ColorSpec.SpecVersion.SPEC_2021
            ColorMode.SPEC_2025 -> ColorSpec.SpecVersion.SPEC_2025
            ColorMode.SPEC_2026 -> ColorSpec.SpecVersion.SPEC_2026
        }
        val s = dynamicScheme(style.variant ?: systemVariant(ctx), Hct.fromInt(seed(ctx)), dark, contrast(ctx), spec)
        val c = MaterialDynamicColors()
        fun r(d: DynamicColor) = Color(d.getArgb(s))
        return ColorScheme(
            primary = r(c.primary()), onPrimary = r(c.onPrimary()),
            primaryContainer = r(c.primaryContainer()), onPrimaryContainer = r(c.onPrimaryContainer()),
            inversePrimary = r(c.inversePrimary()),
            secondary = r(c.secondary()), onSecondary = r(c.onSecondary()),
            secondaryContainer = r(c.secondaryContainer()), onSecondaryContainer = r(c.onSecondaryContainer()),
            tertiary = r(c.tertiary()), onTertiary = r(c.onTertiary()),
            tertiaryContainer = r(c.tertiaryContainer()), onTertiaryContainer = r(c.onTertiaryContainer()),
            background = r(c.background()), onBackground = r(c.onBackground()),
            surface = r(c.surface()), onSurface = r(c.onSurface()),
            surfaceVariant = r(c.surfaceVariant()), onSurfaceVariant = r(c.onSurfaceVariant()),
            surfaceTint = r(c.surfaceTint()),
            inverseSurface = r(c.inverseSurface()), inverseOnSurface = r(c.inverseOnSurface()),
            error = r(c.error()), onError = r(c.onError()),
            errorContainer = r(c.errorContainer()), onErrorContainer = r(c.onErrorContainer()),
            outline = r(c.outline()), outlineVariant = r(c.outlineVariant()), scrim = r(c.scrim()),
            surfaceBright = r(c.surfaceBright()), surfaceDim = r(c.surfaceDim()),
            surfaceContainer = r(c.surfaceContainer()), surfaceContainerHigh = r(c.surfaceContainerHigh()),
            surfaceContainerHighest = r(c.surfaceContainerHighest()), surfaceContainerLow = r(c.surfaceContainerLow()),
            surfaceContainerLowest = r(c.surfaceContainerLowest()),
            primaryFixed = r(c.primaryFixed()), primaryFixedDim = r(c.primaryFixedDim()),
            onPrimaryFixed = r(c.onPrimaryFixed()), onPrimaryFixedVariant = r(c.onPrimaryFixedVariant()),
            secondaryFixed = r(c.secondaryFixed()), secondaryFixedDim = r(c.secondaryFixedDim()),
            onSecondaryFixed = r(c.onSecondaryFixed()), onSecondaryFixedVariant = r(c.onSecondaryFixedVariant()),
            tertiaryFixed = r(c.tertiaryFixed()), tertiaryFixedDim = r(c.tertiaryFixedDim()),
            onTertiaryFixed = r(c.onTertiaryFixed()), onTertiaryFixedVariant = r(c.onTertiaryFixedVariant()),
        )
    }

    /**
     * Some ROMs (ColorOS 17 measured) give a dark colour role the same value as its light one, e.g.
     * system_tertiary_container_dark == _light. Such a role is replaced by the dark-theme tone of its tonal palette
     * (container T30, on-container T90), which the ROM does generate correctly.
     */
    private fun repairDark(ctx: Context, s: ColorScheme): ColorScheme {
        if (Build.VERSION.SDK_INT < 34) return s
        fun same(light: Int, dark: Int) = ctx.getColor(light) == ctx.getColor(dark)
        fun c(id: Int) = Color(ctx.getColor(id))
        val r = android.R.color::class.java
        fun id(name: String) = r.getField(name).getInt(null)
        return runCatching {
            var out = s
            if (same(id("system_primary_container_light"), id("system_primary_container_dark"))) {
                out = out.copy(primaryContainer = c(android.R.color.system_accent1_700))
            }
            if (same(id("system_on_primary_container_light"), id("system_on_primary_container_dark"))) {
                out = out.copy(onPrimaryContainer = c(android.R.color.system_accent1_100))
            }
            if (same(id("system_secondary_container_light"), id("system_secondary_container_dark"))) {
                out = out.copy(secondaryContainer = c(android.R.color.system_accent2_700))
            }
            if (same(id("system_on_secondary_container_light"), id("system_on_secondary_container_dark"))) {
                out = out.copy(onSecondaryContainer = c(android.R.color.system_accent2_100))
            }
            if (same(id("system_tertiary_container_light"), id("system_tertiary_container_dark"))) {
                out = out.copy(tertiaryContainer = c(android.R.color.system_accent3_700))
            }
            if (same(id("system_on_tertiary_container_light"), id("system_on_tertiary_container_dark"))) {
                out = out.copy(onTertiaryContainer = c(android.R.color.system_accent3_100))
            }
            out
        }.getOrDefault(s)
    }

    private fun dynamicScheme(v: Variant, seed: Hct, dark: Boolean, contrast: Double, spec: ColorSpec.SpecVersion): DynamicScheme {
        val p = DynamicScheme.Platform.PHONE
        return when (v) {
            Variant.MONOCHROME -> SchemeMonochrome(seed, dark, contrast, spec, p)
            Variant.NEUTRAL -> SchemeNeutral(seed, dark, contrast, spec, p)
            Variant.VIBRANT -> SchemeVibrant(seed, dark, contrast, spec, p)
            Variant.EXPRESSIVE -> SchemeExpressive(seed, dark, contrast, spec, p)
            Variant.FIDELITY -> SchemeFidelity(seed, dark, contrast, spec, p)
            Variant.CONTENT -> SchemeContent(seed, dark, contrast, spec, p)
            Variant.RAINBOW -> SchemeRainbow(seed, dark, contrast, spec, p)
            Variant.FRUIT_SALAD -> SchemeFruitSalad(seed, dark, contrast, spec, p)
            else -> SchemeTonalSpot(seed, dark, contrast, spec, p)
        }
    }

    private fun overlay(ctx: Context): JSONObject? = try {
        Settings.Secure.getString(ctx.contentResolver, OVERLAY_KEY)?.let { JSONObject(it) }
    } catch (t: Throwable) {
        null
    }

    /** The system's seed colour: the chosen palette, else the wallpaper-derived key colour. */
    fun seed(ctx: Context): Int {
        overlay(ctx)?.optString(PALETTE)?.takeIf { it.isNotBlank() }?.let { hex ->
            runCatching { return (hex.removePrefix("#").toLong(16) or 0xFF000000).toInt() }
        }
        if (Build.VERSION.SDK_INT >= 34) return ctx.getColor(android.R.color.system_palette_key_color_primary_light)
        runCatching {
            WallpaperManager.getInstance(ctx).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb()
        }.getOrNull()?.let { return it }
        return ctx.getColor(android.R.color.system_accent1_500)
    }

    fun systemVariant(ctx: Context): Variant = when (overlay(ctx)?.optString(STYLE)) {
        "VIBRANT" -> Variant.VIBRANT
        "EXPRESSIVE" -> Variant.EXPRESSIVE
        "SPRITZ" -> Variant.NEUTRAL
        "RAINBOW" -> Variant.RAINBOW
        "FRUIT_SALAD" -> Variant.FRUIT_SALAD
        "CONTENT" -> Variant.CONTENT
        "MONOCHROMATIC" -> Variant.MONOCHROME
        "FIDELITY" -> Variant.FIDELITY
        else -> Variant.TONAL_SPOT
    }

    private fun contrast(ctx: Context): Double =
        if (Build.VERSION.SDK_INT >= 34) (ctx.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).contrast.toDouble() else 0.0
}
