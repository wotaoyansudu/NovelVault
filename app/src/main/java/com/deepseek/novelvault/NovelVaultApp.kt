package com.deepseek.novelvault

import android.app.Application
import androidx.core.content.edit
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import com.deepseek.novelvault.data.cover.CoverStore
import com.deepseek.novelvault.data.cover.CoverSync
import com.deepseek.novelvault.data.db.AppDatabase
import com.deepseek.novelvault.data.db.DatabaseContract
import com.deepseek.novelvault.data.db.SourceDao
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Hilt 入口（docs/02 §1）。 */
@HiltAndroidApp
class NovelVaultApp : Application() {

    /** M0 自检：应用启动时就打开数据库，确认首次建库与 4 条预置来源都到位（docs/05 T0.3）。 */
    @Inject
    lateinit var sourceDao: SourceDao

    @Inject lateinit var database: AppDatabase
    @Inject lateinit var coverStore: CoverStore

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // 旧版专用的同步配置和加密密钥。保留书架、封面及独立的更新源。
    private fun removeLegacyBackupCredentials() {
        val migration = getSharedPreferences("local_migrations", MODE_PRIVATE)
        if (migration.getBoolean("removed_sync", false)) return
        runCatching {
            check(deleteSharedPreferences("sync_prefs"))
            val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val alias = "novelvault_github_token"
            if (store.containsAlias(alias)) store.deleteEntry(alias)
            migration.edit { putBoolean("removed_sync", true) }
        }.onFailure { Log.w(TAG, "Legacy backup cleanup deferred") }
    }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch { removeLegacyBackupCredentials() }
        val covers = CoverSync(database.coverDao(), coverStore)
        val connectivity = getSystemService(ConnectivityManager::class.java)
        // 与 Application 同生命周期。恢复联网后重新尝试未下载的封面。
        runCatching {
            connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = covers.retryPending()
            })
        }.onFailure { Log.w(TAG, "Network callback unavailable", it) }
        applicationScope.launch {
            try {
                covers.run(database.invalidationTracker.createFlow("novels"))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Cover sync stopped", error)
            }
        }
        applicationScope.launch {
            runCatching { sourceDao.all() }
                .onSuccess { sources ->
                    Log.i(
                        TAG,
                        "Room ready: ${DatabaseContract.NAME} v${DatabaseContract.VERSION}, " +
                            "sources=${sources.size} " +
                            sources.joinToString(prefix = "[", postfix = "]") { source ->
                                "${source.name}/${source.siteKey ?: "null"}" +
                                    "/sort=${source.sortOrder}/builtIn=${source.builtIn}"
                            },
                    )
                }
                .onFailure { error -> Log.e(TAG, "Room init failed", error) }
        }
    }

    private companion object {
        const val TAG = "NovelVault"
    }
}
