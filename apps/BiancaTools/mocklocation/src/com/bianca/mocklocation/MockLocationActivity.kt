/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.mocklocation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import com.bianca.tools.ui.BiancaToolsScaffold

class MockLocationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        MockLocationEngine.refreshState(this)
        setContent {
            val snackbarHostState = remember { SnackbarHostState() }
            BiancaToolsScaffold(
                title = getString(R.string.mock_location_title),
                subtitle = getString(R.string.mock_location_summary),
                headerIcon = Icons.Rounded.LocationOn,
                onBack = { onBackPressedDispatcher.onBackPressed() },
                snackbarHostState = snackbarHostState,
            ) {
                MockLocationScreen(snackbarHostState = snackbarHostState)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        MockLocationEngine.refreshState(this)
    }
}
