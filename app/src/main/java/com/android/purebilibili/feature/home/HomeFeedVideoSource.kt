package com.android.purebilibili.feature.home

import com.android.purebilibili.data.model.response.MobileFeedConfig
import com.android.purebilibili.data.model.response.VideoItem
import com.android.purebilibili.data.repository.HomeFeedRefreshTrigger
import com.android.purebilibili.data.repository.HomeFeedSource
import com.android.purebilibili.data.repository.HomeFeedSourceCursors
import com.android.purebilibili.data.repository.HomeStartupFeedKey
import com.android.purebilibili.data.repository.VideoRepository
import com.android.purebilibili.plugin.sdk.FeedKind

internal data class HomeFeedVideoResponse(
    val videos: List<VideoItem>,
    val notice: String? = null,
    val startupFeedKey: HomeStartupFeedKey? = null,
    val succeededSources: Set<HomeFeedSource> = emptySet(),
    val nextSourceCursors: Map<HomeFeedSource, Long> = emptyMap(),
    val serverConfig: MobileFeedConfig? = null,
)

/** 仅选择视频信息流接口，不持有页面状态、请求协程或账号缓存。 */
internal suspend fun loadHomeFeedVideos(
    category: HomeCategory,
    popularSubCategory: PopularSubCategory,
    pageToFetch: Int,
    recommendRequestIndex: Int,
    recommendSourceCursors: HomeFeedSourceCursors = HomeFeedSourceCursors(),
    columns: Int = com.android.purebilibili.data.repository.DEFAULT_HOME_FEED_COLUMNS,
    refreshCount: Int = com.android.purebilibili.core.store.DEFAULT_HOME_REFRESH_COUNT,
    isLoadMore: Boolean,
    isManualRefresh: Boolean,
    refreshTrigger: HomeFeedRefreshTrigger = if (isManualRefresh) {
        HomeFeedRefreshTrigger.PULL_DOWN
    } else {
        HomeFeedRefreshTrigger.INITIAL
    },
): Result<HomeFeedVideoResponse> {
    if (category == HomeCategory.RECOMMEND) {
        val isInitialLoad = !isLoadMore && !isManualRefresh &&
            refreshTrigger == HomeFeedRefreshTrigger.INITIAL
        return VideoRepository.getHomeFeed(
            idx = recommendRequestIndex,
            refreshCount = com.android.purebilibili.core.store.normalizeHomeRefreshCount(refreshCount),
            columns = columns,
            flush = resolveHomeFeedFlush(isLoadMore, isManualRefresh, refreshTrigger),
            hdFeedIndex = (pageToFetch - 1).coerceAtLeast(0).toLong(),
            sourceCursors = if (isInitialLoad) HomeFeedSourceCursors() else recommendSourceCursors,
            allowPreload = isInitialLoad,
        ).map {
            HomeFeedVideoResponse(
                videos = it.videos,
                notice = it.notice,
                startupFeedKey = it.startupFeedKey,
                succeededSources = it.succeededSources,
                nextSourceCursors = it.nextSourceCursors,
                serverConfig = it.serverConfig,
            )
        }
    }
    val videos = if (category == HomeCategory.POPULAR) {
        when (popularSubCategory) {
            PopularSubCategory.COMPREHENSIVE -> VideoRepository.getPopularVideos(pageToFetch)
            PopularSubCategory.RANKING -> VideoRepository.getRankingVideos(rid = 0, type = "all")
            PopularSubCategory.WEEKLY -> VideoRepository.getWeeklyMustWatchVideos()
            PopularSubCategory.PRECIOUS -> VideoRepository.getPreciousVideos()
        }
    } else if (category.tid > 0) {
        VideoRepository.getRegionVideos(tid = category.tid, page = pageToFetch)
    } else {
        Result.failure(Exception("Unknown category"))
    }
    return videos.map { HomeFeedVideoResponse(it) }
}

internal fun resolveRecommendFeedRequestIndex(
    isLoadMore: Boolean,
    isManualRefresh: Boolean,
    currentRefreshIndex: Int
): Int {
    return if (isLoadMore || isManualRefresh) {
        currentRefreshIndex + 1
    } else {
        0
    }
}

/**
 * 首页分类 → 插件信息流来源(供 FeedPlugin 按来源区分过滤行为)。
 */
internal fun HomeCategory.toFeedKind(popularSubCategory: PopularSubCategory? = null): FeedKind {
    return when (this) {
        HomeCategory.RECOMMEND -> FeedKind.HOME_RECOMMEND
        HomeCategory.POPULAR -> when (popularSubCategory) {
            PopularSubCategory.RANKING -> FeedKind.HOME_RANK
            else -> FeedKind.HOME_POPULAR
        }
        else -> FeedKind.HOME_REGION
    }
}

internal fun shouldAdvanceRecommendFeedRequestIndex(
    category: HomeCategory,
    isLoadMore: Boolean,
    isManualRefresh: Boolean,
    validVideoCount: Int
): Boolean {
    return category == HomeCategory.RECOMMEND &&
        (isLoadMore || isManualRefresh) &&
        validVideoCount > 0
}

/** 对齐官方 PegasusFlush：区分首次冷启、下拉刷新、Tab 点击、分割条刷新、后台热回、切样式、切号与上滑分页。 */
internal fun resolveHomeFeedFlush(
    isLoadMore: Boolean,
    isManualRefresh: Boolean,
    refreshTrigger: HomeFeedRefreshTrigger = if (isManualRefresh) {
        HomeFeedRefreshTrigger.PULL_DOWN
    } else {
        HomeFeedRefreshTrigger.INITIAL
    },
): Int = when {
    isLoadMore -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_PULL_UP
    isManualRefresh -> when (refreshTrigger) {
        HomeFeedRefreshTrigger.PULL_DOWN -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_PULL_DOWN
        HomeFeedRefreshTrigger.TAB_CLICK -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_TAB_CLICK
        HomeFeedRefreshTrigger.TOP_REFRESH_BUTTON -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_TOP_REFRESH_BUTTON
        HomeFeedRefreshTrigger.AUTO_BACKGROUND -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_AUTO_BACKGROUND
        HomeFeedRefreshTrigger.SWITCH_STYLE -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_SWITCH_STYLE
        HomeFeedRefreshTrigger.LOGIN_CHANGE -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_LOGIN_CHANGE
        HomeFeedRefreshTrigger.INITIAL -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_PULL_DOWN
    }
    refreshTrigger == HomeFeedRefreshTrigger.SWITCH_STYLE -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_SWITCH_STYLE
    refreshTrigger == HomeFeedRefreshTrigger.LOGIN_CHANGE -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_LOGIN_CHANGE
    else -> com.android.purebilibili.data.repository.HOME_FEED_FLUSH_NORMAL
}

internal fun resolveHomeFeedPageSize(columns: Int): Int {
    return (columns * 3 + 2).coerceIn(10, 30)
}
