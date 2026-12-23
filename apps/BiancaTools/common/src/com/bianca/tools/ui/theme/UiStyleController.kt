/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.tools.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object UiStyleController {
    private val _blurEnabled = MutableStateFlow(false)
    val blurEnabled: StateFlow<Boolean> = _blurEnabled.asStateFlow()

    private val _amoledBlackEnabled = MutableStateFlow(false)
    val amoledBlackEnabled: StateFlow<Boolean> = _amoledBlackEnabled.asStateFlow()

    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(
                "BiancaToolsUiStyle",
                Context.MODE_PRIVATE,
            )
            _blurEnabled.value = false
            _amoledBlackEnabled.value = prefs.getBoolean("amoled_black_enabled", false)
            initialized = true
        }
    }
}
