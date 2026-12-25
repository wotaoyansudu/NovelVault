package com.deepseek.novelvault.data.sync

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 同步层 Hilt 装配（M6.5）。
 *
 * Token 加密密钥放在 Android Keystore，密文与配置、上次同步结果共用 sync_prefs。
 * GitHubSyncRepository 自身有 @Inject 构造器，不需要在此重复提供。
 */
@Module
@InstallIn(SingletonComponent::class)
object SyncModule {

    @Provides
    @Singleton
    fun provideSyncKeyValueStore(@ApplicationContext context: Context): SyncKeyValueStore =
        SharedPreferencesSyncStore.create(context)

    @Provides
    @Singleton
    fun provideTokenStore(storage: SyncKeyValueStore): TokenStore = EncryptedTokenStore(
        storage = storage,
        cipher = AesGcmTokenCipher(AndroidKeyStoreBackend()),
    )

    @Provides
    @Singleton
    fun provideSyncSettings(storage: SyncKeyValueStore): SyncSettings =
        PreferencesSyncSettings(storage)

    @Provides
    @Singleton
    fun provideSyncStateStore(storage: SyncKeyValueStore): SyncStateStore =
        PreferencesSyncStateStore(storage)

    @Provides
    @Singleton
    fun provideHttpTransport(): HttpTransport = OkHttpTransport()

    @Provides
    @Singleton
    fun provideGitHubApi(transport: HttpTransport, tokenStore: TokenStore): GitHubApi =
        OkHttpGitHubApi(
            transport = transport,
            tokenProvider = { tokenStore.readToken() },
        )
}
