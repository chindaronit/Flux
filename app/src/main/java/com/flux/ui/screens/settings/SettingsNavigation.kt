package com.flux.ui.screens.settings

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.LocalListDetailSceneScope
import androidx.compose.runtime.Composable

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun settingsNavigationIcon(content: @Composable () -> Unit): @Composable () -> Unit = {
    if (LocalListDetailSceneScope.current == null) content()
}