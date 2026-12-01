package com.github.adamyork.autotabber.gui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import me.tatarka.inject.annotations.Inject

class SecondaryButtonUi @Inject constructor() {
    @Composable
    fun Build(text: String, onClick: () -> Unit, enabled: Boolean = true) {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            border = BorderStroke(
                width = 1.5.dp,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            ),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
        ) {
            Text(text)
        }
    }
}
