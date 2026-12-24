package com.deepseek.novelvault.ui.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.deepseek.novelvault.BuildConfig
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal data class ReleaseApk(val tag: String, val url: String, val size: Long, val digest: String?)

internal object GitHubUpdate {
    // 2.0.8 在点击检查时也会保存预填值，升级后不再沿用这个隐式选择。
    fun savedRepository(selected: String?, legacy: String?): String =
        selected ?: legacy?.takeUnless { it.equals("wotaoyansudu/NovelVault", ignoreCase = true) }.orEmpty()

    private val client by lazy {
        OkHttpClient.Builder().callTimeout(3, TimeUnit.MINUTES).retryOnConnectionFailure(false).build()
    }
    private val pattern = Regex("""(?:https://github\.com/)?([A-Za-z0-9-]+/[A-Za-z0-9_][A-Za-z0-9_.-]*)(?:/releases(?:/latest)?)?/?""")
    fun repository(input: String) = pattern.matchEntire(input.trim())?.groupValues?.get(1)?.removeSuffix(".git")

    private fun numbers(tag: String) = Regex("""[vV]?(\d+)\.(\d+)\.(\d+)""").matchEntire(tag)
        ?.groupValues?.drop(1)?.map { it.toInt() } ?: error("版本标签需使用 v2.0.9 或 2.0.9 格式")

    fun parse(repo: String, json: String, installed: String): ReleaseApk? {
        val release = Json.parseToJsonElement(json).jsonObject
        check(listOf("draft", "prerelease").none { release[it]?.jsonPrimitive?.booleanOrNull == true }) {
            "没有正式发布的版本"
        }
        val tag = release.getValue("tag_name").jsonPrimitive.content
        val local = numbers(installed.substringBefore('-'))
        val remote = numbers(tag)
        val changed = local.indices.firstOrNull { local[it] != remote[it] } ?: return null
        if (remote[changed] < local[changed]) return null
        val assets = release.getValue("assets").jsonArray.map { it.jsonObject }.filter {
            val name = it.getValue("name").jsonPrimitive.content
            name.endsWith(".apk", true) && !name.contains("debug", true) &&
                name.matches(Regex("[a-zA-Z0-9._-]+"))
        }
        val version = tag.trimStart('v', 'V')
        val asset = assets.singleOrNull() ?: assets.singleOrNull {
            it.getValue("name").jsonPrimitive.content.equals("NovelVault-$version-release.apk", true)
        } ?: error("未找到唯一的正式版 APK，请检查发布附件")
        val name = asset.getValue("name").jsonPrimitive.content
        val url = asset.getValue("browser_download_url").jsonPrimitive.content
        check(url.equals("https://github.com/$repo/releases/download/$tag/$name", true)) {
            "安装包地址与发布仓库不一致"
        }
        val size = asset.getValue("size").jsonPrimitive.long
        check(size in 1..250_000_000L) { "安装包大小异常" }
        return ReleaseApk(tag, url, size, asset["digest"]?.jsonPrimitive?.contentOrNull)
    }

    private fun request(url: String): Response {
        val response = client.newCall(Request.Builder().url(url).header("User-Agent", "NovelVault").build()).execute()
        if (response.isSuccessful && response.request.url.isHttps) return response
        response.close()
        error(when (response.code) {
            404 -> "找不到公开仓库或正式发布版本"
            403, 429 -> "GitHub 限制访问，请稍后重试"
            else -> "GitHub 请求失败（" + response.code + "）"
        })
    }

    suspend fun latest(repo: String) = withContext(Dispatchers.IO) {
        require(repo == repository(repo))
        request("https://api.github.com/repos/$repo/releases/latest").use {
            parse(repo, requireNotNull(it.body).string(), BuildConfig.VERSION_NAME)
        }
    }

    private fun file(context: Context) = File(context.cacheDir, "updates/NovelVault.apk")

    @Suppress("DEPRECATION")
    private fun verify(context: Context, apk: File) {
        val pm = context.packageManager
        val local = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        val next = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES)
            ?: error("无法读取安装包")
        check(next.packageName == local.packageName && next.versionCode > local.versionCode) {
            "应用包名不匹配或版本号未递增"
        }
        val signatures = local.signatures?.toSet()
        check(!signatures.isNullOrEmpty() && next.signatures?.toSet() == signatures) { "应用签名不匹配" }
    }

    suspend fun download(context: Context, apk: ReleaseApk, progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        val destination = file(context)
        val dir = requireNotNull(destination.parentFile)
        dir.mkdirs()
        val temp = File.createTempFile("release", ".apk", dir)
        try {
            val hash = MessageDigest.getInstance("SHA-256")
            var bytes = 0L
            request(apk.url).use { response ->
                val input = requireNotNull(response.body).byteStream()
                temp.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        bytes += n
                        check(bytes <= apk.size) { "下载大小异常" }
                        output.write(buffer, 0, n)
                        hash.update(buffer, 0, n)
                        progress((100 * bytes / apk.size).toInt())
                    }
                }
            }
            check(bytes == apk.size) { "下载不完整，请重试" }
            if (apk.digest != null) {
                val digest = hash.digest().joinToString("") { "%02x".format(it) }
                check(apk.digest.equals("sha256:$digest", true)) { "安装包校验失败" }
            }
            verify(context, temp)
            currentCoroutineContext().ensureActive()
            check(temp.renameTo(destination)) { "无法保存安装包" }
        } finally {
            temp.delete()
        }
    }

    fun install(context: Context): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, ("package:" + context.packageName).toUri()))
            return false
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", file(context))
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        return true
    }
}
