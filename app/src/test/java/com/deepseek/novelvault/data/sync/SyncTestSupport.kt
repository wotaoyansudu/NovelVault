package com.deepseek.novelvault.data.sync

import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull

/**
 * 记录请求、按预设返回响应的「假服务器」。
 *
 * 本项目离线缓存里没有 MockWebServer / Robolectric，所以把 HTTP 传输抽象成
 * [HttpTransport] 后在这里替换掉：断言只看「发了什么请求、拿到什么状态码怎么映射」，
 * 一个字节都不出本机。
 */
internal class FakeHttpTransport : HttpTransport {

    val requests = mutableListOf<HttpRequest>()

    private val queue = ArrayDeque<Any>()

    fun enqueue(
        code: Int,
        body: String?,
        headers: Map<String, String> = emptyMap(),
    ): FakeHttpTransport {
        queue.addLast(HttpResponse(code, body, headers))
        return this
    }

    fun enqueueFailure(error: Throwable): FakeHttpTransport {
        queue.addLast(error)
        return this
    }

    override suspend fun execute(request: HttpRequest): HttpResponse {
        requests += request
        val next = queue.removeFirstOrNull()
            ?: throw IllegalStateException("没有更多预设响应：" + request.method + " " + request.url)
        if (next is Throwable) throw next
        return next as HttpResponse
    }
}

/** 内存键值存储：既能当假 SharedPreferences，也能直接断言「落盘的只有密文」。 */
internal class InMemorySyncStore : SyncKeyValueStore {

    private val strings = linkedMapOf<String, String>()
    private val longs = linkedMapOf<String, Long>()
    private val booleans = linkedMapOf<String, Boolean>()

    override fun getString(key: String): String? = strings[key]

    override fun putString(key: String, value: String) {
        strings[key] = value
    }

    override fun getLong(key: String, defaultValue: Long): Long = longs[key] ?: defaultValue

    override fun putLong(key: String, value: Long) {
        longs[key] = value
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean = booleans[key] ?: defaultValue

    override fun putBoolean(key: String, value: Boolean) {
        booleans[key] = value
    }

    override fun remove(key: String) {
        strings.remove(key)
        longs.remove(key)
        booleans.remove(key)
    }

    override fun keys(): Set<String> = linkedSetOf<String>().apply {
        addAll(strings.keys)
        addAll(longs.keys)
        addAll(booleans.keys)
    }

    fun allStrings(): Map<String, String> = strings.toMap()

    fun isEmpty(): Boolean = keys().isEmpty()
}

/** 可编排响应的假 GitHubApi：验证「先 GET sha 再 PUT / 409 重试一次」这类调用顺序。 */
internal class FakeGitHubApi : GitHubApi {

    data class FileCall(val owner: String, val repo: String, val path: String, val branch: String)

    data class PutCall(
        val owner: String,
        val repo: String,
        val path: String,
        val branch: String,
        val message: String,
        val base64Content: String,
        val sha: String?,
    )

    val getFileCalls = mutableListOf<FileCall>()
    val putFileCalls = mutableListOf<PutCall>()
    val getRepoCalls = mutableListOf<Pair<String, String>>()

    private val fileResponses = ArrayDeque<Result<GitHubFile?>>()
    private val putResponses = ArrayDeque<Result<GitHubPutResult>>()
    private val repoResponses = ArrayDeque<Result<GitHubRepo>>()

    fun enqueueFile(response: Result<GitHubFile?>): FakeGitHubApi {
        fileResponses.addLast(response)
        return this
    }

    fun enqueueFile(file: GitHubFile?): FakeGitHubApi = enqueueFile(Result.success(file))

    fun enqueuePut(response: Result<GitHubPutResult>): FakeGitHubApi {
        putResponses.addLast(response)
        return this
    }

    fun enqueuePut(result: GitHubPutResult): FakeGitHubApi = enqueuePut(Result.success(result))

    fun enqueueRepo(response: Result<GitHubRepo>): FakeGitHubApi {
        repoResponses.addLast(response)
        return this
    }

    fun enqueueRepo(repo: GitHubRepo): FakeGitHubApi = enqueueRepo(Result.success(repo))

    override suspend fun getRepo(owner: String, repo: String): GitHubRepo {
        getRepoCalls += owner to repo
        val next = repoResponses.removeFirstOrNull()
            ?: throw IllegalStateException("缺少 getRepo 预设响应")
        return next.getOrThrow()
    }

    override suspend fun getFile(owner: String, repo: String, path: String, branch: String): GitHubFile? {
        getFileCalls += FileCall(owner, repo, path, branch)
        val next = fileResponses.removeFirstOrNull()
            ?: throw IllegalStateException("缺少 getFile 预设响应")
        // 注意：预设值本身可以就是 null（「远端没有这个文件」），所以 elvis 只能作用在队列项上。
        return next.getOrThrow()
    }

    override suspend fun putFile(
        owner: String,
        repo: String,
        path: String,
        branch: String,
        message: String,
        base64Content: String,
        sha: String?,
    ): GitHubPutResult {
        putFileCalls += PutCall(owner, repo, path, branch, message, base64Content, sha)
        val next = putResponses.removeFirstOrNull()
            ?: throw IllegalStateException("缺少 putFile 预设响应")
        return next.getOrThrow()
    }
}

/**
 * 真值对：JVM 自带 JCEKS 承载 AES 密钥，配合 java.util.Base64 跑真正的加解密。
 *
 * 这样 Token 存储的「密文落盘 / 清除即删别名」是真验证过的，
 * 而不是用一个「假加密」把自己骗过去。
 */
internal class JvmKeyStoreBackend : KeyStoreBackend {

    private val password = "novelvault-test".toCharArray()

    private val keyStore: KeyStore = KeyStore.getInstance("JCEKS").apply { load(null, null) }

    override fun getOrCreateSecretKey(alias: String): SecretKey {
        (keyStore.getKey(alias, password) as? SecretKey)?.let { return it }
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        keyStore.setEntry(alias, KeyStore.SecretKeyEntry(key), KeyStore.PasswordProtection(password))
        return key
    }

    override fun deleteKey(alias: String) {
        if (containsKey(alias)) keyStore.deleteEntry(alias)
    }

    override fun containsKey(alias: String): Boolean = keyStore.containsAlias(alias)
}

/** 断言调用一定抛出指定分类的 [SyncException]，并把它返回给用例继续检查文案。 */
internal fun <T> expectSyncException(kind: SyncErrorKind, block: suspend () -> T): SyncException {
    var thrown: SyncException? = null
    try {
        runBlocking { block() }
    } catch (error: SyncException) {
        thrown = error
    }
    assertNotNull("预期抛出 SyncException（kind=" + kind + "）", thrown)
    assertEquals(kind, thrown!!.kind)
    return thrown
}
