package com.android.purebilibili.feature.video.companion

import android.app.Application
import com.android.purebilibili.core.ai.AiModelConfigStore
import com.android.purebilibili.core.ai.AiSceneId
import com.android.purebilibili.core.ai.AiSessionRuntime
import com.android.purebilibili.core.ai.AiTextBudget
import com.android.purebilibili.core.ai.buildAiChatRequestBody
import com.android.purebilibili.core.ai.containsSensitiveAiSecret
import com.android.purebilibili.core.plugin.BuiltinPluginIds
import com.android.purebilibili.core.plugin.PluginManager
import com.android.purebilibili.core.store.TokenManager
import com.android.purebilibili.data.model.response.ViewPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal sealed interface AiChapterGenerationOutcome {
    data class Success(
        val chapters: List<ViewPoint>,
        val sourceLabel: String,
    ) : AiChapterGenerationOutcome

    data class Failure(
        val message: String,
    ) : AiChapterGenerationOutcome
}

internal suspend fun generateVideoAiChapters(
    app: Application,
    initialSnapshot: VideoCompanionPlaybackSnapshot,
    refreshSnapshot: () -> VideoCompanionPlaybackSnapshot?,
    officialSummaryText: String? = null,
    isCurrent: () -> Boolean,
): AiChapterGenerationOutcome {
    if (!PluginManager.isEnabled(BuiltinPluginIds.SETTINGS_ASSISTANT)) {
        return AiChapterGenerationOutcome.Failure("请先在「设置 → 插件中心 → BiliPai AI」启用 AI 助手。")
    }
    val config = AiModelConfigStore.configFlowForScene(app, AiSceneId.VIDEO_COMPANION).first()
    if (!config.isReady) {
        return AiChapterGenerationOutcome.Failure("请先在「设置 → 插件中心 → BiliPai AI」配置模型与 API Key。")
    }
    val generation = config.identity.generation
    val pluginGen = AiSessionRuntime.currentPluginGeneration(BuiltinPluginIds.SETTINGS_ASSISTANT)
    val keyEpoch = AiSessionRuntime.keyClearEpoch.value

    fun stillValid(): Boolean =
        isCurrent() &&
            PluginManager.isEnabled(BuiltinPluginIds.SETTINGS_ASSISTANT) &&
            TokenManager.accountIdentity.value.generation == generation &&
            AiSessionRuntime.currentPluginGeneration(BuiltinPluginIds.SETTINGS_ASSISTANT) == pluginGen &&
            AiSessionRuntime.keyClearEpoch.value == keyEpoch

    if (!stillValid()) {
        throw CancellationException("AI chapter generation session invalidated")
    }

    var snapshot = initialSnapshot
    if (snapshot.cues.isEmpty() && snapshot.loadSource != null) {
        try {
            withContext(Dispatchers.IO) { snapshot.loadSource?.invoke() }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // 字幕源拉取失败时继续使用视频元信息兜底
        }
        if (!stillValid()) throw CancellationException("AI chapter generation target changed")
        val refreshed = refreshSnapshot()
        if (refreshed != null && refreshed.bvid == snapshot.bvid && refreshed.cid == snapshot.cid) {
            snapshot = refreshed
        }
    }

    var cues = snapshot.cues
    if (cues.isEmpty() && snapshot.tracks.isNotEmpty()) {
        val preferredTrack = pickPreferredSubtitleTrack(snapshot.tracks)
        if (preferredTrack != null) {
            cues = try {
                withContext(Dispatchers.IO) { preferredTrack.load() }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    if (!stillValid()) {
        throw CancellationException("AI chapter generation target changed")
    }

    val sourceLabel = when {
        cues.isNotEmpty() -> "基于视频字幕生成"
        !officialSummaryText.isNullOrBlank() -> "基于摘要与视频信息生成"
        else -> "基于标题与简介估算"
    }

    val messages = buildAiChapterGenerationMessages(
        snapshot = snapshot,
        cues = cues,
        officialSummaryText = officialSummaryText,
        customSystemPrompt = config.customSystemPrompt,
    )
    if (containsSensitiveAiSecret(messages.map { it.content })) {
        return AiChapterGenerationOutcome.Failure("检测到疑似敏感凭据，已阻止发送到 AI 模型。")
    }

    val effectiveReasoningEffort = resolveChapterGenerationReasoningEffort(
        provider = config.provider,
        endpoint = config.endpoint,
        model = config.model,
        configuredEffort = config.reasoningEffort,
    )
    val effectiveMaxOutputTokens = resolveChapterGenerationMaxOutputTokens(
        configuredMaxOutputTokens = config.maxOutputTokens,
        effectiveEffort = effectiveReasoningEffort,
    )
    val requestBody = buildAiChatRequestBody(
        model = config.model,
        messages = messages,
        stream = true,
        maxOutputTokens = effectiveMaxOutputTokens,
        reasoningEffort = effectiveReasoningEffort,
        temperaturePreset = config.temperaturePreset,
        provider = config.provider,
        endpoint = config.endpoint,
    )

    val response = try {
        AiModelConfigStore(config.identity).streamRawRequest(
            context = app,
            config = config,
            requestBody = requestBody,
            authorization = null,
            scene = AiSceneId.VIDEO_COMPANION,
            budget = AiTextBudget(maxOutputTokens = effectiveMaxOutputTokens),
            current = ::stillValid,
            onReasoning = {},
            onText = {},
        )
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        val msg = error.message?.take(120)?.takeIf { it.isNotBlank() }
            ?: "生成章节失败，请检查网络或模型配置。"
        return AiChapterGenerationOutcome.Failure(msg)
    }

    if (!stillValid()) {
        throw CancellationException("AI chapter generation invalidated after response")
    }

    val durationSec = (snapshot.durationMs / 1000L).coerceAtLeast(0L).toInt()
    val parsed = parseAiGeneratedChapters(response.answer, durationSec = durationSec)
    if (parsed.isEmpty()) {
        return AiChapterGenerationOutcome.Failure("AI 未能生成有效的时间点章节，请重试或在 AI 助手中对话生成。")
    }
    return AiChapterGenerationOutcome.Success(
        chapters = parsed.toAiViewPoints(),
        sourceLabel = sourceLabel,
    )
}
