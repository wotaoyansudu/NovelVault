package com.deepseek.novelvault.ui

import com.deepseek.novelvault.ui.components.InkIcon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.deepseek.novelvault.ui.components.paperCaptionStyle
import com.deepseek.novelvault.ui.nav.NovelVaultNavHost
import com.deepseek.novelvault.ui.nav.TopLevelDestination
import com.deepseek.novelvault.ui.theme.LocalNovelColors

/**
 * 全局框架（design/paper-study-spec.md §4.7 / docs/03 §2）：内容区 + 纸书房底栏。
 *
 * 底栏不用 M3 NavigationBar：规格要求 64dp、与页面同色、顶部 1dp 分隔、
 * 选中只改文字/图标颜色、**没有胶囊高亮**。
 */
@Composable
fun NovelVaultRoot(
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route.orEmpty()
    val isTopLevelRoute = TopLevelDestination.entries.any { it.route == currentRoute }

    fun select(destination: TopLevelDestination) {
        navController.navigate(destination.route) {
            // 两个 tab 平级：回栈只留一层，重复点不叠栈，切回来恢复滚动位置。
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = LocalNovelColors.current.bg,
        bottomBar = {
            if (isTopLevelRoute) {
                PaperBottomBar(currentRoute = currentRoute, onSelect = ::select, onAdd = { navController.navigate(com.deepseek.novelvault.ui.nav.SecondaryDestinations.ADD) })
            }
        },
    ) { innerPadding ->
        NovelVaultNavHost(
            navController = navController,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

/** 纸书房底栏：64dp 内容高 + 系统导航栏 inset，顶部 1dp outline 分隔。 */
@Composable
private fun PaperBottomBar(
    currentRoute: String,
    onAdd: () -> Unit,
    onSelect: (TopLevelDestination) -> Unit,
) {
    val colors = LocalNovelColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface),
    ) {
        HorizontalDivider(thickness = 1.dp, color = colors.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(70.dp).padding(bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TopLevelDestination.entries.forEach { destination ->
                if (destination == TopLevelDestination.Stats) {
                    androidx.compose.material3.Surface(
                        onClick = onAdd, shape = RoundedCornerShape(14.dp),
                        color = colors.accent, modifier = Modifier.size(44.dp), shadowElevation = 4.dp,
                    ) {
                        Icon(Icons.Filled.Add, stringResource(com.deepseek.novelvault.R.string.shelf_add_content_description), Modifier.padding(10.dp), tint = colors.bg)
                    }
                }
                val selected = currentRoute == destination.route
                val tint = if (selected) colors.accent else colors.textTertiary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(destination) }
                        .semantics { this.selected = selected },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    InkIcon(destination.icon, tint = tint)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(destination.labelRes),
                        style = paperCaptionStyle(),
                        color = tint,
                    )
                }
            }
        }
    }
}
