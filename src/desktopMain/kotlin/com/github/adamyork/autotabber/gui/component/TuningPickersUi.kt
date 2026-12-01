package com.github.adamyork.autotabber.gui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.adamyork.autotabber.common.data.Instrument
import com.github.adamyork.autotabber.common.data.Tuning
import me.tatarka.inject.annotations.Inject

class TuningPickersUi @Inject constructor(private val dropdownPickerUi: DropdownPickerUi) {
    @Composable
    fun Build(tuning: Tuning, onTuningSelected: (Tuning) -> Unit) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            dropdownPickerUi.Build(
                label = "Instrument",
                options = Instrument.entries,
                selected = tuning.instrument,
                optionLabel = { it.displayName },
                onSelected = { instrument -> onTuningSelected(Tuning.default(instrument)) },
                modifier = Modifier.weight(1f)
            )
            dropdownPickerUi.Build(
                label = "Strings",
                options = Tuning.stringCounts(tuning.instrument),
                selected = tuning.stringCount,
                optionLabel = { it.toString() },
                onSelected = { count ->
                    val options = Tuning.options(tuning.instrument, count)
                    val sameName = options.firstOrNull { it.displayName.substringBefore(" (") == tuning.displayName.substringBefore(" (") }
                    onTuningSelected(sameName ?: options.first())
                },
                modifier = Modifier.weight(0.7f)
            )
            dropdownPickerUi.Build(
                label = "Tuning",
                options = Tuning.options(tuning.instrument, tuning.stringCount),
                selected = tuning,
                optionLabel = { it.displayName },
                onSelected = onTuningSelected,
                modifier = Modifier.weight(2.2f)
            )
        }
    }
}
