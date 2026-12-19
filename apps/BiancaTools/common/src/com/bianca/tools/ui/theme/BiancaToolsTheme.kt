/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.tools.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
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
    val configuration = LocalConfiguration.current
    val base = MaterialTheme.typography
    return remember(configuration, base) {
        val plain = configFontFamily(
            context,
            normalName = "config_bodyFontFamily",
            mediumName = "config_bodyFontFamilyMedium",
        ) ?: FontFamily.Default
        val brand = configFontFamily(
            context,
            normalName = "config_headlineFontFamily",
            mediumName = "config_headlineFontFamilyMedium",
        ) ?: plain
        base.copy(
            displayLarge = base.displayLarge.copy(fontFamily = brand),
            displayMedium = base.displayMedium.copy(fontFamily = brand),
            displaySmall = base.displaySmall.copy(fontFamily = brand),
            headlineLarge = base.headlineLarge.copy(fontFamily = brand),
            headlineMedium = base.headlineMedium.copy(fontFamily = brand),
            headlineSmall = base.headlineSmall.copy(fontFamily = brand),
            titleLarge = TextStyle(
                fontFamily = brand,
                fontWeight = FontWeight.Normal,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                letterSpacing = 0.02.em,
                hyphens = Hyphens.Auto,
            ),
            titleMedium = TextStyle(
                fontFamily = brand,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.02.em,
                hyphens = Hyphens.Auto,
            ),
            titleSmall = TextStyle(
                fontFamily = brand,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.02.em,
                hyphens = Hyphens.Auto,
            ),
            bodyLarge = TextStyle(
                fontFamily = plain,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.01.em,
                hyphens = Hyphens.Auto,
            ),
            bodyMedium = TextStyle(
                fontFamily = plain,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.01.em,
                hyphens = Hyphens.Auto,
            ),
            bodySmall = TextStyle(
                fontFamily = plain,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.01.em,
                hyphens = Hyphens.Auto,
            ),
            labelLarge = TextStyle(
                fontFamily = plain,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.01.em,
                hyphens = Hyphens.Auto,
            ),
            labelMedium = TextStyle(
                fontFamily = plain,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.01.em,
                hyphens = Hyphens.Auto,
            ),
            labelSmall = TextStyle(
                fontFamily = plain,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.01.em,
                hyphens = Hyphens.Auto,
            ),
        )
    }
}

@OptIn(ExperimentalTextApi::class)
private fun configFontFamily(
    context: Context,
    normalName: String,
    mediumName: String,
): FontFamily? = runCatching {
    val normalId = context.resources.getIdentifier(normalName, "string", "android")
    val normal = if (normalId != 0) context.resources.getString(normalId) else ""
    if (normal.isEmpty()) return null
    val mediumId = context.resources.getIdentifier(mediumName, "string", "android")
    val medium = if (mediumId != 0) context.resources.getString(mediumId).ifEmpty { normal } else normal
    FontFamily(
        Font(DeviceFontFamilyName(normal), FontWeight.Normal),
        Font(DeviceFontFamilyName(medium), FontWeight.Medium),
        Font(DeviceFontFamilyName(medium), FontWeight.SemiBold),
        Font(DeviceFontFamilyName(medium), FontWeight.Bold),
    )
}.getOrNull()
