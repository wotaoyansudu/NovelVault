package com.deepseek.novelvault.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.R
import com.deepseek.novelvault.core.text.Formatters
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 五星评分图（design/paper-study-spec.md §4.3）。
 *
 * - 有评分：5 颗 12dp 星（实心 star 色）+ 调用方展示 type.number 数字；
 * - 未评分：**一颗都不画**（调用方不调用本组件）；
 * - 0.0：画 5 颗空星（outline 描边）+ 数字 0.0，与「未评分」区分。
 *
 * 空星用 Canvas 画五角星描边，不依赖 material-icons-extended（离线缓存里没有）。
 */
@Composable
fun StarRating(
    rating: Double?,
    modifier: Modifier = Modifier,
    starSize: Dp = 12.dp,
) {
    val stars = Formatters.starRating(rating)
    val colors = LocalNovelColors.current
    val description = if (rating == null) {
        stringResource(R.string.shelf_star_unrated_description)
    } else {
        stringResource(
            R.string.shelf_star_rating_description,
            String.format(Locale.ROOT, "%.1f", rating),
        )
    }

    Row(
        modifier = modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        repeat(5) { index ->
            val filled = index < stars.fullStars
            val half = stars.hasHalfStar && index == stars.fullStars
            Box(modifier = Modifier.size(starSize)) {
                StarGlyph(color = colors.star.copy(alpha = .68f), fill = false)
                if (filled) {
                    StarGlyph(color = colors.star, fill = true)
                }
                if (half) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                clipRect(right = size.width / 2f) {
                                    this@drawWithContent.drawContent()
                                }
                            },
                    ) {
                        StarGlyph(color = colors.star, fill = true)
                    }
                }
            }
        }
    }
}

/** 五角星：外接半径取 1/2 边长，内接 0.42；空星描边 1/12。 */
@Composable
private fun StarGlyph(color: Color, fill: Boolean) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val outer = size.minDimension / 2f
        val inner = outer * 0.42f
        val path = Path()
        repeat(10) { index ->
            val radius = if (index % 2 == 0) outer else inner
            val angle = -PI / 2 + index * PI / 5
            val x = center.x + (radius * cos(angle)).toFloat()
            val y = center.y + (radius * sin(angle)).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        if (fill) {
            drawPath(path, color)
        } else {
            drawPath(path, color, style = Stroke(width = size.minDimension / 12f))
        }
    }
}