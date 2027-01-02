package com.android.purebilibili.feature.video.companion

import com.android.purebilibili.core.ai.AiModelProvider
import com.android.purebilibili.core.ai.AiReasoningEffort
import com.android.purebilibili.core.subtitle.SubtitleCue
import com.android.purebilibili.data.model.response.ViewPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiChapterGenerationPolicyTest {

    private fun sampleSnapshot(cues: List<SubtitleCue> = emptyList()) = VideoCompanionPlaybackSnapshot(
        bvid = "BV1chapters",
        cid = 200L,
        pageIndex = 0,
        cidCount = 1,
        pageTitle = "P1",
        videoTitle = "一小时彻底掌握 Jetpack Compose 渲染管线",
        videoDescription = "从组合、测量布局到绘制逐阶段拆解",
        positionMs = 30_000L,
        trackKey = "zh-CN",
        trackLabel = "中文（中国）",
        cues = cues,
        hasAlternateSubtitleTracks = false,
        hasOfficialSummary = false,
        dataAccountScope = "guest",
        durationMs = 600_000L,
    )

    @Test
    fun parsesStrictJsonChaptersAndNormalizesToContinuousViewPoints() {
        val raw = """
            ```json
            {
              "chapters": [
                {"from": 0, "to": 120, "title": "开场与问题背景", "detail": "为什么会掉帧"},
                {"from": 120, "title": "组合与稳定性", "detail": "Strong Skipping 机制"},
                {"from": "06:30", "to": "10:00", "title": "布局与绘制延迟读取"},
                {"from": 650, "to": 700, "title": "超出时长的无效章节"}
              ]
            }
            ```
        """.trimIndent()

        val chapters = parseAiGeneratedChapters(raw, durationSec = 600)
        assertEquals(3, chapters.size)
        assertEquals(AiGeneratedChapter(0, 120, "开场与问题背景", "为什么会掉帧"), chapters[0])
        assertEquals(AiGeneratedChapter(120, 390, "组合与稳定性", "Strong Skipping 机制"), chapters[1])
        assertEquals(AiGeneratedChapter(390, 600, "布局与绘制延迟读取", ""), chapters[2])

        val viewPoints = chapters.toAiViewPoints()
        assertTrue(hasAiGeneratedChapters(viewPoints))
        assertFalse(hasOfficialOrExternalChapters(viewPoints))
        assertEquals(AI_GENERATED_VIEW_POINT_TYPE, viewPoints.first().type)
        assertEquals(390_000L, viewPoints[2].fromMs)
        assertEquals(600_000L, viewPoints[2].toMs)
    }

    @Test
    fun parsesBiliUiTimelineBlockFromChatAnswer() {
        val raw = """
            这是为你整理的章节要点：
            ```bili-ui
            {
              "type": "timeline",
              "title": "视频要点时间轴",
              "items": [
                {"time": "00:00", "title": "核心结论速览", "detail": "先看最终效果"},
                {"time": "01:45", "title": "关键配置说明", "detail": "逐项演示"},
                {"time": "04:10", "title": "实测对比与总结", "detail": "数据汇总"}
              ]
            }
            ```
        """.trimIndent()

        val chapters = parseAiGeneratedChapters(raw, durationSec = 360)
        assertEquals(3, chapters.size)
        assertEquals(0, chapters[0].fromSec)
        assertEquals(105, chapters[0].toSec)
        assertEquals(105, chapters[1].fromSec)
        assertEquals(250, chapters[1].toSec)
        assertEquals(250, chapters[2].fromSec)
        assertEquals(360, chapters[2].toSec)
        assertEquals("关键配置说明", chapters[1].title)
    }

    @Test
    fun fallsBackToTimestampedMarkdownLinesAndDeduplicatesCloseTimestamps() {
        val raw = """
            - 00:00 开场介绍
            - 00:01 重复邻近时间点应忽略
            - [02:15 - 04:00] 实战演示
            - 04:00 总结与避坑指南
        """.trimIndent()

        val chapters = parseAiGeneratedChapters(raw, durationSec = 360)
        assertEquals(3, chapters.size)
        assertEquals(listOf(0, 135, 240), chapters.map { it.fromSec })
        assertEquals(listOf(135, 240, 360), chapters.map { it.toSec })
        assertEquals("实战演示", chapters[1].title)
    }

    @Test
    fun distinguishesOfficialAndAiGeneratedChapters() {
        val official = listOf(ViewPoint(content = "官方章节", from = 0, to = 60, type = 2))
        val ai = listOf(ViewPoint(content = "AI章节", from = 0, to = 60, type = AI_GENERATED_VIEW_POINT_TYPE))
        assertTrue(hasOfficialOrExternalChapters(official))
        assertFalse(hasAiGeneratedChapters(official))
        assertFalse(hasOfficialOrExternalChapters(ai))
        assertTrue(hasAiGeneratedChapters(ai))
    }

    @Test
    fun samplesLongSubtitlesEvenlyAcrossEntireDuration() {
        val cues = (0 until 240).map { i ->
            SubtitleCue(
                startMs = i * 5_000L,
                endMs = i * 5_000L + 4_000L,
                content = "第 $i 段讲解内容用于测试全片均匀采样是否同时覆盖片头中段与片尾。",
            )
        }
        val formatted = formatSubtitlesForChapterGeneration(cues, durationMs = 1_200_000L, maxChars = 1_200)
        assertTrue(formatted.contains("全片均匀采样"))
        assertTrue(formatted.contains("第 0 段"))
        assertTrue(formatted.contains("第 120 段") || formatted.contains("第 11"))
        assertTrue(formatted.contains("[19:") || formatted.contains("[18:"))
        assertTrue(formatted.length <= 1_250)
    }

    @Test
    fun prefersChineseSubtitleTrackForChapterGeneration() {
        val en = CompanionTrack("en", "English") { emptyList() }
        val zh = CompanionTrack("zh-CN", "中文（中国）") { emptyList() }
        val ja = CompanionTrack("ja", "日本語") { emptyList() }
        assertEquals("zh-CN", pickPreferredSubtitleTrack(listOf(en, zh, ja))?.key)
        assertEquals("en", pickPreferredSubtitleTrack(listOf(en, ja))?.key)
        assertNull(pickPreferredSubtitleTrack(emptyList()))
    }

    @Test
    fun parsesClockAndSecondTimestampsSafely() {
        assertEquals(0, parseTimestampStringToSeconds("00:00"))
        assertEquals(125, parseTimestampStringToSeconds("02:05"))
        assertEquals(3661, parseTimestampStringToSeconds("1:01:01"))
        assertEquals(90, parseTimestampStringToSeconds("90s"))
        assertNull(parseTimestampStringToSeconds("12:99"))
        assertNull(parseTimestampStringToSeconds("not-a-time"))
    }

    @Test
    fun sharesByteIdenticalSystemPromptBetweenChapterGenerationAndFreeChatForPromptCacheHit() {
        val cues = listOf(
            SubtitleCue(0L, 5_000L, "欢迎来到本期教程"),
            SubtitleCue(120_000L, 125_000L, "接下来看组合阶段的优化"),
        )
        val snapshot = sampleSnapshot(cues)
        val chapterMessages = buildAiChapterGenerationMessages(
            snapshot = snapshot,
            cues = cues,
            officialSummaryText = "00:00 概览",
            customSystemPrompt = "标题保持简洁",
        )
        val freeChatMessages = buildVideoFreeChatMessages(
            question = "这个视频核心讲什么？",
            history = emptyList(),
            snapshot = snapshot,
            attachVideoInfo = true,
            attachSubtitles = true,
            customSystemPrompt = "标题保持简洁",
        )

        assertEquals(2, chapterMessages.size)
        // 静态视频元信息与完整字幕全部位于 system 前缀，保证 Anthropic/OpenAI/DeepSeek/Gemini 跨功能共享前缀缓存
        assertEquals(freeChatMessages.first().content, chapterMessages.first().content)
        assertTrue(chapterMessages[0].content.contains("一小时彻底掌握 Jetpack Compose 渲染管线"))
        assertTrue(chapterMessages[0].content.contains("[02:00] 接下来看组合阶段的优化"))
        assertFalse(chapterMessages[1].content.contains("[02:00] 接下来看组合阶段的优化"))
        assertTrue(chapterMessages[1].content.contains("JSON"))
        assertTrue(chapterMessages[1].content.contains("00:00 概览"))
    }

    @Test
    fun capsReasoningEffortAndOutputBudgetForStructuredChapterGeneration() {
        val openAiEffort = resolveChapterGenerationReasoningEffort(
            provider = AiModelProvider.OPEN_AI,
            endpoint = AiModelProvider.OPEN_AI.endpoint,
            model = "gpt-5.4-mini",
            configuredEffort = AiReasoningEffort.HIGH,
        )
        assertTrue(openAiEffort == AiReasoningEffort.OFF || openAiEffort == AiReasoningEffort.LOW)
        assertEquals(1_536, resolveChapterGenerationMaxOutputTokens(null, AiReasoningEffort.OFF))
        assertEquals(3_072, resolveChapterGenerationMaxOutputTokens(null, AiReasoningEffort.AUTO))
        assertEquals(1_024, resolveChapterGenerationMaxOutputTokens(1_024, AiReasoningEffort.OFF))
    }

    @Test
    fun memoryChapterCacheIsolatesAccountsAndGenerations() {
        AiChapterCacheStore.clearForTest()
        val keyA = AiChapterCacheKey("BV1same", 10L, "uid:1", 1L)
        val keyB = AiChapterCacheKey("BV1same", 10L, "uid:2", 1L)
        val keyNextGen = AiChapterCacheKey("BV1same", 10L, "uid:1", 2L)
        val chapters = listOf(ViewPoint(content = "开篇", from = 0, to = 60, type = AI_GENERATED_VIEW_POINT_TYPE))

        AiChapterCacheStore.putCachedMemoryOnly(keyA, chapters, "基于视频字幕生成")
        assertEquals(chapters, AiChapterCacheStore.peekMemory(keyA)?.chapters)
        assertNull(AiChapterCacheStore.peekMemory(keyB))
        assertNull(AiChapterCacheStore.peekMemory(keyNextGen))
        AiChapterCacheStore.clearForTest()
    }
}
