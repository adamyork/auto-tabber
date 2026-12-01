package com.github.adamyork.autotabber.common.data

import kotlin.math.abs
import kotlin.math.ln

enum class NoteValue(
    val displayName: String, val quarters: Double, val musicXmlType: String,
    val dots: Int = 0,
    val triplet: Boolean = false
) {
    WHOLE("whole", 4.0, "whole"),
    DOTTED_HALF("dotted half", 3.0, "half", 1),
    HALF("half", 2.0, "half"),
    DOTTED_QUARTER("dotted quarter", 1.5, "quarter", 1),
    QUARTER("quarter", 1.0, "quarter"),
    DOTTED_EIGHTH("dotted eighth", 0.75, "eighth", 1),
    EIGHTH("eighth", 0.5, "eighth"),
    DOTTED_SIXTEENTH("dotted sixteenth", 0.375, "16th", 1),
    SIXTEENTH("sixteenth", 0.25, "16th"),
    THIRTY_SECOND("thirty-second", 0.125, "32nd"),
    QUARTER_TRIPLET("quarter triplet", 2.0 / 3, "quarter", triplet = true),
    EIGHTH_TRIPLET("eighth triplet", 1.0 / 3, "eighth", triplet = true),
    SIXTEENTH_TRIPLET("sixteenth triplet", 1.0 / 6, "16th", triplet = true);

    companion object {
        const val UNITS_PER_QUARTER = 24

        fun fillable(units: Int): Boolean = units == 0 || (units in 1 until FILLABLE.size && FILLABLE[units])

        private val FILLABLE: BooleanArray = BooleanArray(UNITS_PER_QUARTER * 16).also { reachable ->
            reachable[0] = true
            for (total in 1 until reachable.size) {
                reachable[total] = entries.any { total >= it.units && reachable[total - it.units] }
            }
        }

        fun roundUp(quarters: Double): NoteValue =
            entries.filter { !it.triplet && it.dots == 0 && it.quarters >= quarters - 1e-9 }.minByOrNull { it.quarters }
                ?: WHOLE

        fun nearest(
            quarters: Double,
            maxQuarters: Double = WHOLE.quarters,
            accept: (NoteValue) -> Boolean = { true }
        ): NoteValue {
            val fitting = entries.filter { it.quarters <= maxQuarters + 1e-9 && accept(it) }
                .ifEmpty { entries.filter { it.quarters <= maxQuarters + 1e-9 } }
                .ifEmpty { listOf(THIRTY_SECOND) }
            return fitting.minBy { abs(ln(quarters.coerceAtLeast(1e-6) / it.quarters)) }
        }
    }

    val units: Int get() = Math.round(quarters * UNITS_PER_QUARTER).toInt()

    override fun toString() = displayName
}
