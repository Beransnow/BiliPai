package com.android.purebilibili.feature.download

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import com.android.purebilibili.core.ui.components.appVerticalScroll as verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.android.purebilibili.R
import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.AppModalBottomSheet
import com.android.purebilibili.core.ui.AppShapes
import com.android.purebilibili.core.ui.AppSpacingTokens
import com.android.purebilibili.core.ui.AppSurfaceTokens
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.core.ui.components.AppButton
import com.android.purebilibili.core.ui.components.AppIcon
import com.android.purebilibili.core.ui.components.AppIconButton
import com.android.purebilibili.core.ui.components.AppOutlinedButton
import com.android.purebilibili.core.ui.components.AppSingleChoiceRow
import com.android.purebilibili.core.ui.components.AppSurface
import com.android.purebilibili.core.ui.components.AppText
import com.android.purebilibili.core.ui.rememberAppBackIcon
import kotlinx.coroutines.launch

internal fun requiresDownloadVipQuality(
    qualityId: Int,
    vipQualityIds: Set<Int> = emptySet(),
): Boolean = qualityId > 0 && (qualityId in vipQualityIds || qualityId == 100 || qualityId >= 112)

@Composable
internal fun DownloadVipBadge(modifier: Modifier = Modifier) {
    AppSurface(
        color = MaterialTheme.colorScheme.tertiary,
        shape = AppShapes.container(ContainerLevel.Tag),
        modifier = modifier,
    ) {
        AppText(
            text = stringResource(R.string.w9v_quality_requires_vip),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onTertiary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/**
 * 下载画质选择正文（可嵌入统一单弹窗流程，也可由 [DownloadQualityDialog] 独立承载）。
 */
@Composable
internal fun DownloadQualitySheetContent(
    title: String,
    qualityOptions: List<Pair<Int, String>>,
    currentQuality: Int,
    vipQualityIds: Set<Int>,
    onQualitySelected: (Int, DownloadOptions) -> Unit,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val preferences = rememberDownloadPreferenceState(qualityOptions, currentQuality) ?: return
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.82f).dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                AppIconButton(onClick = onBack) {
                    AppIcon(
                        imageVector = rememberAppBackIcon(),
                        contentDescription = stringResource(R.string.w13_cancel),
                    )
                }
            }
            AppText(
                text = stringResource(R.string.w13_dl_choose_quality),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = AppContentColors.primaryText(),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(AppSpacingTokens.Small))
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            AppText(
                text = title,
                color = AppContentColors.secondaryText(),
                maxLines = 2,
            )
            Spacer(modifier = Modifier.height(AppSpacingTokens.Large))
            DownloadPreferenceControls(preferences, Modifier.fillMaxWidth())

            Spacer(modifier = Modifier.height(AppSpacingTokens.Small))

            qualityOptions.forEach { (qualityId, qualityLabel) ->
                val isSelected = qualityId == preferences.selectedQuality

                AppSingleChoiceRow(
                    selected = isSelected,
                    onClick = {
                        preferences.selectedQuality = qualityId
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            text = qualityLabel,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = AppSurfaceTokens.onSurfaceContainerHigh(),
                        )
                        if (requiresDownloadVipQuality(qualityId, vipQualityIds)) {
                            Spacer(modifier = Modifier.width(AppSpacingTokens.Small))
                            DownloadVipBadge()
                        }
                    }
                }
                Spacer(modifier = Modifier.height(AppSpacingTokens.Small))
            }
        }
        Spacer(modifier = Modifier.height(AppSpacingTokens.Medium))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacingTokens.Small),
        ) {
            AppOutlinedButton(
                onClick = onBack ?: onDismiss,
                modifier = Modifier.weight(1f),
            ) {
                AppText(stringResource(R.string.w13_cancel))
            }
            AppButton(
                onClick = {
                    scope.launch { preferences.confirm(context, onQualitySelected) }
                },
                enabled = !preferences.saving && qualityOptions.any { it.first == preferences.selectedQuality },
                modifier = Modifier.weight(1f),
            ) {
                AppText(stringResource(R.string.w13_dl_add_to_queue))
            }
        }
    }
}

/**
 * 独立下载画质选择浮层（与批量下载/下载选项统一走 [AppModalBottomSheet] 样式）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadQualityDialog(
    title: String,
    qualityOptions: List<Pair<Int, String>>,  // (qualityId, qualityLabel)
    currentQuality: Int,
    onQualitySelected: (Int, DownloadOptions) -> Unit,
    onDismiss: () -> Unit,
    vipQualityIds: Set<Int>,
) {
    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        useWindowPredictiveBack = true,
    ) {
        DownloadQualitySheetContent(
            title = title,
            qualityOptions = qualityOptions,
            currentQuality = currentQuality,
            vipQualityIds = vipQualityIds,
            onQualitySelected = onQualitySelected,
            onDismiss = onDismiss,
        )
    }
}
