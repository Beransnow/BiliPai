package com.android.purebilibili.feature.video.companion

import android.content.Context
import com.android.purebilibili.data.model.response.ViewPoint
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal data class AiChapterCacheKey(
    val bvid: String,
    val cid: Long,
    val accountScope: String,
    val accountGeneration: Long,
)

internal data class CachedAiChapters(
    val chapters: List<ViewPoint>,
    val sourceLabel: String,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

@Serializable
private data class PersistedAiChapterEntry(
    val bvid: String,
    val cid: Long,
    val sourceLabel: String,
    val updatedAtMs: Long,
    val chapters: List<ViewPoint>,
)

@Serializable
private data class PersistedAiChapterStorePayload(
    val version: Int = 1,
    val entries: List<PersistedAiChapterEntry> = emptyList(),
)

/**
 * 进程级 + 磁盘级 AI 章节结果缓存与在途请求合并器：
 * - 按 `(accountScope, accountGeneration, bvid, cid)` 严格隔离，切号不会串用缓存；
 * - 支持重进视频、横竖屏切换、竖屏分页滑走回滑直接命中本地输出缓存（零重复调用 LLM）；
 * - 在途请求挂在独立 SupervisorScope 上按 key 合并，单个页面取消不会中断其他等待者或白废已发起的请求。
 */
internal object AiChapterCacheStore {
    private const val MAX_MEMORY_ENTRIES = 48
    private const val MAX_DISK_ENTRIES_PER_ACCOUNT = 48
    private const val CACHE_DIR_NAME = "ai_video_chapters"
    private const val CACHE_TTL_MS = 14L * 24L * 60L * 60L * 1000L

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private val memoryCache = object : LinkedHashMap<AiChapterCacheKey, CachedAiChapters>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<AiChapterCacheKey, CachedAiChapters>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }
    private val loadedDiskScopes = mutableSetOf<Pair<String, Long>>()
    private val inFlight = ConcurrentHashMap<AiChapterCacheKey, Deferred<AiChapterGenerationOutcome>>()
    private val coalescingScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun peekMemory(key: AiChapterCacheKey): CachedAiChapters? = synchronized(lock) {
        memoryCache[key]?.takeIf { !isExpired(it.updatedAtMs) }
    }

    suspend fun getCached(context: Context, key: AiChapterCacheKey): CachedAiChapters? {
        peekMemory(key)?.let { return it }
        ensureScopeLoadedFromDisk(context, key.accountScope, key.accountGeneration)
        return peekMemory(key)
    }

    fun putCachedMemoryOnly(key: AiChapterCacheKey, chapters: List<ViewPoint>, sourceLabel: String) {
        if (chapters.isEmpty()) return
        val normalized = normalizeAiViewPoints(chapters)
        synchronized(lock) {
            memoryCache[key] = CachedAiChapters(normalized, sourceLabel)
        }
    }

    suspend fun putCached(context: Context, key: AiChapterCacheKey, chapters: List<ViewPoint>, sourceLabel: String) {
        if (chapters.isEmpty()) return
        val normalized = normalizeAiViewPoints(chapters)
        val entry = CachedAiChapters(normalized, sourceLabel)
        synchronized(lock) {
            memoryCache[key] = entry
        }
        persistScopeToDisk(context, key.accountScope, key.accountGeneration)
    }

    suspend fun removeCached(context: Context, key: AiChapterCacheKey) {
        synchronized(lock) {
            memoryCache.remove(key)
        }
        persistScopeToDisk(context, key.accountScope, key.accountGeneration)
    }

    /**
     * 合并同一 `(bvid, cid, account)` 的并发章节生成请求：
     * - 非强制重生成时先查内存+磁盘缓存；
     * - 若已有相同 key 的在途生成任务，直接复用其结果，避免详情页与竖屏分页重复计费；
     * - 单个调用方取消（如关闭面板）仅取消自身 await，不误杀同 key 的其他订阅者。
     */
    suspend fun getOrGenerate(
        context: Context,
        key: AiChapterCacheKey,
        forceRegenerate: Boolean,
        loader: suspend () -> AiChapterGenerationOutcome,
    ): AiChapterGenerationOutcome {
        if (!forceRegenerate) {
            getCached(context, key)?.let { cached ->
                return AiChapterGenerationOutcome.Success(
                    chapters = cached.chapters,
                    sourceLabel = cached.sourceLabel,
                )
            }
        }
        if (forceRegenerate) {
            inFlight.remove(key)?.cancel()
        }

        val existing = inFlight[key]?.takeIf { !it.isCancelled }
        val deferred = existing ?: run {
            val created = coalescingScope.async {
                try {
                    val outcome = loader()
                    if (outcome is AiChapterGenerationOutcome.Success && outcome.chapters.isNotEmpty()) {
                        putCached(context, key, outcome.chapters, outcome.sourceLabel)
                    }
                    outcome
                } finally {
                    // 仅清理自身引用，避免误删后续强制重生成的新任务
                }
            }
            val raced = inFlight.putIfAbsent(key, created)
            if (raced != null && !raced.isCancelled) {
                created.cancel()
                raced
            } else {
                created.invokeOnCompletion {
                    inFlight.remove(key, created)
                }
                created
            }
        }

        return try {
            deferred.await()
        } catch (cancel: CancellationException) {
            throw cancel
        }
    }

    fun cancelInFlight(key: AiChapterCacheKey) {
        inFlight.remove(key)?.cancel()
    }

    internal fun clearForTest() {
        synchronized(lock) {
            memoryCache.clear()
            loadedDiskScopes.clear()
        }
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
    }

    private fun normalizeAiViewPoints(chapters: List<ViewPoint>): List<ViewPoint> = chapters.map { point ->
        if (isAiGeneratedViewPoint(point)) point else point.copy(type = AI_GENERATED_VIEW_POINT_TYPE)
    }

    private fun isExpired(updatedAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        updatedAtMs > 0L && nowMs - updatedAtMs > CACHE_TTL_MS

    private suspend fun ensureScopeLoadedFromDisk(
        context: Context,
        accountScope: String,
        accountGeneration: Long,
    ) {
        val scopePair = accountScope to accountGeneration
        val alreadyLoaded = synchronized(lock) { scopePair in loadedDiskScopes }
        if (alreadyLoaded) return
        val loadedEntries = withContext(Dispatchers.IO) {
            val file = cacheFileForScope(context, accountScope)
            if (!file.exists()) return@withContext emptyList()
            runCatching {
                val payload = json.decodeFromString<PersistedAiChapterStorePayload>(file.readText())
                payload.entries.filter { it.chapters.isNotEmpty() && !isExpired(it.updatedAtMs) }
            }.getOrDefault(emptyList())
        }
        synchronized(lock) {
            loadedDiskScopes += scopePair
            for (entry in loadedEntries) {
                val k = AiChapterCacheKey(entry.bvid, entry.cid, accountScope, accountGeneration)
                if (k !in memoryCache) {
                    memoryCache[k] = CachedAiChapters(
                        chapters = normalizeAiViewPoints(entry.chapters),
                        sourceLabel = entry.sourceLabel,
                        updatedAtMs = entry.updatedAtMs,
                    )
                }
            }
        }
    }

    private suspend fun persistScopeToDisk(
        context: Context,
        accountScope: String,
        accountGeneration: Long,
    ) {
        val snapshotEntries = synchronized(lock) {
            memoryCache.entries
                .asSequence()
                .filter { (k, v) ->
                    k.accountScope == accountScope &&
                        k.accountGeneration == accountGeneration &&
                        v.chapters.isNotEmpty() &&
                        !isExpired(v.updatedAtMs)
                }
                .map { (k, v) ->
                    PersistedAiChapterEntry(
                        bvid = k.bvid,
                        cid = k.cid,
                        sourceLabel = v.sourceLabel,
                        updatedAtMs = v.updatedAtMs,
                        chapters = v.chapters,
                    )
                }
                .sortedByDescending { it.updatedAtMs }
                .take(MAX_DISK_ENTRIES_PER_ACCOUNT)
                .toList()
        }
        withContext(Dispatchers.IO) {
            runCatching {
                val file = cacheFileForScope(context, accountScope)
                if (snapshotEntries.isEmpty()) {
                    if (file.exists()) file.delete()
                } else {
                    file.parentFile?.mkdirs()
                    val tmp = File(file.parentFile, "${file.name}.tmp")
                    tmp.writeText(json.encodeToString(PersistedAiChapterStorePayload(entries = snapshotEntries)))
                    if (!tmp.renameTo(file)) {
                        file.writeText(tmp.readText())
                        tmp.delete()
                    }
                }
            }
        }
    }

    private fun cacheFileForScope(context: Context, accountScope: String): File {
        val dir = File(context.cacheDir, CACHE_DIR_NAME)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(accountScope.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return File(dir, "chapters_$digest.json")
    }
}
