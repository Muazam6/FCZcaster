package com.fczcaster.core.data.di

import android.content.Context
import androidx.room.Room
import com.fczcaster.core.data.local.FCZDatabase
import com.fczcaster.core.data.local.dao.LogDao
import com.fczcaster.core.data.local.dao.TrackDao
import com.fczcaster.core.data.repository.BroadcastRepositoryImpl
import com.fczcaster.core.data.repository.LogRepositoryImpl
import com.fczcaster.core.data.repository.MusicRepositoryImpl
import com.fczcaster.core.data.repository.SettingsRepositoryImpl
import com.fczcaster.core.domain.repository.BroadcastRepository
import com.fczcaster.core.domain.repository.LogRepository
import com.fczcaster.core.domain.repository.MusicRepository
import com.fczcaster.core.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindModule {
    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindLogRepository(impl: LogRepositoryImpl): LogRepository

    @Binds
    @Singleton
    abstract fun bindMusicRepository(impl: MusicRepositoryImpl): MusicRepository

    @Binds
    @Singleton
    abstract fun bindBroadcastRepository(impl: BroadcastRepositoryImpl): BroadcastRepository
}

@Module
@InstallIn(SingletonComponent::class)
object DataProvideModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): FCZDatabase =
        Room.databaseBuilder(context, FCZDatabase::class.java, "fczcaster.db").build()

    @Provides
    fun provideTrackDao(database: FCZDatabase): TrackDao = database.trackDao()

    @Provides
    fun provideLogDao(database: FCZDatabase): LogDao = database.logDao()
}
