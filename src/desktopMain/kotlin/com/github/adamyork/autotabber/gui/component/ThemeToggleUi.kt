package com.github.adamyork.autotabber.gui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import me.tatarka.inject.annotations.Inject

class ThemeToggleUi @Inject constructor() {
    @Composable
    fun Build(darkTheme: Boolean, onDarkThemeChange: (Boolean) -> Unit) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Switch(
                checked = darkTheme,
                onCheckedChange = onDarkThemeChange,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedBorderColor = MaterialTheme.colorScheme.primary
                )
            )
            Text(
                text = if (darkTheme) "Dark mode" else "Light mode",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
