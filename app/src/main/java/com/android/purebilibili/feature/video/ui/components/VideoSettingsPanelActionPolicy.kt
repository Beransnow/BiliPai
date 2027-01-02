package com.android.purebilibili.feature.video.ui.components

data class VideoSettingsPanelActionPolicy(
    val rowItemSpacingDp: Int,
    val pillHeightDp: Int,
    val pillMinWidthDp: Int,
    val pillHorizontalPaddingDp: Int,
    val pillIconSizeDp: Int
)

fun resolveVideoSettingsPanelActionPolicy(
    widthDp: Int,
): VideoSettingsPanelActionPolicy {
    val basePolicy = when {
        widthDp >= 840 -> VideoSettingsPanelActionPolicy(
            rowItemSpacingDp = 12,
            pillHeightDp = 50,
            pillMinWidthDp = 136,
            pillHorizontalPaddingDp = 16,
            pillIconSizeDp = 19
        )
        widthDp >= 600 -> VideoSettingsPanelActionPolicy(
            rowItemSpacingDp = 12,
            pillHeightDp = 48,
            pillMinWidthDp = 126,
            pillHorizontalPaddingDp = 16,
            pillIconSizeDp = 18
        )
        else -> VideoSettingsPanelActionPolicy(
            rowItemSpacingDp = 10,
            pillHeightDp = 46,
            pillMinWidthDp = 116,
            pillHorizontalPaddingDp = 14,
            pillIconSizeDp = 18
        )
    }
    return basePolicy
}

/**
 * 横屏右侧/玻璃设置面板的紧凑操作胶囊规格：
 * 按实际面板宽度而不是整机横屏宽度计算，避免 360~420dp 的侧面板被误判为超大平板而出现巨型按钮与右侧硬裁切。
 */
internal fun resolveLandscapePlayerActionPillPolicy(
    panelWidthDp: Int,
): VideoSettingsPanelActionPolicy {
    return if (panelWidthDp >= 440) {
        VideoSettingsPanelActionPolicy(
            rowItemSpacingDp = 8,
            pillHeightDp = 40,
            pillMinWidthDp = 0,
            pillHorizontalPaddingDp = 14,
            pillIconSizeDp = 16,
        )
    } else {
        VideoSettingsPanelActionPolicy(
            rowItemSpacingDp = 8,
            pillHeightDp = 38,
            pillMinWidthDp = 0,
            pillHorizontalPaddingDp = 12,
            pillIconSizeDp = 16,
        )
    }
}
