/*
 * SPDX-FileCopyrightText: 2026 Bianca Project
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.bianca.tools.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.settingslib.spa.framework.theme.SettingsSpace
import com.android.settingslib.spa.framework.theme.settingsBackground
import com.bianca.tools.ui.theme.BiancaToolsTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BiancaToolsScaffold(
    title: String,
    subtitle: String? = null,
    secondarySubtitle: String? = null,
    headerIcon: ImageVector? = null,
    scrollable: Boolean = true,
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.(PaddingValues) -> Unit,
) {
    BiancaToolsTheme {
        val colorScheme = MaterialTheme.colorScheme

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = colorScheme.settingsBackground,
            snackbarHost = {
                if (snackbarHostState != null) {
                    SnackbarHost(hostState = snackbarHostState)
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        FilledTonalIconButton(
                            onClick = onBack,
                            shape = IconButtonDefaults.smallRoundShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = colorScheme.surfaceContainerHighest,
                            ),
                            modifier = Modifier.padding(start = 8.dp, end = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = null,
                            )
                        }
                    },
                    actions = { actions() },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colorScheme.settingsBackground,
                        scrolledContainerColor = colorScheme.surfaceContainer,
                    ),
                )
            },
        ) { innerPadding ->
            val baseMod = Modifier
                .fillMaxSize()
                .padding(innerPadding)
            val bodyMod = if (scrollable) {
                baseMod
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = SettingsSpace.small1,
                        end = SettingsSpace.small1,
                        top = SettingsSpace.extraSmall4,
                        bottom = SettingsSpace.medium1,
                    )
            } else {
                baseMod.padding(
                    start = SettingsSpace.small1,
                    end = SettingsSpace.small1,
                    top = SettingsSpace.extraSmall4,
                    bottom = SettingsSpace.medium1,
                )
            }
            Column(
                modifier = bodyMod,
                verticalArrangement = Arrangement.spacedBy(SettingsSpace.small1),
            ) {
                content(PaddingValues(0.dp))
            }
        }
    }
}
