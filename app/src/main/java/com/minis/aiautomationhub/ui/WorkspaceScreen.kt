package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
    val colors = hubColors()
    val typography = hubTypography()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wideLayout = maxWidth >= 700.dp
        Column(Modifier.fillMaxSize()) {
            androidx.compose.material3.Text(
                "Совместная работа: браузер и локальный ИИ. На устройстве с 4 ГБ ОЗУ используйте небольшую GGUF-модель; тяжёлые страницы и крупные модели могут конкурировать за память.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
            if (wideLayout) {
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    BrowserScreen(context = context, onBack = onBack, modifier = Modifier.weight(1f))
                    LocalAiScreen(context = context, onBack = onBack, modifier = Modifier.weight(1f))
                }
            } else {
                Column(Modifier.fillMaxWidth().weight(1f)) {
                    BrowserScreen(context = context, onBack = onBack, modifier = Modifier.weight(1f))
                    LocalAiScreen(context = context, onBack = onBack, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
