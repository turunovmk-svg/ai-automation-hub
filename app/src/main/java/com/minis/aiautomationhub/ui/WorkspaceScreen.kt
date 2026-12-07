package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.weight
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable

/**
 * Simultaneous browser + local assistant workspace. It uses side-by-side panes
 * on wide displays and stacked panes on phone-sized displays to keep both tools
 * available without navigating away from the current task.
 */
@Composable
fun WorkspaceScreen(context: Context, onBack: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 700.dp) {
            Row(Modifier.fillMaxSize()) {
                BrowserScreen(context = context, onBack = onBack, modifier = Modifier.weight(1f))
                LocalAiScreen(context = context, onBack = onBack, modifier = Modifier.weight(1f))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                BrowserScreen(context = context, onBack = onBack, modifier = Modifier.weight(1f))
                LocalAiScreen(context = context, onBack = onBack, modifier = Modifier.weight(1f))
            }
        }
    }
}
