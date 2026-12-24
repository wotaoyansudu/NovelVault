package com.deepseek.novelvault.ui.nav

/** 二级页路由（不占底栏）。来源页由书架「按来源浏览」入口进入（入口在 M2/t3 实现）。 */
object SecondaryDestinations {
    const val BACKUP = "settings/backup"
    const val GITHUB = "settings/github"
    const val ANNUAL = "stats/annual"
    const val SOURCE: String = "source"

    /** 添加页（M4/t8）：二级页，从书架 FAB 进入，保存后回书架。 */
    const val ADD: String = "add"

    /** M6.9 管理页：从设置页入口进入（t21），返回设置。 */
    const val MANAGE_SOURCES: String = "manage/sources"

    const val MANAGE_TAGS: String = "manage/tags"

    /** 详情/编辑路由的参数名（NavType.LongType）。 */
    const val NOVEL_ID_ARG: String = "novelId"

    const val DETAIL_ROUTE: String = "detail/{novelId}"

    const val EDIT_ROUTE: String = "edit/{novelId}"

    fun detail(novelId: Long): String = "detail/" + novelId

    fun edit(novelId: Long): String = "edit/" + novelId
}
