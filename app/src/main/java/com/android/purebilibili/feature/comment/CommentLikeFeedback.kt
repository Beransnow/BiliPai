package com.android.purebilibili.feature.comment

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.android.purebilibili.R
import com.android.purebilibili.core.store.SettingsManager
import com.android.purebilibili.core.ui.AppStatusPillBus
import com.android.purebilibili.core.ui.AppStatusPillKind

/** 失败始终提示；点赞/取消点赞成功默认随反馈胶囊开关展示顶部动态胶囊。 */
internal fun shouldShowLikeFeedbackMessage(
    success: Boolean,
    bannerEnabled: Boolean,
): Boolean = !success || bannerEnabled

internal fun resolveLikeFeedbackPillKind(
    message: String,
    success: Boolean? = null,
    liked: Boolean? = null,
): AppStatusPillKind {
    if (success == false) return AppStatusPillKind.ERROR
    if (liked == true) return AppStatusPillKind.LIKED
    if (liked == false) return AppStatusPillKind.UNLIKED
    val inferred = AppStatusPillBus.inferKind(message)
    if (inferred == AppStatusPillKind.ERROR ||
        inferred == AppStatusPillKind.WARNING ||
        inferred == AppStatusPillKind.LIKED ||
        inferred == AppStatusPillKind.UNLIKED ||
        inferred == AppStatusPillKind.DISLIKED ||
        inferred == AppStatusPillKind.UNDISLIKED
    ) {
        return inferred
    }
    val lower = message.lowercase()
    return if (message.contains("取消") || lower.contains("unlike") || lower.contains("cancel")) {
        AppStatusPillKind.UNLIKED
    } else {
        AppStatusPillKind.LIKED
    }
}

@Composable
internal fun rememberCommentLikeFeedback(): (Boolean) -> Unit {
    val context = LocalContext.current
    return { liked ->
        if (shouldShowLikeFeedbackMessage(success = true, bannerEnabled = SettingsManager.isLikeFeedbackBannerEnabledSync(context))) {
            val message = context.getString(if (liked) R.string.w10b_liked else R.string.w10b_unliked)
            AppStatusPillBus.showOrToast(
                context = context,
                message = message,
                kind = resolveLikeFeedbackPillKind(message = message, success = true, liked = liked),
                replaceKey = "like_feedback",
            )
        }
    }
}

@Composable
internal fun rememberCommentLikeAction(request: (Long, (Boolean) -> Unit) -> Unit): (Long) -> Unit {
    val onConfirmed = rememberCommentLikeFeedback()
    return { rpid -> request(rpid, onConfirmed) }
}

@Composable
internal fun rememberDynamicCommentLikeAction(request: (Long, (Boolean, String) -> Unit) -> Unit): (Long) -> Unit {
    val context = LocalContext.current
    return { rpid ->
        request(rpid) { success, message ->
            if (message.isNotBlank() && shouldShowLikeFeedbackMessage(
                    success = success,
                    bannerEnabled = SettingsManager.isLikeFeedbackBannerEnabledSync(context),
                )
            ) {
                AppStatusPillBus.showOrToast(
                    context = context,
                    message = message,
                    kind = resolveLikeFeedbackPillKind(message = message, success = success),
                    replaceKey = "like_feedback",
                )
            }
        }
    }
}
