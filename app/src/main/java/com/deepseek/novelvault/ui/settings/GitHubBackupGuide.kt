package com.deepseek.novelvault.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.net.toUri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.sync.SyncConfig
import com.deepseek.novelvault.ui.components.*
import com.deepseek.novelvault.ui.detail.DetailSectionHeader
import com.deepseek.novelvault.ui.detail.PaperPrimaryButton
import com.deepseek.novelvault.ui.theme.LocalNovelColors

private data class Lesson(
    val title: String,
    val summary: String,
    val instructions: List<Pair<String, String>>,
    val link: Pair<String, String>? = null,
)

private fun lessons(config: SyncConfig) = listOf(
    Lesson("准备 GitHub 账号", "GitHub 仓库就像一个带历史版本的文件夹。书迹会把书架保存成一个 JSON 文件。", listOf(
        "先选你的情况" to "第一次备份，从这里开始。已有 GitHub 账号可以跳到第 2 步。换手机且已有备份，请直接从目录打开第 6 步，先别点「立即上传」。",
        "注册并登录" to "点下方「注册 GitHub」，用常用邮箱注册，设置密码和用户名，按提示完成验证。到邮箱查收验证邮件，验证后登录。已有账号可选 Sign in。",
        "记下用户名" to "打开 GitHub 头像菜单，进入 Your profile（个人主页）。网址 github.com/ 后面的账号名就是用户名，例如 xiaoshu。填写仓库时用它，不填昵称或邮箱。",
        "先留一份本地副本" to "在书迹的「设置 → 导入与导出 → 导出 JSON」选择保存位置。备份中有书名、标签和评价等私人内容，请妥善保管。"
    ), "注册 GitHub" to "https://github.com/signup"),
    Lesson("创建私密仓库", "每个书架只需建一次仓库。以后备份和恢复都用同一个仓库。", listOf(
        "打开新建页面" to "点下方「新建私密仓库」，或在 GitHub 的 ＋ 菜单选 New repository。Owner 选自己的个人账号。",
        "填写仓库名" to "在 Repository name 填 novelvault-data。Description 可以留空。Visibility 选 Private（私有），避免书评和阅读记录被公开。",
        "初始化分支" to "开启 Add README，再点 Create repository。进入仓库的 Code 页，确认能看到 README.md，分支菜单里有 ${config.branch}。若默认分支名称不同，从分支菜单输入 ${config.branch} 并创建该分支。",
        "记下仓库地址" to "假如网址是 github.com/xiaoshu/novelvault-data，书迹里只需填写 xiaoshu/novelvault-data。请把 xiaoshu 换成自己的用户名。"
    ), "新建私密仓库" to "https://github.com/new?visibility=private&name=novelvault-data"),
    Lesson("生成专用 Token", "Token 是让书迹访问指定仓库的凭证。不要填写 GitHub 登录密码，也不要把 Token 发给他人。", listOf(
        "找到令牌设置" to "点下方入口，或在 GitHub 头像菜单依次进入 Settings → Developer settings → Personal access tokens → Fine-grained tokens。选择 Generate new token，按提示验证身份。",
        "设置用途和期限" to "Token name 填「书迹备份」或 NovelVault。Expiration 选择合适的有效期，例如 90 天。Resource owner 选择创建仓库的账号。",
        "只授权这一个仓库" to "在 Repository access 选 Only select repositories，展开仓库列表，勾选刚建的 novelvault-data。不要选择所有仓库。",
        "允许读写备份" to "在 Permissions 中点 Add permissions，找到仓库权限 Contents，选择 Read and write（读写）。保留自动附带的 Metadata 只读权限，无需添加其他权限。",
        "生成并复制" to "核对仓库和权限，点 Generate token。立即复制完整令牌，切回书迹保存。离开生成页后无法再次查看原文。不要截图或通过聊天转发。"
    ), "打开细粒度令牌设置" to "https://github.com/settings/personal-access-tokens"),
    Lesson("在书迹里连接", "点下方「返回配置」即可回到表单。再次打开教程会回到这一页。", listOf(
        "先保存仓库" to "点「仓库」输入框，填写自己的账号和仓库名，格式为 用户名/仓库名。不要加 https://、.git 或文件路径。点仓库下方的「保存」，确认显示自己的仓库。「清除仓库地址」只清除本机配置，不会删除远端文件。",
        "核对分支和路径" to "分支为 ${config.branch}，路径为 ${config.path}。这两项由书迹指定，不用在 GitHub 手动创建文件或文件夹。",
        "再保存 Token" to "在 Token 栏粘贴刚复制的完整令牌，点该栏下方的「保存」。已有凭证时先点「更换」。看到已保存的遮掩信息后，可清空剪贴板中的令牌。",
        "测试连接" to "点「测试连接」。看到连接成功后，检查仓库名和「私有」标记。如果显示「公开」或仓库名不对，先停下并修正。测试成功只说明能访问仓库，首次上传后才有备份。"
    )),
    Lesson("上传并核对备份", "上传会替换远端文件，不会合并两台设备的修改。书迹不会自动上传。", listOf(
        "确认哪台设备是最新的" to "在有完整书架的设备上操作。如果另一台设备有更新，先分别导出本地 JSON，核对后再上传。空书架换机请看下一步。",
        "手动上传" to "点「立即上传」，核对确认框中的仓库和文件路径，确认无误后点「上传」。网络请求完成前请耐心等待。",
        "验证结果" to "看到「已上传」后核对本数。点「在 GitHub 打开」，或在仓库的 Code 页面选择 ${config.branch} 分支，沿 ${config.path} 找到文件，核对最近一次提交。",
        "以后如何更新" to "添加书籍、改标签或写评价后，记得重新上传。备份保存封面网址，不含本机封面图片。换机后需要联网重新获取图片。"
    )),
    Lesson("换机与恢复", "新设备先恢复，再上传。空书架直接上传会覆盖远端已有备份。", listOf(
        "在旧手机上" to "若旧手机仍可使用，确认它的书架最新，完成第 5 步并记下仓库名。旧手机不在身边时，可登录 GitHub 确认备份文件是否存在。",
        "在新手机上" to "登录原 GitHub 账号，沿用原来的私密仓库。按第 3、4 步为新手机生成并保存专用 Token，测试连接。新手机若已有书籍，请先导出 JSON 留底。",
        "预览再导入" to "点「从仓库恢复」，检查预览中的新增、冲突和非法记录数量。文件不对或数量异常就点取消。若提示尚未上传，先检查账号、仓库、分支和文件路径。",
        "选择冲突处理" to "「跳过重复」保留本机已有记录，适合首次尝试。「覆盖同书」用备份更新重复项。「全部新建」尝试新增所有记录，仍可能跳过重复项。",
        "完成核对" to "点「开始导入」，回书架核对书名、数量、标签和评价。确认数据完整后再考虑下一次上传。"
    )),
    Lesson("故障与令牌安全", "排查时只需看错误码。请勿在反馈里附上 Token、账号密码或完整备份内容。", listOf(
        "401 · Token 无效" to "检查是否复制完整、过期或已撤销。必要时按第 3 步生成新令牌，再点「更换」和「保存」。",
        "403 · 无权限" to "核对令牌的账号、授权仓库和 Contents 读写权限。若仓库开启了分支保护，检查是否允许写入目标分支。遇到限流提示请稍后重试。",
        "404 · 找不到仓库或备份" to "检查「用户名/仓库名」有没有写错，令牌是否勾选了该私密仓库。恢复时还要确认 ${config.branch} 分支中已存在 ${config.path}。",
        "409 · 版本冲突" to "停止在多台设备同时上传，先导出本机 JSON，再到 GitHub 核对最新提交。确认哪一份要保留后再操作。",
        "429 或网络错误" to "限流时等待一段时间再试。网络错误时先用浏览器打开 github.com，确认网络恢复后再测试连接。",
        "令牌泄露或手机丢失" to "立即在 GitHub 的 Fine-grained tokens 页面删除对应令牌，重新生成并配置。书迹的「清除」只清理本机凭证和同步记录，不会撤销 GitHub 令牌或删除远端备份。"
    ), "管理 GitHub 令牌" to "https://github.com/settings/personal-access-tokens"),
)

@Composable
internal fun GitHubBackupGuide(config: SyncConfig) {
    val colors = LocalNovelColors.current
    val chapters = remember(config) { lessons(config) }
    var open by rememberSaveable { mutableStateOf(false) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth().clickable { open = true }.heightIn(min = 53.dp),
        verticalAlignment = Alignment.CenterVertically) {
        InkIcon(Ink.SHELF, tint = colors.star)
        Text("从零开始备份", Modifier.weight(1f).padding(horizontal = 10.dp),
            style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
        Text("操作教程 ›", style = paperLabelStyle(), color = colors.accent)
    }
    HorizontalDivider(color = colors.outline)
    if (!open) return
    val close = { open = false }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val context = LocalContext.current
        var menu by remember { mutableStateOf(false) }
        val current = chapters[index]
        Column(Modifier.fillMaxSize().background(colors.bg).safeDrawingPadding()) {
            PaperHeader("GitHub 备份教程", close) {
                Box {
                    TextButton(onClick = { menu = true }) { Text("目录", color = colors.accent) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = colors.surface) {
                        chapters.forEachIndexed { i, chapter ->
                            DropdownMenuItem(text = {
                                Text("${i + 1}  ${chapter.title}", color = if (i == index) colors.accent else colors.textPrimary)
                            }, onClick = { index = i; menu = false })
                        }
                    }
                }
            }
            key(index) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = paperInset()).padding(bottom = 20.dp)) {
                    PaperSummary("${index + 1} / ${chapters.size}   ${current.title}", current.summary)
                    current.instructions.forEach { (heading, detail) ->
                        DetailSectionHeader(heading)
                        Text(detail, style = MaterialTheme.typography.bodyMedium.copy(
                            lineHeight = MaterialTheme.typography.bodyLarge.lineHeight),
                            color = colors.textPrimary)
                    }
                    current.link?.let { (label, url) ->
                        TextButton(onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, R.string.settings_github_open_failed, Toast.LENGTH_SHORT).show()
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("$label ↗", color = colors.accent) }
                    }
                }
            }
            HorizontalDivider(color = colors.outline)
            Row(Modifier.fillMaxWidth().padding(horizontal = paperInset(), vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (index > 0) TextButton(onClick = { index-- }) { Text("上一步", color = colors.textSecondary) }
                if (index < chapters.lastIndex) TextButton(onClick = close) { Text("返回配置", color = colors.accent) }
                PaperPrimaryButton(if (index == chapters.lastIndex) "返回配置" else "下一步",
                    { if (index == chapters.lastIndex) close() else index++ }, Modifier.weight(1f))
            }
        }
    }
}
