package com.deepseek.novelvault.data.maint

import android.content.Context
import com.deepseek.novelvault.core.time.Clock
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object MaintenanceModule {

    @Provides
    @Singleton
    fun provideMaintenanceGateway(impl: RoomMaintenanceGateway): MaintenanceGateway = impl

    @Provides
    @Singleton
    fun provideDataInspector(
        gateway: MaintenanceGateway,
        @ApplicationContext context: Context,
        clock: Clock,
    ): DataInspector = DataInspector(
        gateway = gateway,
        coversDirectory = File(context.filesDir, "covers"),
        clock = clock,
    )
}
