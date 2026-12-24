package com.deepseek.novelvault.ui.components

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.deepseek.novelvault.R
import com.deepseek.novelvault.data.cover.CoverFileNames
import com.deepseek.novelvault.data.cover.CoverImageSource
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalRadius
import java.io.File

/**
 * 小说封面（design/paper-study-spec.md §4.4、docs/01 R-11）。
 *
 * 优先级：本地封面文件 → 外链 coverUrl → 纸色占位（surfaceVariant 底 + 1dp outline + 衬线首字）。
 * 占位始终垫在底层，因此加载中、加载失败、无封面三种情况都不会出现空白块。
 * 不再使用渐变：纸感靠底色与描边区分。
 */
@Composable
fun NovelCover(
    title: String,
    coverFile: String?,
    coverUrl: String?,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(3.dp, 6.dp, 6.dp, 3.dp)
    val description = stringResource(R.string.shelf_cover_content_description, title)

    val model: Any? = remember(coverFile, coverUrl, context) {
        val local = coverFile?.takeIf(CoverFileNames::isValidFileName)?.let { File(context.filesDir, "covers/$it") }
        CoverImageSource.resolve(local, coverUrl)
    }

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .shadow(3.dp, shape)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF374D48), Color(0xFF233331))))
            .drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(
                    0f to Color(0x22000000), .03f to Color.Transparent, .05f to Color(0x33FFFFFF),
                    .07f to Color.Transparent, 1f to Color.Transparent,
                ))
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title.firstOrNull()?.toString().orEmpty(),
            color = Color(0xFFF5DCAC),
            fontFamily = com.deepseek.novelvault.ui.theme.PaperFonts.heading,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}
