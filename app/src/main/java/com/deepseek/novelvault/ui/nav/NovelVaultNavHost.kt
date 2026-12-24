package com.deepseek.novelvault.ui.nav

import com.deepseek.novelvault.ui.settings.SettingsSectionPage
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.deepseek.novelvault.ui.add.AddRoute
import com.deepseek.novelvault.ui.components.PaperMotion
import com.deepseek.novelvault.ui.detail.DetailScreen
import com.deepseek.novelvault.ui.detail.EditScreen
import com.deepseek.novelvault.ui.manage.SourceManageScreen
import com.deepseek.novelvault.ui.manage.TagManageScreen
import com.deepseek.novelvault.ui.settings.SettingsScreen
import com.deepseek.novelvault.ui.shelf.ShelfScreen
import com.deepseek.novelvault.ui.source.SourceBrowseScreen

/**
 * 路由表。
 *
 * 顶层只有 shelf / settings 两个 tab；source 是普通二级路由（不占底栏），
 * 由书架里的「按来源浏览」入口触发（入口归 M2/t3）。
 *
 * M3：detail/{novelId} → edit/{novelId}。编辑保存后 pop 回详情，详情观察 Room Flow
 * 立即刷新；列表同样由 Room Flow 自动更新。add 路由不在这里（M4/t8 负责）。
 */
@Composable
fun NovelVaultNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    // 动效（design/paper-study-spec.md §6 / docs/03 §1.4）：页面切换 240ms 淡入 + 8dp 位移，
    // 只此一组时长；pop 反向。Compose 的 tween 会按系统 MotionDurationScale 缩放，
    // 系统「减少动画」开启时时长归零，不需要第二套计时逻辑。
    val offsetPx = with(LocalDensity.current) {
        PaperMotion.PAGE_TRANSITION_OFFSET_DP.dp.roundToPx()
    }
    val fadeSpec = tween<Float>(durationMillis = PaperMotion.PAGE_TRANSITION_MILLIS)
    val slideSpec = tween<IntOffset>(durationMillis = PaperMotion.PAGE_TRANSITION_MILLIS)
    val library: com.deepseek.novelvault.ui.shelf.ShelfViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    NavHost(
        navController = navController,
        startDestination = TopLevelDestination.Shelf.route,
        modifier = modifier,
        enterTransition = { fadeIn(fadeSpec) + slideInVertically(slideSpec) { offsetPx } },
        exitTransition = { fadeOut(fadeSpec) + slideOutVertically(slideSpec) { -offsetPx } },
        popEnterTransition = { fadeIn(fadeSpec) + slideInVertically(slideSpec) { -offsetPx } },
        popExitTransition = { fadeOut(fadeSpec) + slideOutVertically(slideSpec) { offsetPx } },
    ) {
        composable(TopLevelDestination.Shelf.route) {
            ShelfScreen(
                viewModel = library,
                // 书架条目 → 详情（FR-EDIT-01）。
                onOpenNovel = { id -> navController.navigate(SecondaryDestinations.detail(id)) },
                // 纸书房 FAB「+」→ 添加页（M4/t8，FR-ADD-01）。
                onAddNovel = { navController.navigate(SecondaryDestinations.ADD) },
                // FR-BROWSE-06：书架顶栏「按来源浏览」→ source 二级页（不占底栏，可返回）。
                onBrowseSources = { navController.navigate(SecondaryDestinations.SOURCE) },
                // 纸书房溢出菜单「设置」：与底栏切 tab 同语义（单实例、保留状态）。
                onOpenSettings = {
                    navController.navigate(TopLevelDestination.Settings.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
        }
        composable(TopLevelDestination.Categories.route) {
            com.deepseek.novelvault.ui.shelf.LibraryOverview(library, false,
                onBrowse = { navController.popBackStack(TopLevelDestination.Shelf.route, false) },
                onManage = { tags -> navController.navigate(if (tags) SecondaryDestinations.MANAGE_TAGS else SecondaryDestinations.MANAGE_SOURCES) })
        }
        composable(TopLevelDestination.Stats.route) {
            com.deepseek.novelvault.ui.shelf.LibraryOverview(library, true,
                onAnnual = { navController.navigate(SecondaryDestinations.ANNUAL) })
        }
        composable(SecondaryDestinations.ANNUAL) {
            com.deepseek.novelvault.ui.shelf.LibraryOverview(library, true, annual = true,
                onAnnual = { navController.popBackStack() })
        }
        composable(SecondaryDestinations.BACKUP) {
            SettingsScreen(section = SettingsSectionPage.BACKUP, closeSection = { navController.popBackStack() },
                onGitHub = { navController.navigate(SecondaryDestinations.GITHUB) })
        }
        composable(SecondaryDestinations.GITHUB) {
            SettingsScreen(section = SettingsSectionPage.GITHUB, closeSection = { navController.popBackStack() })
        }
        composable(TopLevelDestination.Settings.route) {
            SettingsScreen(
                onBackup = { navController.navigate(SecondaryDestinations.BACKUP) },
                onGitHub = { navController.navigate(SecondaryDestinations.GITHUB) },
                // 内容组两个入口：真实跳转管理页（t21），返回键回设置。
                onOpenSources = { navController.navigate(SecondaryDestinations.MANAGE_SOURCES) },
                onOpenTags = { navController.navigate(SecondaryDestinations.MANAGE_TAGS) },
            )
        }
        composable(SecondaryDestinations.SOURCE) {
            SourceBrowseScreen(
                onBack = { navController.popBackStack() },
                // t17 裁定：来源页书籍视图点书进详情；返回时 source 路由仍在栈里，筛选状态保留。
                onOpenNovel = { id -> navController.navigate(SecondaryDestinations.detail(id)) },
                // M6.9：来源列表顶栏「管理」菜单（t21 设置页入口就绪前也有一条可达路径）。
                onManageSources = { navController.navigate(SecondaryDestinations.MANAGE_SOURCES) },
                onManageTags = { navController.navigate(SecondaryDestinations.MANAGE_TAGS) },
            )
        }
        // M6.9 来源管理/标签管理：设置页入口（t21）→ 二级页，返回设置。
        composable(SecondaryDestinations.MANAGE_SOURCES) {
            SourceManageScreen(onBack = { navController.popBackStack() })
        }
        composable(SecondaryDestinations.MANAGE_TAGS) {
            TagManageScreen(onBack = { navController.popBackStack() })
        }
        // M4/t8 添加页：选来源 → 搜索/粘贴链接 → 预填进 EditScreen 新建模式。
        // 保存成功回书架（Room Flow 自动刷新，新书按入库时间倒序在顶部）。
        composable(SecondaryDestinations.ADD) {
            AddRoute(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() },
                onOpenExisting = { existingId ->
                    navController.navigate(SecondaryDestinations.detail(existingId)) {
                        popUpTo(SecondaryDestinations.ADD) { inclusive = true }
                    }
                },
            )
        }
        composable(
            route = SecondaryDestinations.DETAIL_ROUTE,
            arguments = listOf(
                navArgument(SecondaryDestinations.NOVEL_ID_ARG) { type = NavType.LongType },
            ),
        ) { entry ->
            val novelId = entry.arguments?.getLong(SecondaryDestinations.NOVEL_ID_ARG) ?: return@composable
            DetailScreen(
                novelId = novelId,
                onBack = { navController.popBackStack() },
                onEdit = { id -> navController.navigate(SecondaryDestinations.edit(id)) },
                // 删除后回到书架（详情已不存在）。
                onDeleted = { navController.popBackStack() },
            )
        }
        composable(
            route = SecondaryDestinations.EDIT_ROUTE,
            arguments = listOf(
                navArgument(SecondaryDestinations.NOVEL_ID_ARG) { type = NavType.LongType },
            ),
        ) { entry ->
            val novelId = entry.arguments?.getLong(SecondaryDestinations.NOVEL_ID_ARG) ?: return@composable
            EditScreen(
                novelId = novelId,
                onBack = { navController.popBackStack() },
                // 保存后回到详情；详情观察 Room Flow 立即刷新。
                onSaved = { navController.popBackStack() },
                onOpenExisting = { existingId ->
                    navController.navigate(SecondaryDestinations.detail(existingId))
                },
            )
        }
    }
}
