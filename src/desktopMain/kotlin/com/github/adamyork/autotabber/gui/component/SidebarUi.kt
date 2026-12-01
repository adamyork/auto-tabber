package com.github.adamyork.autotabber.gui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.adamyork.autotabber.gui.AutoTabberColorScheme
import com.github.adamyork.autotabber.gui.data.AppStep
import me.tatarka.inject.annotations.Inject

class SidebarUi @Inject constructor(
    private val colorScheme: AutoTabberColorScheme,
    private val themeToggleUi: ThemeToggleUi
) {
    private companion object {
        const val SIDEBAR_WIDTH = 220
    }

    @Composable
    fun Build(step: AppStep, darkTheme: Boolean, onDarkThemeChange: (Boolean) -> Unit) {
        Column(
            modifier = Modifier
                .width(SIDEBAR_WIDTH.dp)
                .fillMaxHeight()
                .background(colorScheme.getSidebarColor())
                .padding(vertical = 20.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "AT",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
                Column {
                    Text(text = "Auto-Tabber", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Audio to guitar tab",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(28.dp))

            AppStep.entries.forEachIndexed { index, item ->
                StepItem(number = index + 1, step = item, current = step)
            }

            Spacer(Modifier.weight(1f))

            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                themeToggleUi.Build(darkTheme = darkTheme, onDarkThemeChange = onDarkThemeChange)
            }
        }
    }

    @Composable
    private fun StepItem(number: Int, step: AppStep, current: AppStep) {
        val active = step == current
        val done = step.ordinal < current.ordinal
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(36.dp)
                    .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
            )
            Spacer(Modifier.width(18.dp))
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .then(
                        if (active || done) {
                            Modifier.background(MaterialTheme.colorScheme.primary)
                        } else {
                            Modifier.border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (done) "✓" else number.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active || done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(14.dp))
            Text(
                text = step.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
