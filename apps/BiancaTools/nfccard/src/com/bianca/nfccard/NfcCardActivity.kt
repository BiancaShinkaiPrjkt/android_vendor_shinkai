/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.bianca.nfccard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import com.bianca.tools.ui.BiancaToolsScaffold

class NfcCardActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NfcCardEngine.refreshState(this)
        setContent {
            val snackbarHostState = remember { SnackbarHostState() }
            BiancaToolsScaffold(
                title = getString(R.string.nfccard_title),
                subtitle = getString(R.string.nfccard_summary),
                headerIcon = Icons.Rounded.Nfc,
                onBack = { onBackPressedDispatcher.onBackPressed() },
                snackbarHostState = snackbarHostState,
            ) {
                NfcCardScreen(snackbarHostState = snackbarHostState)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        NfcCardEngine.refreshState(this)
    }
}
