package com.deepseek.novelvault.ui.shelf

import com.deepseek.novelvault.ui.components.paperBrandStyle
import com.deepseek.novelvault.ui.components.paperInset
import com.deepseek.novelvault.ui.components.paperProseStyle
import com.deepseek.novelvault.ui.detail.PaperPrimaryButton
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.StringRes
import com.deepseek.novelvault.R
import com.deepseek.novelvault.ui.components.paperCaptionStyle
import com.deepseek.novelvault.ui.components.paperMetaStyle
import com.deepseek.novelvault.ui.components.paperTitleStyle
import com.deepseek.novelvault.ui.theme.LocalNovelColors
import com.deepseek.novelvault.ui.theme.LocalRadius
import com.deepseek.novelvault.ui.theme.LocalSpacing

/** 书架空态：纸感描边按钮 + 衬线标题，文案给下一步动作（spec §5.1 / docs §15）。 */
@Composable
fun ShelfEmptyState(
    onAddManually: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalSpacing.current
    val colors = LocalNovelColors.current
    val radius = LocalRadius.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.List,
            contentDescription = stringResource(R.string.shelf_illustration_content_description),
            tint = colors.outline,
            modifier = Modifier.size(56.dp),
        )
        Spacer(modifier = Modifier.height(spacing.l))
        Text(
            text = stringResource(R.string.shelf_empty_title),
            // 空态标题 18sp Serif（F7）。
            style = paperTitleStyle().copy(fontSize = 18.sp, lineHeight = 24.sp),
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(spacing.s))
        Text(
            text = stringResource(R.string.shelf_empty_subtitle),
            // 副标题 12sp（F7）。
            style = paperMetaStyle(),
            // F3：空态副标题用 textSecondary，保证 12sp 下可读。
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(spacing.xl))
        OutlinedButton(
            onClick = onAddManually,
            shape = RoundedCornerShape(radius.m),
            border = BorderStroke(1.dp, colors.textPrimary),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(
                text = stringResource(R.string.shelf_empty_action),
                style = paperMetaStyle(),
                color = colors.textPrimary,
            )
        }
    }
}

/** 搜索/筛选无结果：区分「关键词」与「纯筛选」，都提供清除入口。 */
@Composable
fun ShelfNoResultsState(
    keyword: String?,
    onClearConditions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalSpacing.current
    val colors = LocalNovelColors.current
    val radius = LocalRadius.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = colors.outline,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(spacing.l))
        Text(
            text = if (keyword.isNullOrBlank()) {
                stringResource(R.string.shelf_search_no_result_title_filter)
            } else {
                stringResource(R.string.shelf_search_no_result_title, keyword)
            },
            style = paperTitleStyle().copy(fontSize = 18.sp, lineHeight = 24.sp),
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(spacing.s))
        Text(
            text = stringResource(R.string.shelf_search_no_result_hint),
            style = paperMetaStyle(),
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(spacing.xl))
        OutlinedButton(
            onClick = onClearConditions,
            shape = RoundedCornerShape(radius.m),
            border = BorderStroke(1.dp, colors.accent),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(
                text = stringResource(R.string.shelf_clear_conditions),
                style = paperMetaStyle(),
                color = colors.accent,
            )
        }
    }
}

/** 初次使用时沿用预览的山景卡片与正文层级。 */
@Composable
fun ShelfWelcomeState(
    onAddFirstBook: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalNovelColors.current
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = paperInset(), vertical = 15.dp)) {
        Landscape {
            Column(Modifier.fillMaxWidth().padding(vertical = 80.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.shelf_welcome_title), style = paperBrandStyle(), color = colors.textPrimary)
                Text(stringResource(R.string.shelf_welcome_line_one), Modifier.padding(top = 5.dp),
                    style = paperMetaStyle(), color = colors.textSecondary)
            }
        }
        com.deepseek.novelvault.ui.detail.DetailSectionHeader("从第一本书开始")
        Text(stringResource(R.string.shelf_welcome_line_two), style = paperProseStyle(), color = colors.textPrimary)
        Text(stringResource(R.string.shelf_welcome_line_three), style = paperProseStyle(), color = colors.textPrimary)
        Spacer(Modifier.height(13.dp))
        PaperPrimaryButton(stringResource(R.string.shelf_welcome_action), onAddFirstBook, Modifier.fillMaxWidth())
    }
}
