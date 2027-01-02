package com.android.purebilibili.feature.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.purebilibili.core.theme.AppUiStyle

internal data class HomeTopSearchRowMetrics(
    val height: Dp,
    val tabsSpacing: Dp,
)

/** Resolve reserved search-row space from the same visibility rules used by HomeHeader. */
internal fun resolveHomeTopSearchRowMetrics(
    configuredHeight: Dp,
    configuredTabsSpacing: Dp,
    bottomBarSearchEnabled: Boolean,
    hideTopTabs: Boolean,
    keepTopSearch: Boolean = false,
): HomeTopSearchRowMetrics {
    // Hiding the search pill must not remove avatar/settings when there is no tab row
    // to host them. Both native and glass chrome reserve the same controls-only row.
    val searchLivesInTopChrome = !bottomBarSearchEnabled || keepTopSearch
    return if (searchLivesInTopChrome) {
        HomeTopSearchRowMetrics(configuredHeight, configuredTabsSpacing)
    } else if (hideTopTabs) {
        HomeTopSearchRowMetrics(configuredHeight, 0.dp)
    } else {
        HomeTopSearchRowMetrics(0.dp, 0.dp)
    }
}

/** 首页与顶栏共用实际搜索行的收起距离，隐藏分类或迁移到底栏后不预留不存在的间距。 */
internal fun resolveHomeTopSearchScrollDistance(
    searchBarHeight: Dp,
    searchToTabsSpacing: Dp,
    extraSpacing: Dp,
    hideTopTabs: Boolean,
): Dp = if (searchBarHeight > 0.dp) {
    searchBarHeight + (if (hideTopTabs) 0.dp else searchToTabsSpacing) + extraSpacing
} else {
    0.dp
}

/**
 * 首页顶栏可滚动收起的总距离。
 * 当顶部搜索栏已迁移到底栏（searchCollapseDistancePx == 0）但仍允许收起顶部标签时，
 * 使用标签行高度作为收起行程，确保「全部收起 / 仅收起标签 / 仅回顶显示」仍能驱动标签收起。
 */
internal fun resolveHomeHeaderAutoCollapseDistancePx(
    isAnyHeaderCollapseEnabled: Boolean,
    collapseTabsOnScroll: Boolean,
    searchCollapseDistancePx: Float,
    tabRowHeightPx: Float,
): Float = when {
    !isAnyHeaderCollapseEnabled -> 0f
    searchCollapseDistancePx > 0f -> searchCollapseDistancePx
    collapseTabsOnScroll && tabRowHeightPx > 0f -> tabRowHeightPx
    else -> 0f
}

/**
 * 顶 Tab 与首个内容的紧凑收紧量。
 *
 * 非玻璃 MD3 的顶部 Tab 槽位高度已按 `labelMode` 直接采用 `resolveMd3TopTabVisualSpec().rowHeight`
 * （仅文字/仅图标 32/36dp，图文 48/52dp），与可见下划线行一致，不再事后硬扣固定收紧量，
 * 避免图文模式下划线越界覆盖下方视频卡片。
 */
internal fun resolveHomeTabsToContentTighteningDp(
    @Suppress("UNUSED_PARAMETER") uiStyle: AppUiStyle,
    @Suppress("UNUSED_PARAMETER") liquidGlassEnabled: Boolean,
): Dp = 0.dp
