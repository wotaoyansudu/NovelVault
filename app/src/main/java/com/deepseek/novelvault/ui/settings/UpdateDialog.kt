package com.deepseek.novelvault.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.deepseek.novelvault.BuildConfig
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun UpdateDialog(close: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("release_source", 0) }
    var saved by remember {
        mutableStateOf(GitHubUpdate.savedRepository(
            prefs.getString("selected_repo", null), prefs.getString("repo", null)
        ))
    }
    var input by remember { mutableStateOf(saved) }
    fun saveRepo(value: String) {
        prefs.edit {
            remove("repo")
            if (value.isBlank()) remove("selected_repo") else putString("selected_repo", value)
        }
        saved = value
    }
    var apk by remember { mutableStateOf<ReleaseApk?>(null) }
    var busy by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val repo = GitHubUpdate.repository(input)
    AlertDialog(
        onDismissRequest = close,
        containerColor = LocalNovelColors.current.surface,
        shape = RoundedCornerShape(10.dp),
        title = { Text("检查更新") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("书迹  " + BuildConfig.VERSION_NAME)
                Text("填写书迹的公开 GitHub 发布仓库，检查时自动保存。检查更新不会上传书架数据。")
                OutlinedTextField(
                    value = input, enabled = !busy, singleLine = true,
                    onValueChange = { input = it; apk = null; ready = false; message = "" },
                    label = { Text("用户名/仓库名 或 GitHub 地址") },
                    isError = input.isNotBlank() && repo == null,
                )
                if (saved.isNotEmpty()) {
                    TextButton(enabled = !busy, onClick = {
                        saveRepo("")
                        input = ""
                        apk = null
                        ready = false
                        message = "已清除更新仓库地址"
                    }) { Text("清除仓库地址") }
                }
                if (message.isNotEmpty()) Text(message)
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(if (busy) "取消" else "关闭") } },
        confirmButton = {
            TextButton(enabled = !busy && repo != null, onClick = {
                if (repo == null) return@TextButton
                val release = apk
                scope.launch {
                    busy = true
                    try {
                        when {
                            release == null -> {
                                saveRepo(repo)
                                message = "正在检查正式版…"
                                apk = GitHubUpdate.latest(repo)
                                message = apk?.let { "发现新版本 " + it.tag + "（" + (it.size / 1048576.0).toInt() + " MB）" }
                                    ?: "当前已是最新版本"
                            }
                            !ready -> {
                                GitHubUpdate.download(context, release) { message = "正在下载 $it%" }
                                ready = true
                                message = "安装包已校验，点击安装继续"
                            }
                            GitHubUpdate.install(context) -> close()
                            else -> message = "允许书迹安装应用后，请返回并再次点击安装"
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: IllegalStateException) {
                        message = error.message ?: "无法完成更新"
                    } catch (_: Exception) {
                        message = "更新失败，请检查网络、仓库和设备存储后重试"
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (ready) "安装" else if (apk != null) "下载更新" else "检查更新") }
        },
    )
}
