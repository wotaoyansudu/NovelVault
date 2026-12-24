package com.deepseek.novelvault.ui.shelf

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.data.db.SourceEntity
import com.deepseek.novelvault.data.db.TagEntity
import com.deepseek.novelvault.data.db.TagWithCount
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.data.repo.NovelFilter
import com.deepseek.novelvault.data.repo.NovelSortKey
import com.deepseek.novelvault.ui.theme.NovelVaultTheme

/**
 * 书架浅色 / 深色 / 字号大档的自测入口（docs/03 §14：字号 1.3 倍不破版）。
 *
 * 这些预览不依赖 Hilt 或数据库，只喂静态数据，方便在设计器里直接检查：
 * - 长书名是否 1 行省略且不挤压状态徽标；
 * - 大字号下 88dp 最小高度是否自动撑开、文字不重叠；
 * - 深色模式下星图、徽标、封面占位的对比度。
 */
@Preview(name = "书架列表-浅色", showBackground = true, widthDp = 360, heightDp = 720)
@Composable
private fun ShelfListLightPreview() {
    NovelVaultTheme(darkTheme = false, dynamicColor = false) {
        ShelfListPreviewContent()
    }
}

@Preview(
    name = "书架列表-深色",
    showBackground = true,
    widthDp = 360,
    heightDp = 720,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ShelfListDarkPreview() {
    NovelVaultTheme(darkTheme = true, dynamicColor = false) {
        ShelfListPreviewContent()
    }
}

@Preview(name = "书架列表-大字号", showBackground = true, widthDp = 360, heightDp = 720, fontScale = 1.3f)
@Composable
private fun ShelfListLargeFontPreview() {
    NovelVaultTheme(darkTheme = false, dynamicColor = false, fontScale = 1.15f) {
        ShelfListPreviewContent()
    }
}

@Preview(name = "筛选 chip-深色", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ShelfChipsPreview() {
    NovelVaultTheme(darkTheme = true, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            ShelfFilterChips(
                filter = NovelFilter(
                    sourceIds = setOf(2L),
                    status = NovelStatus.SERIALIZING,
                    ratingMin = 8.0,
                    tagIds = setOf(1L),
                ),
                sources = sampleSources,
                tags = sampleTags,
                sort = NovelSortKey.CREATED_DESC,
                onSourceClick = {},
                onSourceLongClick = {},
                onStatusSelected = {},
                onTagClick = {},
                onTagLongClick = {},
                onSortSelected = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(name = "首启引导", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun ShelfWelcomePreview() {
    NovelVaultTheme(darkTheme = false, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            ShelfWelcomeState(onAddFirstBook = {})
        }
    }
}

@Preview(name = "空态", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun ShelfEmptyPreview() {
    NovelVaultTheme(darkTheme = false, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            ShelfEmptyState(onAddManually = {})
        }
    }
}

@Preview(name = "无结果态", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun ShelfNoResultsPreview() {
    NovelVaultTheme(darkTheme = false, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            ShelfNoResultsState(keyword = "宗门", onClearConditions = {})
        }
    }
}

@Composable
private fun ShelfListPreviewContent() {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ShelfListItem(
                row = sampleRows[0],
                keyword = "宗门",
                selectionMode = false,
                selected = false,
                onClick = {},
                onLongClick = {},
            )
            ShelfListItem(
                row = sampleRows[1],
                keyword = "宗门",
                selectionMode = true,
                selected = true,
                onClick = {},
                onLongClick = {},
            )
            ShelfListItem(
                row = sampleRows[2],
                keyword = null,
                selectionMode = false,
                selected = false,
                onClick = {},
                onLongClick = {},
            )
            ShelfListItem(
                row = sampleRows[3],
                keyword = "宗门",
                selectionMode = false,
                selected = false,
                onClick = {},
                onLongClick = {},
            )
        }
    }
}

private val sampleSources = listOf(
    SourceEntity(id = 1, name = "起点中文网", siteKey = "qidian", sortOrder = 10, builtIn = true),
    SourceEntity(id = 2, name = "番茄小说", siteKey = "fanqie", sortOrder = 20, builtIn = true),
    SourceEntity(id = 3, name = "刺猬猫", siteKey = "ciweimao", sortOrder = 30, builtIn = true),
    SourceEntity(id = 4, name = "其它（手动录入）", siteKey = null, sortOrder = 999, builtIn = true),
)

private val sampleTags = listOf(
    TagWithCount(TagEntity(id = 1, name = "仙侠", createdAt = 0L), useCount = 42),
    TagWithCount(TagEntity(id = 2, name = "宗门流", createdAt = 0L), useCount = 17),
    TagWithCount(TagEntity(id = 3, name = "系统流", createdAt = 0L), useCount = 8),
)

private val sampleRows = listOf(
    ShelfRow(
        id = 1,
        title = "高手下山，我有九个无敌师父！",
        author = "小殇殇",
        sourceName = "番茄小说",
        status = NovelStatus.SERIALIZING,
        rating = 8.5,
        wordCount = 12_345_000,
        coverFile = null,
        coverUrl = null,
        intro = "七年前，家族被灭，楚风带着宗门传承下山，一路横扫都市。",
        review = "前期爽点密集，后期略水，结尾仓促。",
        createdAt = 0L,
        finishedAt = null,
    ),
    ShelfRow(
        id = 2,
        title = "惊鸿",
        author = "某某某",
        sourceName = "起点中文网",
        status = NovelStatus.COMPLETED,
        rating = 7.0,
        wordCount = 3_201_000,
        coverFile = null,
        coverUrl = null,
        intro = "一个关于错过的故事。",
        review = null,
        createdAt = 0L,
        finishedAt = 0L,
    ),
    ShelfRow(
        id = 3,
        title = "斗罗大陆",
        author = null,
        sourceName = "其它（手动录入）",
        status = NovelStatus.UNKNOWN,
        rating = null,
        wordCount = null,
        coverFile = null,
        coverUrl = null,
        intro = null,
        review = null,
        createdAt = 0L,
        finishedAt = null,
    ),
    ShelfRow(
        id = 4,
        title = "一个特别特别长的书名用来验证单行省略是否会挤压右侧状态徽标",
        author = "某位作者名字也很长很长",
        sourceName = "刺猬猫",
        status = NovelStatus.COMPLETED,
        rating = 9.5,
        wordCount = 54_000,
        coverFile = null,
        coverUrl = null,
        intro = "这本没有宗门。",
        review = "评价里提到了宗门二字，应该直接命中并显示摘要。",
        createdAt = 0L,
        finishedAt = null,
    ),
)