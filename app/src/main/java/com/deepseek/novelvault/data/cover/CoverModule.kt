package com.deepseek.novelvault.data.cover

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/** 封面子系统的 Hilt 装配（M4 添加页/编辑页与 M6 清理任务共用）。 */
@Module
@InstallIn(SingletonComponent::class)
object CoverModule {

    @Provides
    @Singleton
    fun provideCoverHttpClient(): CoverHttpClient = OkHttpCoverHttpClient()

    @Provides
    @Singleton
    fun provideCoverImageCodec(): CoverImageCodec = AndroidCoverImageCodec()

    @Provides
    @Singleton
    fun provideCoverStore(
        @ApplicationContext context: Context,
        httpClient: CoverHttpClient,
        codec: CoverImageCodec,
    ): CoverStore = CoverStore(
        directory = File(context.filesDir, "covers"),
        httpClient = httpClient,
        codec = codec,
    )
}
