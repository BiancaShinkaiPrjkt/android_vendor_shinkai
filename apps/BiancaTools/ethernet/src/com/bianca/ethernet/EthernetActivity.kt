/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.ethernet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import com.bianca.tools.ui.BiancaToolsScaffold

class EthernetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val controller = remember { EthernetController(applicationContext) }
            val snackbarHostState = remember { SnackbarHostState() }
            DisposableEffect(controller) {
                controller.start()
                onDispose { controller.stop() }
            }
            BiancaToolsScaffold(
                title = getString(R.string.ethernet_title),
                subtitle = getString(R.string.ethernet_summary),
                headerIcon = Icons.Rounded.SettingsEthernet,
                onBack = { onBackPressedDispatcher.onBackPressed() },
                snackbarHostState = snackbarHostState,
            ) {
                EthernetScreen(
                    controller = controller,
                    snackbarHostState = snackbarHostState,
                )
            }
        }
    }
}
