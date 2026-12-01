package com.github.adamyork.autotabber.common.data

enum class Tuning(val displayName: String, val instrument: Instrument, val stringCount: Int, lowToHigh: List<Int>) {
    STANDARD_4("Standard (E A D G)", Instrument.BASS, 4, listOf(28, 33, 38, 43)),
    HALF_STEP_DOWN_4("Half step down (Eb Ab Db Gb)", Instrument.BASS, 4, listOf(27, 32, 37, 42)),
    DROP_D_4("Drop D (D A D G)", Instrument.BASS, 4, listOf(26, 33, 38, 43)),
    DROP_C_4("Drop C (C G C F)", Instrument.BASS, 4, listOf(24, 31, 36, 41)),

    STANDARD_BASS_5("Standard (B E A D G)", Instrument.BASS, 5, listOf(23, 28, 33, 38, 43)),
    DROP_A_BASS_5("Drop A (A E A D G)", Instrument.BASS, 5, listOf(21, 28, 33, 38, 43)),

    STANDARD_BASS_6("Standard (B E A D G C)", Instrument.BASS, 6, listOf(23, 28, 33, 38, 43, 48)),

    STANDARD_6("Standard (E A D G B E)", Instrument.GUITAR, 6, listOf(40, 45, 50, 55, 59, 64)),
    HALF_STEP_DOWN_6("Half step down (Eb Ab Db Gb Bb Eb)", Instrument.GUITAR, 6, listOf(39, 44, 49, 54, 58, 63)),
    FULL_STEP_DOWN_6("Full step down (D G C F A D)", Instrument.GUITAR, 6, listOf(38, 43, 48, 53, 57, 62)),
    DROP_D_6("Drop D (D A D G B E)", Instrument.GUITAR, 6, listOf(38, 45, 50, 55, 59, 64)),
    DROP_C_6("Drop C (C G C F A D)", Instrument.GUITAR, 6, listOf(36, 43, 48, 53, 57, 62)),
    DROP_G_6("Drop G (G D G C F A)", Instrument.GUITAR, 6, listOf(31, 38, 43, 48, 53, 57)),
    DADGAD_6("DADGAD", Instrument.GUITAR, 6, listOf(38, 45, 50, 55, 57, 62)),
    OPEN_G_6("Open G (D G D G B D)", Instrument.GUITAR, 6, listOf(38, 43, 50, 55, 59, 62)),
    OPEN_D_6("Open D (D A D F# A D)", Instrument.GUITAR, 6, listOf(38, 45, 50, 54, 57, 62)),

    STANDARD_7("Standard (B E A D G B E)", Instrument.GUITAR, 7, listOf(35, 40, 45, 50, 55, 59, 64)),
    HALF_STEP_DOWN_7("Half step down (Bb Eb Ab Db Gb Bb Eb)", Instrument.GUITAR, 7, listOf(34, 39, 44, 49, 54, 58, 63)),
    FULL_STEP_DOWN_7("Full step down (A D G C F A D)", Instrument.GUITAR, 7, listOf(33, 38, 43, 48, 53, 57, 62)),
    DROP_A_7("Drop A (A E A D G B E)", Instrument.GUITAR, 7, listOf(33, 40, 45, 50, 55, 59, 64)),
    DROP_G_7("Drop G (G D G C F A D)", Instrument.GUITAR, 7, listOf(31, 38, 43, 48, 53, 57, 62)),

    STANDARD_8("Standard (F# B E A D G B E)", Instrument.GUITAR, 8, listOf(30, 35, 40, 45, 50, 55, 59, 64)),
    HALF_STEP_DOWN_8("Half step down (F B Eb Ab Db Gb Bb Eb)", Instrument.GUITAR, 8, listOf(29, 34, 39, 44, 49, 54, 58, 63)),
    DROP_E_8("Drop E (E B E A D G B E)", Instrument.GUITAR, 8, listOf(28, 35, 40, 45, 50, 55, 59, 64)),
    DROP_G_8("Drop G (D G D G C F A D)", Instrument.GUITAR, 8, listOf(26, 31, 38, 43, 48, 53, 57, 62));

    companion object {
        val NOTE_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

        fun stringCounts(instrument: Instrument): List<Int> =
            entries.filter { it.instrument == instrument }.map { it.stringCount }.distinct().sorted()

        fun options(instrument: Instrument, stringCount: Int): List<Tuning> =
            entries.filter { it.instrument == instrument && it.stringCount == stringCount }

        fun default(instrument: Instrument): Tuning =
            options(instrument, if (instrument == Instrument.GUITAR) 6 else 4).first()

        fun noteName(midiPitch: Int): String =
            NOTE_NAMES[Math.floorMod(midiPitch, 12)] + (midiPitch / 12 - 1)
    }

    private val openPitches: List<Int> = lowToHigh.reversed()

    val strings: List<GuitarString> = GuitarString.entries.take(stringCount)

    fun openPitch(string: GuitarString): Int = openPitches[string.number - 1]

    override fun toString() = displayName
}
