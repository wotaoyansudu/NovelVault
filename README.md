# 书迹 · NovelVault

**给读过的网文留一份自己的档案。** 书迹是一款 Android 藏书管理应用。把分散在不同平台的作品放进同一个书架，记下读到哪一章、为什么搁置，以及读完后的评分和感想。

**Android 8.0 及以上** · 纸墨书房 · 浅色 / 深色 / 跟随系统

## 从一本书开始

1. 点击书架底部的 **＋**，输入书名。默认查询全部来源，也可以指定起点、番茄、刺猬猫、飞卢或菠萝包。
2. 只记得一个字也可以搜。例如输入「兽」，候选书名中会包含这个字。输入「异兽迷城」时，完整命中的作品排在前面。
3. 核对作者和来源，选中作品。书迹会尝试补齐封面、作者、连载状态、字数和简介。选择或新建标签，再点 **加入书架**。
4. 在书籍详情里更新进度、记录评价。长按书架上的作品可以批量调整阅读状态、置顶或删除。

部分站点会限制搜索，内置索引也只覆盖部分作品。如果没有找到，可以尝试作品详情链接或手动录入。番茄补查需要主动点击，届时会把书名和站点限定条件发送给必应。

## 日常使用

| 想做什么 | 从哪里进入 |
| --- | --- |
| 按平台找书，切换列表或封面网格 | 书架 |
| 查看想读、在读、养书、已读、搁置或弃书的作品 | 分类 → 阅读状态 |
| 回顾每月新增、平台分布、常读类型和评分 | 统计，或打开年度报告 |
| 管理来源顺序、标签、字号和外观 | 设置 |
| 换机或留存书架副本 | 设置 → 本地导入与导出 |

已成功保存到本地的封面可离线显示。清除应用数据或卸载前，请先备份书架。建议使用 JSON 迁移数据，CSV 适合表格查看。

## 安装与更新

**[下载书迹 2.0.10 正式版 APK](https://github.com/wotaoyansudu/NovelVault/releases/download/v2.0.10/NovelVault-2.0.10-release.apk)** · [SHA-256 校验文件](https://github.com/wotaoyansudu/NovelVault/releases/download/v2.0.10/NovelVault-2.0.10-release.apk.sha256) · [发布说明](https://github.com/wotaoyansudu/NovelVault/releases/tag/v2.0.10)

升级前建议导出 JSON 备份，再下载 APK 覆盖安装，无需卸载旧版。

**设置 → 检查更新** 默认留空，仅用于获取 APK。检查更新前请填写可信的公开发布仓库，点击检查后会保存该地址。发现新版后，按提示下载并确认安装。应用会核对包名、签名和版本号。首次安装可能需要在 Android 设置中允许书迹安装应用。

## 数据与隐私

- 书架保存在设备上。书迹只获取公开书籍信息，不提供小说正文阅读或下载。
- 2.0.10 起移除 GitHub 书架备份与恢复，升级时清理设备上旧备份功能的配置和密钥。已经上传的远端文件和 GitHub 令牌仍由你管理。如令牌仅用于旧版备份，可在 GitHub 中撤销。
- 在 **设置 → 本地导入与导出** 选择「导出 JSON」并保存到设备。恢复时选择「导入 JSON」，预览后选择跳过重复、覆盖同书或全部新建。旧备份可从自己的仓库下载原始 `novelvault/bookshelf.json` 后导入。
- JSON 保留封面网址，未包含封面图片。导出文件含个人阅读记录，请妥善保管。CSV 仅供查看。
- 书籍信息和封面归原作者及相关权利人所有。请遵守各平台的使用规则。

[查看更新记录](CHANGELOG.md)

## 从源码构建

准备 JDK 17、Android SDK 36，使用项目自带的 Gradle Wrapper。将 Android SDK 路径写入本机的 `local.properties`，或配置 `ANDROID_HOME`。

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
```

调试版包名为 `com.deepseek.novelvault.debug`，与正式版数据隔离。请将签名密钥、口令和个人备份保存在版本库之外。正式版包名为 `com.deepseek.novelvault`，覆盖安装需要相同签名且版本代码递增。

项目随附华文楷体、微软雅黑和 Georgia 的五个字体文件，位于 `app/src/main/res/font/`。字体权利归各自权利人所有。

正式构建需在项目根目录自行创建 `keystore.properties`，配置 `storeFile`、`storePassword`、`keyAlias` 与 `keyPassword`，然后运行 `assembleRelease`。自行签名的版本无法覆盖不同签名的发行版。

[发布流程与书名索引维护](docs/书迹更新与书名索引.md)
