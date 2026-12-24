package com.deepseek.novelvault.ui.shelf

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.data.db.Reading
import com.deepseek.novelvault.ui.theme.LocalNovelColors

import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deepseek.novelvault.data.db.NovelEntity
import com.deepseek.novelvault.ui.components.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ceil

internal data class LibraryStats(
    val count: Int, val finished: Int, val words: Long, val months: List<Int>,
    val platforms: Map<Long, Int>, val ratings: List<Int>, val average: Double?,
)

internal fun libraryStats(books: List<NovelEntity>, annual: Boolean, year: Int, zone: ZoneId): LibraryStats {
    fun Long.date() = Instant.ofEpochMilli(this).atZone(zone)
    val added = books.filter { it.createdAt.date().year == year }
    val group = if (annual) added else books
    val finished = books.filter { it.finishedAt != null && (!annual || it.finishedAt.date().year == year) }
    val months = added.groupingBy { it.createdAt.date().monthValue }.eachCount()
    val rated = group.mapNotNull { it.rating }
    return LibraryStats(group.size, finished.size, finished.sumOf { it.wordCount?.toLong() ?: 0L },
        (1..12).map { months[it] ?: 0 }, group.groupingBy { it.sourceId }.eachCount(),
        (5 downTo 1).map { n -> rated.count { ceil(it / 2).toInt().coerceAtLeast(1) == n } },
        rated.takeIf { it.isNotEmpty() }?.average())
}

internal fun frequentTypes(counts: Map<String, Int>) = counts.entries
    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
    .map { it.key to it.value }

@Composable
internal fun LibraryOverview(vm: ShelfViewModel, statistics: Boolean,
    annual: Boolean = false, onAnnual: () -> Unit = {},
    onBrowse: () -> Unit = {}, onManage: (Boolean) -> Unit = {}) {
    val books by vm.library.collectAsStateWithLifecycle()
    val state by vm.uiState.collectAsStateWithLifecycle()

    var category by rememberSaveable { mutableIntStateOf(0) }
    val c = LocalNovelColors.current
    val scroll = rememberScrollState()

    LaunchedEffect(annual, category) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize()) {
        if (annual) PaperHeader("年度报告", onAnnual)
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = paperInset())
            .padding(bottom = 20.dp)) content@{
            if (!annual) {
                Row(Modifier.height(70.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (statistics) "统计" else "分类", Modifier.weight(1f), style = paperBrandStyle())
                    if (statistics || category != 1) {
                        Text(if (statistics) "年度报告 →" else "管理",
                            modifier = Modifier.clickable {
                                if (statistics) onAnnual() else onManage(category == 2)
                            }.padding(vertical = 12.dp),
                            color = c.accent, style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.width(10.dp))
                    ThemeToggle()
                }
            } else Spacer(Modifier.height(14.dp))
            if (!statistics) {
                val categories = listOf("来源", "阅读状态", "标签")
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).background(c.surfaceVariant, RoundedCornerShape(9.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    categories.forEachIndexed { i, t ->
                        val selected = category == i
                        Text(t, Modifier.weight(1f)
                            .background(if (selected) c.surface else c.surfaceVariant, RoundedCornerShape(6.dp))
                            .clickable { category = i }.padding(vertical = 9.dp),
                            textAlign = TextAlign.Center, style = paperLabelStyle(),
                            color = if (selected) c.accent else c.textPrimary)
                    }
                }
                Section("按${categories[category]}浏览")
                val entries = remember(books, state.sources, state.tags, category) { when (category) {
                    0 -> state.sources.map { s -> Triple(s.name, books.count { it.sourceId == s.id }, s.id) }
                    1 -> Reading.labels.mapIndexed { i, name -> Triple(name, books.count { it.reading.state == i }, i.toLong()) }
                    else -> state.tags.map { Triple(it.tag.name, it.useCount, it.tag.id) }
                }
                }
                if (entries.isEmpty()) Text("编辑书籍时可添加标签", color = c.textSecondary)
                entries.forEach { (label, count, id) ->
                    Row(Modifier.fillMaxWidth().clickable {
                        vm.clearAllConditions()
                        when (category) {
                            0 -> vm.chooseSource(id)
                            1 -> vm.setReadingFilter(id.toInt())
                            else -> vm.toggleTag(id)
                        }
                        onBrowse()
                    }.heightIn(min = 53.dp), verticalAlignment = Alignment.CenterVertically) {
                        InkIcon(listOf(Ink.FOLDER, Ink.SHELF, Ink.TAG)[category], tint = c.star)
                        Spacer(Modifier.width(10.dp))
                        Text(if (category == 0) label.shortSourceLabel() else label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("$count 本", style = paperMetaStyle(), color = c.textSecondary)
                        Text("›", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleSmall, color = c.textSecondary)
                    }
                    HorizontalDivider(color = c.outline)
                }
                return@content
            }
            val year = LocalDate.now().year
            val stats = remember(books, annual, year) { libraryStats(books, annual, year, ZoneId.systemDefault()) }
            val types = if (annual) {
                val counts by produceState(emptyMap<String, Int>(), books, state.tags, year) {
                    val ids = books.filter {
                        Instant.ofEpochMilli(it.createdAt).atZone(ZoneId.systemDefault()).year == year
                    }.map { it.id }
                    value = vm.annualTagCounts(ids)
                }
                state.tags.associate { it.tag.name to (counts[it.tag.name] ?: 0) }
            } else state.tags.associate { it.tag.name to it.useCount }
            StatsPanel(stats, year, annual)
            Section("每月新增", "$year 年")
            MonthChart(stats.months)
            Section("平台分布")
            state.sources.forEach { source ->
                Bar(source.name.shortSourceLabel(), stats.platforms[source.id] ?: 0, stats.count)
            }
            Section("常读类型")
            TypeBadges(remember(types) { frequentTypes(types) })
            Section("评分分布", stats.average?.let { "平均 %.1f 分".format(it / 2.0) } ?: "暂无评分")
            val totalRated = stats.ratings.sum()
            stats.ratings.forEachIndexed { i, n -> Bar("${5-i} 星", n, totalRated) }
        }
    }
}

@Composable
private fun StatsPanel(stats: LibraryStats, year: Int, annual: Boolean) {
    val c = LocalNovelColors.current
    Landscape {
        Column(Modifier.padding(17.dp)) {
            Text(if (annual) "$year 年 · 阅读回顾" else "我的藏书", style = paperSectionStyle(), color = c.textPrimary)
            Row(Modifier.fillMaxWidth().padding(vertical = 15.dp), horizontalArrangement = Arrangement.SpaceAround) {
                listOf((if (annual) "本年新增" else "累计藏书") to stats.count.toString(),
                    "已读完" to stats.finished.toString(), "已读万字" to "%.1f".format(stats.words / 10000.0)
                ).forEach { (name, value) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(name, style = paperMetaStyle(), color = c.textSecondary)
                        Text(value, Modifier.padding(top = 5.dp), style = paperNumberStyle(), color = c.textPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(label: String, hint: String? = null) {
    com.deepseek.novelvault.ui.detail.DetailSectionHeader(label) {
        if (hint != null) Text(hint, style = paperMetaStyle(), color = LocalNovelColors.current.textSecondary)
    }
}

@Composable
private fun MonthChart(months: List<Int>) {
    val c = LocalNovelColors.current
    Row(Modifier.fillMaxWidth().padding(top = 7.dp).heightIn(min = 117.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.Bottom) {
        months.forEachIndexed { i, n ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (n > 0) Text(n.toString(), style = paperMetaStyle(), color = c.textSecondary, maxLines = 1)
                Spacer(Modifier.fillMaxWidth(.8f).height(minOf(76, 2 + n * 41).dp)
                    .background(c.accent.copy(alpha = if (n == 0) .16f else 1f), RoundedCornerShape(3.dp)))
                Text((i + 1).toString(), style = paperMetaStyle(), color = c.textSecondary, maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypeBadges(types: List<Pair<String, Int>>) {
    val c = LocalNovelColors.current
    if (types.isEmpty()) Text("暂无标签", style = paperMetaStyle(), color = c.textSecondary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        types.forEach { (name, n) ->
            Text("$name · $n", Modifier.background(c.tint, RoundedCornerShape(4.dp))
                .padding(horizontal = 7.dp, vertical = 3.dp), style = paperBadgeStyle(), color = c.accent)
        }
    }
}

@Composable
private fun Bar(title: String, count: Int, total: Int) {
    val c = LocalNovelColors.current
    val fraction = (count.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.width(62.dp), style = paperLabelStyle(), color = c.textPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.weight(1f).height(7.dp).progressSemantics(fraction).clip(CircleShape).background(c.outline)) {
            Spacer(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(c.star, CircleShape))
        }
        Text("$count 本", Modifier.width(44.dp), style = paperMetaStyle(), color = c.textSecondary)
    }
}
