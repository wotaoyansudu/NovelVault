package com.deepseek.novelvault.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.model.NovelStatus
import com.deepseek.novelvault.ui.theme.LocalNovelColors

/**
 * 状态徽标三态纯映射（design/paper-study-spec.md §4.2；m2-logic-regression L1）。
 *
 * 关键契约：UNKNOWN 必须是「未知」的独立分支，绝不允许落到「完结」。
 * 组件只消费本函数，JVM 单测直接断言三态（不再依赖看截图）。
 */
enum class StatusBadgeStyle { SERIALIZING, COMPLETED, UNKNOWN }

data class StatusBadgeSpec(
    @StringRes val labelRes: Int,
    val style: StatusBadgeStyle,
)

fun statusBadgeSpec(status: NovelStatus): StatusBadgeSpec = when (status) {
    NovelStatus.SERIALIZING -> StatusBadgeSpec(R.string.shelf_status_serializing, StatusBadgeStyle.SERIALIZING)
    NovelStatus.COMPLETED -> StatusBadgeSpec(R.string.shelf_status_completed, StatusBadgeStyle.COMPLETED)
    NovelStatus.UNKNOWN -> StatusBadgeSpec(R.string.shelf_status_unknown, StatusBadgeStyle.UNKNOWN)
}

@Composable
fun StatusBadge(status: NovelStatus, modifier: Modifier = Modifier) {
    val spec = statusBadgeSpec(status)
    val colors = LocalNovelColors.current
    val shape = RoundedCornerShape(4.dp)
    val selected = spec.style != StatusBadgeStyle.UNKNOWN
    val background = if (selected) colors.tint else colors.surfaceVariant
    val contentColor = if (selected) colors.accent else colors.statusUnknownText
    Surface(
        modifier = modifier.heightIn(min = 22.dp),
        shape = shape,
        color = background,
        contentColor = contentColor,
    ) {
        Text(
            text = stringResource(spec.labelRes),
            style = paperBadgeStyle(),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}