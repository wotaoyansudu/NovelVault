package com.deepseek.novelvault.ui.settings

import android.content.Context
import com.deepseek.novelvault.data.backup.BackupGateway
import com.deepseek.novelvault.data.backup.RoomBackupGateway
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
    fun provideSettingsStore(@ApplicationContext context: Context): SettingsStore =
        SharedPreferencesSettingsStore.create(context)

    /**
     * M6.3 设置页需要 BackupManager；t11 的 RoomBackupGateway 当时只标了 @Inject，
     * 没有绑定接口。这里补上（后续可移入 data/backup 的模块）。
     */
    @Provides
    @Singleton
    fun provideBackupGateway(impl: RoomBackupGateway): BackupGateway = impl
}
