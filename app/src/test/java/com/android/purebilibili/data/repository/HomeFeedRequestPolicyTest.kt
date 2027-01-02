package com.android.purebilibili.data.repository

import com.android.purebilibili.core.network.AppSignUtils
import com.android.purebilibili.core.store.TokenManager
import com.android.purebilibili.data.model.response.MobileFeedItem
import com.android.purebilibili.data.model.response.VideoItem
import com.android.purebilibili.feature.home.resolveHomeFeedFlush
import kotlinx.coroutines.CancellationException
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeFeedRequestPolicyTest {
    @Test
    fun legacyLoginRetainsPhoneIdentityAndRequestsWideCovers() {
        val initial = buildSignedHomePhoneFeedParams(
            idx = 0L,
            accessToken = "test-token",
            platform = TokenManager.ACCESS_TOKEN_PLATFORM_TV,
            timestampSec = 123L,
            loginEvent = 2,
            openEvent = HomeFeedOpenEvent.COLD.wireValue,
            bannerHash = "abc123",
            network = "mobile",
        )
        val next = buildSignedHomePhoneFeedParams(
            idx = 3L,
            accessToken = "test-token",
            platform = TokenManager.ACCESS_TOKEN_PLATFORM_TV,
            flush = HOME_FEED_FLUSH_PULL_UP,
            timestampSec = 124L,
            network = "wifi",
        )
        assertEquals(AppSignUtils.TV_APP_KEY, initial["appkey"])
        assertEquals("android", initial["mobi_app"])
        assertEquals("android", initial["device"])
        assertEquals("8430300", initial["build"])
        assertEquals("test-token", initial["access_key"])
        assertEquals("true", initial["pull"])
        assertEquals("false", next["pull"])
        assertEquals("3", next["idx"])
        assertNull(initial["ps"])
        assertNull(next["ps"])
        assertEquals("4", initial["column"])
        assertEquals("4", next["column"])
        assertEquals("0", initial["flush"])
        assertEquals("2", initial["login_event"])
        assertEquals("cold", initial["open_event"])
        assertEquals("abc123", initial["banner_hash"])
        assertEquals("mobile", initial["network"])
        assertEquals("8", next["flush"])
        assertEquals("0", next["login_event"])
        assertEquals("", next["open_event"])
        assertEquals("wifi", next["network"])
        assertEquals("124", next["ts"])
    }

    @Test
    fun manualRefreshRemainsPullEvenAfterPaginationAdvanced() {
        val refresh = buildSignedHomePhoneFeedParams(
            idx = 7L, accessToken = "test-token", platform = TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID,
            flush = HOME_FEED_FLUSH_PULL_DOWN, timestampSec = 123L,
        )
        assertEquals("true", refresh["pull"])
        assertEquals("6", refresh["flush"])
        assertEquals("7", refresh["idx"])
    }

    @Test
    fun androidCredentialUsesItsOwnAppKeyAndSignature() {
        val android = buildSignedHomePhoneFeedParams(idx = 0L, accessToken = "test-token", platform = TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID, timestampSec = 123L)
        val tv = buildSignedHomePhoneFeedParams(idx = 0L, accessToken = "test-token", platform = TokenManager.ACCESS_TOKEN_PLATFORM_TV, timestampSec = 123L)
        assertEquals(AppSignUtils.ANDROID_APP_KEY, android["appkey"])
        assertNotEquals(tv["sign"], android["sign"])
        assertEquals(AppSignUtils.signForAndroidApi(android - "sign")["sign"], android["sign"])
    }

    @Test
    fun blankUnknownAndHdCredentialsCannotUsePhoneSigning() {
        assertFailsWith<IllegalArgumentException> {
            buildSignedHomePhoneFeedParams(0L, " ", TokenManager.ACCESS_TOKEN_PLATFORM_TV)
        }
        for (platform in listOf(TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID_HD, "unknown")) {
            assertFailsWith<IllegalArgumentException> {
                buildSignedHomePhoneFeedParams(0L, "test-token", platform)
            }
        }
    }

    @Test
    fun hdSigningUsesOfficialParametersAndOptionalAccessToken() {
        val initial = buildSignedHomeHdCredentialFeedParams(
            pageIndex = 0L,
            accessToken = null,
            timestampSec = 123L,
            loginEvent = 1,
            openEvent = HomeFeedOpenEvent.COLD.wireValue,
            bannerHash = "bh1",
            network = "mobile",
        )
        val next = buildSignedHomeHdCredentialFeedParams(1L, "test-token", timestampSec = 124L)

        assertEquals("android_hd", initial["mobi_app"])
        assertEquals("pad", initial["device"])
        assertEquals("2001100", initial["build"])
        assertEquals("4", initial["column"])
        assertEquals("0", initial["flush"])
        assertEquals("1", initial["login_event"])
        assertEquals("cold", initial["open_event"])
        assertEquals("bh1", initial["banner_hash"])
        assertEquals("mobile", initial["network"])
        assertNull(initial["window_size_type"])
        assertEquals("0", initial["idx"])
        assertEquals("true", initial["pull"])
        assertNull(initial["access_key"])
        assertEquals(AppSignUtils.ANDROID_HD_APP_KEY, initial["appkey"])
        assertNotNull(initial["sign"])
        assertEquals("1", next["idx"])
        assertEquals("true", next["pull"])
        assertEquals("test-token", next["access_key"])
        assertNotEquals(initial["sign"], next["sign"])
    }

    @Test
    fun bothMobileRoutesSendActualGridColumns() {
        val phone = buildSignedHomePhoneFeedParams(
            idx = 3L,
            accessToken = "test-token",
            platform = TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID,
            columns = 5,
            flush = HOME_FEED_FLUSH_PULL_UP,
            timestampSec = 123L,
        )
        val hd = buildSignedHomeHdCredentialFeedParams(
            pageIndex = 0L,
            accessToken = null,
            timestampSec = 123L,
            columns = 5,
        )
        assertEquals("4", phone["column"])
        assertEquals("4", hd["column"])
        assertEquals(
            "4",
            buildSignedHomePhoneFeedParams(0L, "test-token", TokenManager.ACCESS_TOKEN_PLATFORM_TV, columns = 20)["column"],
        )
        assertEquals(
            "1",
            buildSignedHomeHdCredentialFeedParams(0L, null, columns = 0)["column"],
        )
    }

    @Test
    fun fourThreeCoverStyleAsksServerForFourThreeCovers() {
        val phone = buildSignedHomePhoneFeedParams(
            idx = 0L,
            accessToken = "test-token",
            platform = TokenManager.ACCESS_TOKEN_PLATFORM_TV,
            columns = 1,
            timestampSec = 123L,
            wideMobileCovers = false,
        )
        assertEquals("2", phone["column"])

        val widePhone = buildSignedHomePhoneFeedParams(
            idx = 0L,
            accessToken = "test-token",
            platform = TokenManager.ACCESS_TOKEN_PLATFORM_TV,
            columns = 1,
            timestampSec = 123L,
        )
        assertEquals("1", widePhone["column"])

        val hd = buildSignedHomeHdCredentialFeedParams(
            pageIndex = 0L,
            accessToken = "test-token",
            columns = 1,
            timestampSec = 123L,
        )
        assertEquals("android_hd", hd["mobi_app"])
        assertEquals("pad", hd["device"])
        assertEquals("2001100", hd["build"])
    }

    @Test
    fun unavailableMobileCredentialProducesWebOnlyResultAndNotice() {
        val web = listOf(VideoItem(bvid = "web"))
        val page = mergeHomeFeedResults(Result.success(web), Result.failure(IllegalStateException("missing credential"))).getOrThrow()
        assertEquals(web, page.videos)
        assertEquals(setOf(HomeFeedSource.WEB), page.sources)
        assertNotNull(page.notice)
    }

    @Test
    fun missingTokenNoticeDependsOnStoredCredentialPlatform() {
        assertNull(resolveHomeFeedMissingTokenNotice(false, null, TokenManager.ACCESS_TOKEN_PLATFORM_TV))
        assertNull(resolveHomeFeedMissingTokenNotice(true, "hd-token", TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID_HD))

        val hdMissing = resolveHomeFeedMissingTokenNotice(true, "android-token", TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID)
        assertNotNull(hdMissing)
        assertTrue(hdMissing.contains("hd token") && !hdMissing.contains("手机token"))

        for ((token, platform) in listOf(
            "tv-token" to TokenManager.ACCESS_TOKEN_PLATFORM_TV,
            null to TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID_HD,
            " " to TokenManager.ACCESS_TOKEN_PLATFORM_ANDROID_HD,
            "unknown-token" to "unknown",
        )) {
            val notice = resolveHomeFeedMissingTokenNotice(true, token, platform)
            assertNotNull(notice)
            assertTrue(notice.contains("手机token") && notice.contains("hd token"))
        }
    }

    @Test
    fun mergedNoticesKeepFallbackAndHdTokenHintsOnce() {
        assertEquals("a；b", mergeHomeFeedNotices("a", null, "b", "a"))
        assertNull(mergeHomeFeedNotices(null, " "))
    }

    @Test
    fun mergedFeedsDeduplicateAndKeepTheirActualSources() {
        val web = listOf(VideoItem(bvid = "shared"), VideoItem(bvid = "web"))
        val mobile = listOf(VideoItem(bvid = "phone"), VideoItem(bvid = "shared"))
        val page = mergeHomeFeedResults(Result.success(web), Result.success(mobile)).getOrThrow()
        assertEquals(listOf("phone", "shared", "web"), page.videos.map { it.bvid })
        assertEquals(setOf(HomeFeedSource.WEB, HomeFeedSource.MOBILE), page.sources)
        assertNull(page.notice)
    }

    @Test
    fun webFailureShowsMobileOnlyNotice() {
        val mobile = Result.success(listOf(VideoItem(bvid = "mobile")))
        val fallback = mergeHomeFeedResults(Result.failure(IllegalStateException("web failed")), mobile).getOrThrow()
        assertEquals(setOf(HomeFeedSource.MOBILE), fallback.sources)
        assertTrue(fallback.notice.orEmpty().contains("网页端推荐不可用"))
        val merged = mergeHomeFeedResults(Result.success(listOf(VideoItem(bvid = "web"))), mobile).getOrThrow()
        assertNull(merged.notice)
    }

    @Test
    fun emptyBranchesFailAndCancellationCannotBecomeFallback() {
        val empty = Result.success(emptyList<VideoItem>())
        assertTrue(mergeHomeFeedResults(empty, empty).isFailure)
        val cancelled = Result.failure<List<VideoItem>>(CancellationException("cancelled"))
        val videos = Result.success(listOf(VideoItem(bvid = "web")))
        assertFailsWith<CancellationException> { mergeHomeFeedResults(videos, cancelled) }
        assertFailsWith<CancellationException> { mergeHomeFeedResults(cancelled, videos) }
    }

    @Test
    fun desktopFeedParamsMatchOfficialWindowsFeedContract() {
        val initial = buildHomeDesktopFeedParams(idx = 0)
        val next = buildHomeDesktopFeedParams(idx = 2)

        assertEquals("1", initial["plat"])
        assertEquals("V1", initial["feed_version"])
        assertEquals("30", initial["ps"])
        assertEquals("0", initial["fresh_idx"])
        assertEquals("0", initial["fresh_type"])
        assertEquals("3", initial["x_num"])
        assertEquals("4", initial["y_num"])
        assertEquals("2", next["fresh_idx"])
        assertEquals("4", next["fresh_type"])
    }

    @Test
    fun sourceCursorsAdvanceOnlySucceededSources() {
        val initial = HomeFeedSourceCursors()
        assertEquals(0L, initial.indexFor(HomeFeedSource.WEB))
        assertEquals(0L, initial.indexFor(HomeFeedSource.DESKTOP))

        val afterPartial = initial.advance(setOf(HomeFeedSource.WEB, HomeFeedSource.DESKTOP))
        assertEquals(1L, afterPartial.indexFor(HomeFeedSource.WEB))
        assertEquals(1L, afterPartial.indexFor(HomeFeedSource.DESKTOP))
        assertEquals(0L, afterPartial.indexFor(HomeFeedSource.MOBILE))

        val restored = HomeFeedSourceCursors.fromStorageMap(afterPartial.toStorageMap())
        assertEquals(afterPartial, restored)
    }

    @Test
    fun mobileFeedCursorUsesTopCardLongIdxAndPreservesTopOnLoadMore() {
        val largeTopIdx = 3_797_308_814L
        val largeBottomIdx = 3_797_308_805L
        val mobile = listOf(
            VideoItem(id = largeTopIdx, bvid = "BV1"),
            VideoItem(id = largeBottomIdx, bvid = "BV2"),
        )
        val page = mergeOrderedHomeFeedResults(
            listOf(HomeFeedSource.MOBILE to Result.success(mobile))
        ).getOrThrow()

        assertEquals(largeTopIdx, page.nextSourceCursors[HomeFeedSource.MOBILE])
        val afterFirst = HomeFeedSourceCursors().advance(page.succeededSources, page.nextSourceCursors)
        assertEquals(largeTopIdx, afterFirst.indexFor(HomeFeedSource.MOBILE))
        assertNull(resolveNextHomeFeedCursor(HomeFeedSource.WEB, mobile))

        // 上滑加载更多返回较小 idx 时，游标继续保持顶部第一张卡的水位线（对齐官方 PegasusViewModel.I1）。
        val olderBatch = listOf(
            VideoItem(id = 3_797_308_790L, bvid = "BV3"),
            VideoItem(id = 3_797_308_780L, bvid = "BV4"),
        )
        val loadMorePage = mergeOrderedHomeFeedResults(
            orderedResults = listOf(HomeFeedSource.MOBILE to Result.success(olderBatch)),
            isLoadMore = true,
            currentCursors = afterFirst,
        ).getOrThrow()
        assertEquals(largeTopIdx, loadMorePage.nextSourceCursors[HomeFeedSource.MOBILE])
    }

    @Test
    fun sessionTrackerEmitsOneShotColdHotLoginEventsAndIsolatesBannerHashByAccount() {
        val tracker = HomeFeedSessionTracker()
        val first = tracker.consumeForRequest("gen1:100", loggedIn = true, flush = HOME_FEED_FLUSH_NORMAL)
        assertEquals(HomeFeedSessionSignals(loginEvent = 2, openEvent = "cold", bannerHash = ""), first)

        tracker.updateBannerHash("gen1:100", "hash-v1")
        val second = tracker.consumeForRequest("gen1:100", loggedIn = true, flush = HOME_FEED_FLUSH_PULL_DOWN)
        assertEquals(HomeFeedSessionSignals(loginEvent = 0, openEvent = "", bannerHash = "hash-v1"), second)

        tracker.markHotResume("gen1:100")
        val hot = tracker.consumeForRequest("gen1:100", loggedIn = true, flush = HOME_FEED_FLUSH_AUTO_BACKGROUND)
        assertEquals(HomeFeedSessionSignals(loginEvent = 0, openEvent = "hot", bannerHash = "hash-v1"), hot)

        val afterHot = tracker.consumeForRequest("gen1:100", loggedIn = true, flush = HOME_FEED_FLUSH_PULL_UP)
        assertEquals(HomeFeedSessionSignals(loginEvent = 0, openEvent = "", bannerHash = "hash-v1"), afterHot)

        // 切号后重置冷启标记与 banner_hash，未登录发送 login_event=1。
        val switched = tracker.consumeForRequest("gen2:0", loggedIn = false, flush = HOME_FEED_FLUSH_LOGIN_CHANGE)
        assertEquals(HomeFeedSessionSignals(loginEvent = 1, openEvent = "cold", bannerHash = ""), switched)

        // 下拉预刷 peekForPreload 不应提前消耗待发的 hot 标记，只透传当前 banner_hash。
        tracker.updateBannerHash("gen2:0", "hash-v2")
        tracker.markHotResume("gen2:0")
        assertEquals(HomeFeedSessionSignals(loginEvent = 0, openEvent = "", bannerHash = "hash-v2"), tracker.peekForPreload("gen2:0"))
        assertEquals(
            HomeFeedSessionSignals(loginEvent = 0, openEvent = "hot", bannerHash = "hash-v2"),
            tracker.consumeForRequest("gen2:0", loggedIn = false, flush = HOME_FEED_FLUSH_AUTO_BACKGROUND),
        )
    }

    @Test
    fun loggedInCookieSessionDoesNotDegradeToAnonymousMobileFeed() {
        assertTrue(shouldAllowAnonymousMobileFeed(allowAnonymous = true, hasCookieSession = false))
        assertEquals(false, shouldAllowAnonymousMobileFeed(allowAnonymous = true, hasCookieSession = true))
        assertEquals(false, shouldAllowAnonymousMobileFeed(allowAnonymous = false, hasCookieSession = false))
    }

    @Test
    fun extractBannerHashFindsFirstNonBlankItemHash() {
        val items = listOf(
            MobileFeedItem(cardType = "small_cover_v2", hash = ""),
            MobileFeedItem(cardType = "banner_v8", hash = "  banner-xyz  "),
            MobileFeedItem(cardType = "banner_v8", hash = "ignored"),
        )
        assertEquals("banner-xyz", extractMobileFeedBannerHash(items))
        assertNull(extractMobileFeedBannerHash(listOf(MobileFeedItem(hash = "   "))))
    }

    @Test
    fun resolveHomeFeedFlushMatchesOfficialPegasusFlushMapping() {
        assertEquals(0, resolveHomeFeedFlush(isLoadMore = false, isManualRefresh = false, HomeFeedRefreshTrigger.INITIAL))
        assertEquals(1, resolveHomeFeedFlush(isLoadMore = false, isManualRefresh = true, HomeFeedRefreshTrigger.AUTO_BACKGROUND))
        assertEquals(2, resolveHomeFeedFlush(isLoadMore = false, isManualRefresh = false, HomeFeedRefreshTrigger.SWITCH_STYLE))
        assertEquals(5, resolveHomeFeedFlush(isLoadMore = false, isManualRefresh = true, HomeFeedRefreshTrigger.TAB_CLICK))
        assertEquals(6, resolveHomeFeedFlush(isLoadMore = false, isManualRefresh = true, HomeFeedRefreshTrigger.PULL_DOWN))
        assertEquals(7, resolveHomeFeedFlush(isLoadMore = false, isManualRefresh = true, HomeFeedRefreshTrigger.TOP_REFRESH_BUTTON))
        assertEquals(8, resolveHomeFeedFlush(isLoadMore = true, isManualRefresh = false, HomeFeedRefreshTrigger.PULL_DOWN))
        assertEquals(21, resolveHomeFeedFlush(isLoadMore = false, isManualRefresh = false, HomeFeedRefreshTrigger.LOGIN_CHANGE))
    }

    @Test
    fun orderedMergeHonorsUserOrderAndProducesMultiSourceFallbackNotice() {
        val merged = mergeOrderedHomeFeedResults(
            listOf(
                HomeFeedSource.DESKTOP to Result.success(listOf(VideoItem(bvid = "D1"))),
                HomeFeedSource.MOBILE to Result.failure(IllegalStateException("mobile down")),
                HomeFeedSource.WEB to Result.success(listOf(VideoItem(bvid = "W1"))),
            )
        ).getOrThrow()

        assertEquals(listOf("D1", "W1"), merged.videos.map { it.bvid })
        assertEquals(setOf(HomeFeedSource.DESKTOP, HomeFeedSource.WEB), merged.sources)
        assertEquals(setOf(HomeFeedSource.DESKTOP, HomeFeedSource.WEB), merged.succeededSources)
        assertTrue(merged.notice.orEmpty().contains("手机端推荐不可用"))
    }
}
