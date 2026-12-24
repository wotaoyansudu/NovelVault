package com.deepseek.novelvault.ui.nav

import androidx.annotation.StringRes
import com.deepseek.novelvault.R
import com.deepseek.novelvault.ui.components.Ink

enum class TopLevelDestination(val route: String, @StringRes val labelRes: Int, val icon: Ink) {
    Shelf("shelf", R.string.tab_shelf, Ink.SHELF),
    Categories("categories", R.string.tab_categories, Ink.GRID),
    Stats("stats", R.string.tab_statistics, Ink.STATS),
    Settings("settings", R.string.tab_settings, Ink.SETTINGS),
}
