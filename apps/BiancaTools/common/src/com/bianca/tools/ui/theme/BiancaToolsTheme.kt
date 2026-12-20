/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.bianca.tools.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.android.settingslib.spa.framework.theme.SettingsTheme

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

    SettingsTheme {
        val baseScheme = MaterialTheme.colorScheme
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
                window.statusBarColor = Color.Transparent.toArgb()
                window.navigationBarColor = Color.Transparent.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }

        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            shapes = MaterialTheme.shapes,
            typography = MaterialTheme.typography,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}

private fun findActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
