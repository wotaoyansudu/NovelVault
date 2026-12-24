package com.deepseek.novelvault

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepseek.novelvault.ui.NovelVaultRoot
import com.deepseek.novelvault.ui.settings.SettingsStore
import com.deepseek.novelvault.ui.settings.ThemeMode
import com.deepseek.novelvault.ui.theme.NovelVaultTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** 单 Activity + Compose（docs/02 §1、§6）。 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsStore: SettingsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 纸书房是自绘背景：让内容延伸到系统栏下方，图标亮暗完全由主题决定
        // （enableEdgeToEdge 的 SystemBarStyle.auto 只看系统深色，会和设置里的强制主题打架）。
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // 手势导航条不要系统自动加对比度遮罩，纸色底上会显出一条灰带。
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            // 主题/字号/动态取色由设置页写入 SettingsStore，进程内即时生效并在重启后保持。
            val settings by settingsStore.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val view = LocalView.current
            SideEffect {
                // 浅色纸 → 深色图标；灯下旧书 → 浅色图标。主题切换/系统深浅变化都会重跑。
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
            NovelVaultTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
                fontScale = settings.fontScale.scale,
            ) {
                NovelVaultRoot()
            }
        }
    }
}