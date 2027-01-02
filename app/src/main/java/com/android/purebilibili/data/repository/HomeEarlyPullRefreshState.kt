package com.android.purebilibili.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import java.util.concurrent.atomic.AtomicReference

/**
 * 下拉跟手预刷键（对齐官方 EarlyRefreshDetector + PegasusViewModel.J1）：
 * 仅当账号会话、来源组合、列数、刷新条数和游标完全一致时，松手刷新才复用在途结果。
 */
internal data class HomeEarlyPullRefreshKey(
    val session: HomePreloadSession,
    val wideMobileCovers: Boolean,
    val columns: Int,
    val refreshCount: Int,
    val sourceCursors: HomeFeedSourceCursors,
    val idx: Int,
)

/**
 * 单次消费、按会话隔离的下拉预刷状态器。
 * 手指下拉越过阈值尚未松手时提前发出 PULL_DOWN 请求；松手直接接管在途结果，拖回或切号立即取消。
 */
internal class HomeEarlyPullRefreshState<T> {
    private class Entry<T>(
        val key: HomeEarlyPullRefreshKey,
        val deferred: Deferred<Result<T>>,
    )

    private val lock = Any()
    private var entry: Entry<T>? = null
    private var generation: Long = 0L

    fun currentGeneration(): Long = synchronized(lock) { generation }

    fun preload(
        scope: CoroutineScope,
        key: HomeEarlyPullRefreshKey,
        expectedGeneration: Long? = null,
        load: suspend () -> Result<T>,
    ): Boolean {
        if (!key.session.isConsistent) return false
        val previousToCancel: Deferred<Result<T>>?
        synchronized(lock) {
            if (expectedGeneration != null && generation != expectedGeneration) {
                return false
            }
            val existing = entry
            if (existing != null && existing.key == key &&
                (!existing.deferred.isCancelled)
            ) {
                return false
            }
            previousToCancel = existing?.deferred
            val deferred = scope.async {
                load()
            }
            entry = Entry(key, deferred)
        }
        previousToCancel?.cancel(CancellationException("Superseded early pull-down refresh"))
        return true
    }

    suspend fun consumeOrAwait(key: HomeEarlyPullRefreshKey): Result<T>? {
        val taken: Entry<T>? = synchronized(lock) {
            generation++
            val current = entry ?: return null
            entry = null
            current
        }
        if (taken == null) return null
        if (taken.key != key || !key.session.isConsistent) {
            taken.deferred.cancel(CancellationException("Early pull-down refresh key mismatch"))
            return null
        }
        return try {
            taken.deferred.await()
        } catch (e: CancellationException) {
            taken.deferred.cancel(e)
            throw e
        }
    }

    fun cancel(reason: String = "Early pull-down refresh cancelled") {
        val toCancel = synchronized(lock) {
            generation++
            val current = entry
            entry = null
            current?.deferred
        }
        toCancel?.cancel(CancellationException(reason))
    }

    fun hasPendingFor(key: HomeEarlyPullRefreshKey): Boolean = synchronized(lock) {
        val current = entry ?: return false
        current.key == key && !current.deferred.isCancelled
    }
}

internal data class MobileFeedBatch(
    val videos: List<com.android.purebilibili.data.model.response.VideoItem>,
    val config: com.android.purebilibili.data.model.response.MobileFeedConfig? = null,
)

internal fun captureMobileFeedConfigHolder(): AtomicReference<com.android.purebilibili.data.model.response.MobileFeedConfig?> =
    AtomicReference(null)
