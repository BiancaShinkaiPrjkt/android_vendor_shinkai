/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.tools.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
fun BiancaToolsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoledBlack: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    UiStyleController.ensureInitialized(context)
    val storedAmoled by UiStyleController.amoledBlackEnabled.collectAsState()
    val useAmoled = amoledBlack ?: storedAmoled

    val baseScheme: ColorScheme = if (darkTheme) {
        dynamicDarkColorScheme(context)
    } else {
        dynamicLightColorScheme(context)
    }

    val colorScheme = if (darkTheme && useAmoled) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color.Black,
            surfaceContainerHigh = Color(0xFF1A1A1A),
            surfaceContainerHighest = Color(0xFF222222),
            surfaceBright = Color(0xFF161616),
        )
    } else {
        baseScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = findActivity(view.context)
            val window = activity?.window ?: return@SideEffect
            window.statusBarColor = colorScheme.surfaceContainer.toArgb()
            window.navigationBarColor = colorScheme.surfaceContainer.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val typography = rememberSystemTypography(context)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = content,
    )
}

private fun findActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

@Composable
private fun rememberSystemTypography(context: Context): Typography {
    val base = MaterialTheme.typography
    return remember(base, context) {
        val plain = configFontFamily(context, "config_bodyFontFamily")
        val brand = configFontFamily(context, "config_headlineFontFamily") ?: plain
        if (plain == null && brand == null) {
            base
        } else {
            val b = brand ?: plain!!
            val p = plain ?: brand!!
            fun TextStyle.with(f: FontFamily) = copy(fontFamily = f)
            base.copy(
                displayLarge = base.displayLarge.with(b),
                displayMedium = base.displayMedium.with(b),
                displaySmall = base.displaySmall.with(b),
                headlineLarge = base.headlineLarge.with(b),
                headlineMedium = base.headlineMedium.with(b),
                headlineSmall = base.headlineSmall.with(b),
                titleLarge = base.titleLarge.with(p),
                titleMedium = base.titleMedium.with(p),
                titleSmall = base.titleSmall.with(p),
                bodyLarge = base.bodyLarge.with(p),
                bodyMedium = base.bodyMedium.with(p),
                bodySmall = base.bodySmall.with(p),
                labelLarge = base.labelLarge.with(p),
                labelMedium = base.labelMedium.with(p),
                labelSmall = base.labelSmall.with(p),
            )
        }
    }
}

private fun configFontFamily(context: Context, name: String): FontFamily? = runCatching {
    val id = context.resources.getIdentifier(name, "string", "android")
    if (id == 0) return null
    val family = context.resources.getString(id)
    if (family.isEmpty()) null else FontFamily(Typeface.create(family, Typeface.NORMAL))
}.getOrNull()
