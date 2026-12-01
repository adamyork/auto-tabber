package com.github.adamyork.autotabber.service

import com.github.adamyork.autotabber.AppScope
import me.tatarka.inject.annotations.IntoSet
import me.tatarka.inject.annotations.Provides

interface ServiceConfig {
    @AppScope
    @IntoSet
    @Provides
    fun provideMusicXmlOutputService(impl: MusicXmlOutputService): OutputService = impl

    @AppScope
    @IntoSet
    @Provides
    fun provideAsciiOutputService(impl: AsciiOutputService): OutputService = impl

    @AppScope
    @Provides
    fun provideAudioService(impl: WavAudioService): AudioService = impl

    @AppScope
    @Provides
    fun provideSongService(impl: DefaultSongService): SongService = impl
}
