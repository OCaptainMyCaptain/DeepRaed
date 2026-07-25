package com.deepread.di

import android.content.Context
import com.deepread.data.DisplaySettingsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SettingsModule {

    @Provides
    @Singleton
    fun provideDisplaySettingsRepository(
        @ApplicationContext context: Context
    ): DisplaySettingsRepository = DisplaySettingsRepository(context)
}
