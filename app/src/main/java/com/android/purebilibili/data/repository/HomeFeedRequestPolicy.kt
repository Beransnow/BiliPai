package com.android.purebilibili.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.android.purebilibili.R
import com.android.purebilibili.core.network.AppSignUtils
import com.android.purebilibili.core.network.NetworkModule
import com.android.purebilibili.core.network.policy.HD_SIGNED_HOME_FEED_MOBI_APP
import com.android.purebilibili.core.network.policy.PHONE_SIGNED_HOME_FEED_MOBI_APP
import com.android.purebilibili.core.store.HomeFeedCardStyle
import com.android.purebilibili.core.store.SettingsManager
import com.android.purebilibili.core.store.TokenManager
import com.android.purebilibili.core.util.localizedString
import com.android.purebilibili.data.model.response.MobileFeedConfig
import com.android.purebilibili.data.model.response.MobileFeedItem
import com.android.purebilibili.data.model.response.VideoItem
import com.android.purebilibili.feature.home.HomeFeedMergePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

internal enum class HomeFeedSource(private val defaultLabel: String) {
    WEB("网页端"),
    MOBILE("手机端"),
    DESKTOP("PC 端"),;
    val label: String
        get() = when (this) {
            WEB -> R.string.settings_feed_api_web
            MOBILE -> R.string.w14_phone_short
            DESKTOP -> R.string.settings_feed_api_desktop
            else -> null
        }?.let { localizedString(it, defaultLabel) } ?: defaultLabel
}

internal fun SettingsManager.FeedSource.toHomeFeedSource(): HomeFeedSource = when (this) {
    SettingsManager.FeedSource.WEB -> HomeFeedSource.WEB
    SettingsManager.FeedSource.MOBILE -> HomeFeedSource.MOBILE
    SettingsManager.FeedSource.DESKTOP -> HomeFeedSource.DESKTOP
}

internal fun List<SettingsManager.FeedSource>.toHomeFeedSources(): List<HomeFeedSource> =
    map { it.toHomeFeedSource() }.distinct().ifEmpty { listOf(HomeFeedSource.MOBILE) }

internal const val HOME_DESKTOP_FEED_DEFAULT_PAGE_SIZE = 30

internal const val DEFAULT_HOME_FEED_COLUMNS = 4

/** 服务端只接受 column 1~4，≥5 返回 -400；界面列数不受限。 */
internal const val MAX_HOME_FEED_REQUEST_COLUMNS = 4

/** 官方 PegasusWindowProfile：Normal(1, 2列) / Medium(2, 3列) / Large(3, 4列)。 */
internal fun resolveFeedWindowSizeType(columns: Int): Int = when {
    columns <= 2 -> 1
    columns == 3 -> 2
    else -> 3
}

/** 对齐官方 OpenEvent：冷启动首次发 "cold"，后台超时热回发 "hot"，常规请求发 ""。 */
internal enum class HomeFeedOpenEvent(val wireValue: String) {
    NORMAL(""),
    HOT("hot"),
    COLD("cold"),
}

/** 对齐官方 PegasusFlush 刷新触发语义。 */
enum class HomeFeedRefreshTrigger {
    INITIAL,
    PULL_DOWN,
    TAB_CLICK,
    TOP_REFRESH_BUTTON,
    AUTO_BACKGROUND,
    SWITCH_STYLE,
    LOGIN_CHANGE,
}

/** 首次进入 / 冷启动（官方 PegasusFlush.NORMAL）。 */
internal const val HOME_FEED_FLUSH_NORMAL = 0
/** 后台超时切回自动刷新（官方 PegasusFlush.AUTO_BACK_FROM_BACKGROUND）。 */
internal const val HOME_FEED_FLUSH_AUTO_BACKGROUND = 1
/** 切换单双列 / 封面样式（官方 PegasusFlush.SWITCH_STYLE）。 */
internal const val HOME_FEED_FLUSH_SWITCH_STYLE = 2
/** 点击底栏 / 顶栏 Tab 刷新（官方 PegasusFlush.TAB_CLICK）。 */
internal const val HOME_FEED_FLUSH_TAB_CLICK = 5
/** 下拉刷新（官方 PegasusFlush.PULL_DOWN）。 */
internal const val HOME_FEED_FLUSH_PULL_DOWN = 6
/** 点击「上次看到这里，点击刷新」分割条（官方 PegasusFlush.TOP_REFRESH_BUTTON_CLICK）。 */
internal const val HOME_FEED_FLUSH_TOP_REFRESH_BUTTON = 7
/** 上滑加载更多（官方 PegasusFlush.PULL_UP）。 */
internal const val HOME_FEED_FLUSH_PULL_UP = 8
/** 账号登录 / 切换刷新（官方 PegasusFlush.LOGIN_CHANGE）。 */
internal const val HOME_FEED_FLUSH_LOGIN_CHANGE = 21

/** 默认冷启动 / 首次进入场景。 */
internal const val HOME_FEED_FLUSH_DEFAULT = HOME_FEED_FLUSH_NORMAL

internal data class HomeFeedSourceCursors(
    val cursors: Map<HomeFeedSource, Long> = emptyMap(),
) {
    fun indexFor(source: HomeFeedSource): Long = (cursors[source] ?: 0L).coerceAtLeast(0L)

    fun pageIndexFor(source: HomeFeedSource): Int =
        indexFor(source).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    fun advance(
        succeededSources: Set<HomeFeedSource>,
        nextCursors: Map<HomeFeedSource, Long> = emptyMap(),
    ): HomeFeedSourceCursors {
        if (succeededSources.isEmpty()) return this
        val updated = cursors.toMutableMap()
        succeededSources.forEach { source ->
            // 手机端使用官方 Long idx 顶部游标，其它来源按页码递增。
            updated[source] = nextCursors[source]?.takeIf { it > 0L } ?: (indexFor(source) + 1L)
        }
        return HomeFeedSourceCursors(updated)
    }

    fun toStorageMap(): Map<String, Long> = cursors.mapKeys { it.key.name }

    companion object {
        fun fromStorageMap(raw: Map<String, Long>): HomeFeedSourceCursors {
            if (raw.isEmpty()) return HomeFeedSourceCursors()
            val mapped = buildMap {
                raw.forEach { (key, value) ->
                    HomeFeedSource.entries.firstOrNull { it.name == key }?.let { source ->
                        put(source, value.coerceAtLeast(0L))
                    }
                }
            }
            return HomeFeedSourceCursors(mapped)
        }
    }
}

internal data class HomeFeedSessionSignals(
    val loginEvent: Int = 0,
    val openEvent: String = HomeFeedOpenEvent.NORMAL.wireValue,
    val bannerHash: String = "",
)

/**
 * 按账号会话隔离的官方推荐流一次性状态机（对齐官方 ha22）：
 * - 冷启动或切号后的首次请求发 open_event="cold" + login_event=1(未登录)/2(已登录)，消费后归零；
 * - 后台超时切回发 open_event="hot"，消费一次后归零；
 * - 记录当前账号响应里的 banner_hash，供后续请求去重；切号自动清空。
 */
internal class HomeFeedSessionTracker {
    private val lock = Any()
    private var activeAccountKey: String? = null
    private var initialConsumed: Boolean = false
    private var pendingOpenEvent: HomeFeedOpenEvent = HomeFeedOpenEvent.COLD
    private var bannerHash: String = ""

    fun consumeForRequest(
        accountKey: String,
        loggedIn: Boolean,
        flush: Int,
    ): HomeFeedSessionSignals = synchronized(lock) {
        if (activeAccountKey != accountKey) {
            activeAccountKey = accountKey
            initialConsumed = false
            pendingOpenEvent = HomeFeedOpenEvent.COLD
            bannerHash = ""
        }
        val isInitialOrLoginChange = !initialConsumed || flush == HOME_FEED_FLUSH_LOGIN_CHANGE
        val loginEvent = if (isInitialOrLoginChange) {
            if (loggedIn) 2 else 1
        } else {
            0
        }
        val openEvent = when {
            !initialConsumed -> HomeFeedOpenEvent.COLD.wireValue
            pendingOpenEvent != HomeFeedOpenEvent.NORMAL -> pendingOpenEvent.wireValue
            flush == HOME_FEED_FLUSH_AUTO_BACKGROUND -> HomeFeedOpenEvent.HOT.wireValue
            else -> HomeFeedOpenEvent.NORMAL.wireValue
        }
        val currentBannerHash = bannerHash
        initialConsumed = true
        pendingOpenEvent = HomeFeedOpenEvent.NORMAL
        HomeFeedSessionSignals(
            loginEvent = loginEvent,
            openEvent = openEvent,
            bannerHash = currentBannerHash,
        )
    }

    /** 下拉手势提前预刷时仅读取当前 banner_hash，不提前消耗一次性的 cold/hot 或 login_event 标记。 */
    fun peekForPreload(accountKey: String): HomeFeedSessionSignals = synchronized(lock) {
        val currentBannerHash = if (activeAccountKey == accountKey) bannerHash else ""
        HomeFeedSessionSignals(
            loginEvent = 0,
            openEvent = HomeFeedOpenEvent.NORMAL.wireValue,
            bannerHash = currentBannerHash,
        )
    }

    fun markHotResume(accountKey: String) = synchronized(lock) {
        if (activeAccountKey == accountKey && initialConsumed) {
            pendingOpenEvent = HomeFeedOpenEvent.HOT
        }
    }

    fun updateBannerHash(accountKey: String, hash: String?) = synchronized(lock) {
        val normalized = hash?.trim().orEmpty()
        if (activeAccountKey == accountKey && normalized.isNotEmpty()) {
            bannerHash = normalized
        }
    }

    fun reset() = synchronized(lock) {
        activeAccountKey = null
        initialConsumed = false
        pendingOpenEvent = HomeFeedOpenEvent.COLD
        bannerHash = ""
    }
}

internal fun extractMobileFeedBannerHash(items: List<MobileFeedItem>?): String? =
    items?.firstOrNull { it.hash.isNotBlank() }?.hash?.trim()?.takeIf { it.isNotEmpty() }

@Serializable
internal data class HomeStartupFeedKey(
    val mainAccountMid: Long?,
    val recommendationScope: String,
    val source: String,
    val anonymousWeb: Boolean,
    val mobileCoverColumn: Int? = null,
)

/** 来源随本次结果一起缓存、消费，不通过全局状态跨请求传递。 */
internal data class HomeFeedPage(
    val videos: List<VideoItem>,
    val sources: Set<HomeFeedSource>,
    val notice: String? = null,
    val startupFeedKey: HomeStartupFeedKey? = null,
    val succeededSources: Set<HomeFeedSource> = sources,
    val nextSourceCursors: Map<HomeFeedSource, Long> = emptyMap(),
    val serverConfig: MobileFeedConfig? = null,
)

/**
 * 已通过网页 Cookie（SESSDATA）登录但缺少移动端 access_token 时，不得降级为匿名手机推荐；
 * 应失败回退到网页端以保留用户的个性化推荐流。仅真正未登录访客允许匿名手机推荐。
 */
internal fun shouldAllowAnonymousMobileFeed(
    allowAnonymous: Boolean,
    hasCookieSession: Boolean,
): Boolean = allowAnonymous && !hasCookieSession

/** 旧登录可能只拿到 tv/android token，缺少 android_hd 时 HD 推荐会退回手机端条数。 */
internal fun resolveHomeFeedMissingTokenNotice(
    loggedIn: Boolean,
    accessToken: String?,
    accessTokenPlatform: String,
): String? {
    if (!loggedIn) return null
    val hasToken = !accessToken.isNullOrBlank()
    if (hasToken && accessTokenPlatform == TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID_HD) return null
    val hasMobileToken = hasToken && accessTokenPlatform == TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID
    return if (hasMobileToken) {
        localizedString(R.string.w17_home_missing_hd_token, "当前账户缺少hd token，请重新登录")
    } else {
        localizedString(R.string.w17_home_missing_mobile_hd_token, "当前账户缺少手机token和hd token，请重新登录")
    }
}

internal fun mergeHomeFeedNotices(vararg notices: String?): String? =
    notices.mapNotNull { notice -> notice?.takeIf { it.isNotBlank() } }
        .distinct()
        .joinToString("；")
        .ifBlank { null }

/**
 * 对齐官方 PegasusViewModel.I1：
 * 手机端推荐的 idx 始终锚定顶部第一张卡（Long）；上滑加载更多（pull=false）保持当前顶部游标不变，
 * 避免用尾部较小 idx 污染后续刷新水位线。其它来源返回 null 走页码递增。
 */
internal fun resolveNextHomeFeedCursor(
    source: HomeFeedSource,
    videos: List<VideoItem>,
    isLoadMore: Boolean = false,
    currentCursor: Long = 0L,
): Long? {
    if (source != HomeFeedSource.MOBILE) return null
    if (isLoadMore && currentCursor > 0L) return currentCursor
    return videos.firstOrNull()?.id?.takeIf { it > 0L }
}

internal fun usesWideMobileRecommendationCovers(style: HomeFeedCardStyle): Boolean =
    style != HomeFeedCardStyle.OFFICIAL

// The mobile feed selects the cover asset independently of the client's grid column count.
internal fun mobileFeedCoverColumn(wideMobileCovers: Boolean): Int =
    if (wideMobileCovers) 1 else 2

/** 对齐官方 IndexParamInterceptor：按实时网络类型填 wifi / mobile / ""。 */
internal fun resolveCurrentFeedNetworkType(context: Context? = NetworkModule.appContext): String {
    if (context == null) return "wifi"
    return try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "wifi"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return ""
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile"
            else -> ""
        }
    } catch (_: Throwable) {
        "wifi"
    }
}

/** 官方 IndexParamInterceptor 在 feed/index 上补的页面状态参数（对齐官方 9.26.0，不采集隐私设备指纹/应用列表）。 */
private fun MutableMap<String, String>.putHomeFeedOfficialParams(
    guidance: String,
    httpsUrlReq: String,
    loginEvent: Int = 0,
    openEvent: String = "",
    bannerHash: String = "",
    network: String = "wifi",
) {
    put("login_event", loginEvent.coerceAtLeast(0).toString())
    put("open_event", openEvent)
    put("banner_hash", bannerHash)
    put("interest_result", "")
    put("interest_id", "0")
    put("splash_ids", "")
    put("splash_creative_id", "0")
    put("interest_pos_ids", "")
    put("cny_info", "")
    put("clipboard_video_id", "")
    put("clipboard_unique_k", "")
    put("column_timestamp", "0")
    put("autoplay_timestamp", "0")
    put("inline_sound", "2")
    put("inline_sound_cold_state", "0")
    put("auto_refresh_state", "0")
    put("inline_danmu", "2")
    put("video_mode", "0")
    put("volume_balance", "0")
    put("network", network)
    put("device_name", android.os.Build.MODEL?.takeIf { it.isNotBlank() } ?: "android")
    put("device_type", "0")
    put("guidance", guidance)
    put("https_url_req", httpsUrlReq)
}

internal fun buildSignedHomeHdCredentialFeedParams(
    pageIndex: Long,
    accessToken: String?,
    timestampSec: Long = AppSignUtils.getTimestamp(),
    columns: Int = DEFAULT_HOME_FEED_COLUMNS,
    /** 请求场景：对齐官方 PegasusFlush（0=首次进入，5=Tab点击，6=下拉刷新，7=顶部提示条，8=上滑加载更多）。 */
    flush: Int = HOME_FEED_FLUSH_DEFAULT,
    loginEvent: Int = 0,
    openEvent: String = "",
    bannerHash: String = "",
    network: String = resolveCurrentFeedNetworkType(),
): Map<String, String> {
    val params = buildMap {
        put("build", "2001100")
        put("c_locale", "zh_CN")
        put("channel", "master")
        put("column", columns.coerceIn(1, MAX_HOME_FEED_REQUEST_COLUMNS).toString())
        put("device", "pad")
        put("disable_rcmd", "0")
        put("flush", flush.toString())
        put("fnval", "976")
        put("fnver", "0")
        put("force_host", "2")
        put("fourk", "1")
        put("idx", pageIndex.coerceAtLeast(0L).toString())
        put("mobi_app", HD_SIGNED_HOME_FEED_MOBI_APP)
        put("platform", "android")
        put("player_net", "1")
        put("pull", if (flush == HOME_FEED_FLUSH_PULL_UP) "false" else "true")
        put("qn", "32")
        put("recsys_mode", "0")
        put("s_locale", "zh_CN")
        put("splash_id", "")
        put("statistics", """{"appId":5,"platform":3,"version":"2.0.1","abtest":""}""")
        put("ts", timestampSec.toString())
        put("voice_balance", "0")
        putHomeFeedOfficialParams(
            guidance = "0",
            httpsUrlReq = "0",
            loginEvent = loginEvent,
            openEvent = openEvent,
            bannerHash = bannerHash,
            network = network,
        )
        if (accessToken != null) put("access_key", accessToken)
    }
    return AppSignUtils.signForAndroidHdLogin(params)
        .mapValues { (_, value) -> AppSignUtils.percentEncode(value) }
}

/** 手机端请求保留独立参数；签名必须使用颁发当前凭证的密钥。 */
internal fun buildSignedHomePhoneFeedParams(
    idx: Long,
    accessToken: String,
    platform: String,
    columns: Int = DEFAULT_HOME_FEED_COLUMNS,
    /** 请求场景：对齐官方 PegasusFlush（0=首次进入，5=Tab点击，6=下拉刷新，7=顶部提示条，8=上滑加载更多）。 */
    flush: Int = HOME_FEED_FLUSH_DEFAULT,
    timestampSec: Long = AppSignUtils.getTimestamp(),
    wideMobileCovers: Boolean = true,
    loginEvent: Int = 0,
    openEvent: String = "",
    bannerHash: String = "",
    network: String = resolveCurrentFeedNetworkType(),
): Map<String, String> {
    require(accessToken.isNotBlank()) { localizedString(R.string.w17_no_app_token, "缺少移动端登录凭证") }
    require(platform == TokenManager.ACCESS_TOKEN_PLATFORM_TV ||
        platform == TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID) { localizedString(R.string.w17_home_mob_unauth, "当前授权不支持手机端推荐") }
    val android = platform == TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID
    val windowSizeType = resolveFeedWindowSizeType(columns)
    // column=1 服务端只给单列 16:9 大封面，4:3 档要 column≥2 才是 small_cover_v2 的 4:3 封面。
    val minColumn = mobileFeedCoverColumn(wideMobileCovers)
    val params = buildMap {
        put("idx", idx.coerceAtLeast(0L).toString())
        put("pull", if (flush == HOME_FEED_FLUSH_PULL_UP) "false" else "true")
        put("flush", flush.toString())
        put("column", columns.coerceIn(minColumn, MAX_HOME_FEED_REQUEST_COLUMNS).toString())
        put("window_size_type", windowSizeType.toString())
        put("raw_window_size_type", windowSizeType.toString())
        put("autoplay_card", "11")
        put("access_key", accessToken)
        put("appkey", if (android) AppSignUtils.ANDROID_APP_KEY else AppSignUtils.TV_APP_KEY)
        put("ts", timestampSec.toString())
        put("mobi_app", PHONE_SIGNED_HOME_FEED_MOBI_APP)
        put("device", "android")
        put("build", "8430300")
        putHomeFeedOfficialParams(
            guidance = "1",
            httpsUrlReq = "1",
            loginEvent = loginEvent,
            openEvent = openEvent,
            bannerHash = bannerHash,
            network = network,
        )
    }
    return if (android) AppSignUtils.signForAndroidApi(params) else AppSignUtils.signForTvLogin(params)
}

internal fun buildHomeDesktopFeedParams(
    idx: Int,
    refreshCount: Int = HOME_DESKTOP_FEED_DEFAULT_PAGE_SIZE,
): Map<String, String> = mapOf(
    "plat" to "1",
    "feed_version" to "V1",
    "ps" to refreshCount.coerceAtLeast(1).toString(),
    "fresh_idx" to idx.toString(),
    "fresh_type" to if (idx == 0) "0" else "4",
    "x_num" to "3",
    "y_num" to "4",
    "pc_wx_install" to "0",
    "pc_wx_gm_install" to "0",
)

internal fun mergeHomeFeedResults(
    web: Result<List<VideoItem>>,
    mobile: Result<List<VideoItem>>,
): Result<HomeFeedPage> = mergeOrderedHomeFeedResults(
    listOf(
        HomeFeedSource.MOBILE to mobile,
        HomeFeedSource.WEB to web,
    )
)

internal fun mergeOrderedHomeFeedResults(
    orderedResults: List<Pair<HomeFeedSource, Result<List<VideoItem>>>>,
    isLoadMore: Boolean = false,
    currentCursors: HomeFeedSourceCursors = HomeFeedSourceCursors(),
    serverConfig: MobileFeedConfig? = null,
): Result<HomeFeedPage> {
    orderedResults.forEach { (_, result) ->
        (result.exceptionOrNull() as? CancellationException)?.let { throw it }
    }
    if (orderedResults.isEmpty()) {
        return Result.failure(IllegalStateException(localizedString(R.string.w17_home_no_src, "未配置推荐来源")))
    }
    val succeededFeeds = mutableListOf<List<VideoItem>>()
    val succeededSources = linkedSetOf<HomeFeedSource>()
    val failedSources = linkedSetOf<HomeFeedSource>()
    var firstFailure: Throwable? = null

    orderedResults.forEach { (source, result) ->
        val videos = result.getOrNull().orEmpty()
        if (videos.isNotEmpty()) {
            succeededFeeds += videos
            succeededSources += source
        } else {
            failedSources += source
            if (firstFailure == null) {
                firstFailure = result.exceptionOrNull()
            }
        }
    }

    if (succeededFeeds.isEmpty()) {
        return Result.failure(firstFailure ?: IllegalStateException(localizedString(R.string.w17_home_feed_fail, "获取推荐流失败")))
    }

    val fallbackMessage = if (failedSources.isEmpty()) {
        null
    } else if (orderedResults.size == 2 &&
        failedSources.size == 1 &&
        succeededSources.size == 1
    ) {
        val failed = failedSources.single()
        val active = succeededSources.single()
        localizedString(R.string.w17_home_fb_one_fmt, "${failed.label}推荐不可用，当前仅使用${active.label}推荐", failed.label, active.label)
    } else {
        val failedLabels = failedSources.joinToString("、") { it.label }
        val activeLabels = succeededSources.joinToString("、") { it.label }
        localizedString(R.string.w17_home_fb_multi_fmt, "${failedLabels}推荐不可用，当前已使用${activeLabels}推荐", failedLabels, activeLabels)
    }

    return Result.success(
        HomeFeedPage(
            videos = HomeFeedMergePolicy.mergeOrderedFeeds(succeededFeeds),
            sources = succeededSources,
            notice = fallbackMessage,
            succeededSources = succeededSources,
            nextSourceCursors = orderedResults.mapNotNull { (source, result) ->
                result.getOrNull()?.let { videos ->
                    resolveNextHomeFeedCursor(
                        source = source,
                        videos = videos,
                        isLoadMore = isLoadMore,
                        currentCursor = currentCursors.indexFor(source),
                    )
                }?.let { cursor -> source to cursor }
            }.toMap(),
            serverConfig = serverConfig,
        )
    )
}
