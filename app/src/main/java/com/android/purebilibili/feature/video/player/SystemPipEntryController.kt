package com.android.purebilibili.feature.video.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import com.android.purebilibili.R
import com.android.purebilibili.core.ui.AppAlertDialog
import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.AppDialogAction
import com.android.purebilibili.core.ui.components.AppText
import com.android.purebilibili.core.util.Logger
import com.android.purebilibili.core.util.isPictureInPicturePermissionGranted
import com.android.purebilibili.core.util.openPictureInPictureSettings
import com.android.purebilibili.core.util.resolveSafeAndroidPipRational

internal enum class SystemPipEntryResult {
    ENTERED,
    ALREADY_IN_PIP,
    UNSUPPORTED_DEVICE,
    PERMISSION_DENIED,
    UNSUPPORTED_PARAMS,
    TEMPORARILY_UNAVAILABLE,
}

internal fun resolveSystemPipFailureResult(
    permissionGranted: Boolean,
): SystemPipEntryResult = if (permissionGranted) {
    SystemPipEntryResult.TEMPORARILY_UNAVAILABLE
} else {
    SystemPipEntryResult.PERMISSION_DENIED
}

internal fun requestSystemPictureInPicture(
    activity: Activity?,
    context: Context,
    miniPlayerManager: MiniPlayerManager?,
    player: Player?,
    videoWidth: Int = player?.videoSize?.width ?: 0,
    videoHeight: Int = player?.videoSize?.height ?: 0,
    pixelWidthHeightRatio: Float = player?.videoSize?.pixelWidthHeightRatio ?: 1f,
    fallbackPortrait: Boolean = false,
    sourceRectHint: Rect? = null,
    autoEnterEnabled: Boolean? = null,
    isLiveMode: Boolean? = null,
    title: String? = null,
    subtitle: String? = null,
    onBeforeEnter: (() -> Unit)? = null,
): SystemPipEntryResult {
    val hostActivity = activity ?: return SystemPipEntryResult.TEMPORARILY_UNAVAILABLE
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
        !hostActivity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    ) {
        return SystemPipEntryResult.UNSUPPORTED_DEVICE
    }
    if (hostActivity.isInPictureInPictureMode) {
        return SystemPipEntryResult.ALREADY_IN_PIP
    }

    val mini = miniPlayerManager ?: MiniPlayerManager.getInstance(context)
    val effectiveLiveMode = isLiveMode ?: mini.isLiveMode
    val effectiveTitle = title ?: mini.currentTitle
    val effectiveSubtitle = subtitle ?: mini.currentOwner
    return try {
        val paramsBuilder = PictureInPictureParams.Builder()
            .setAspectRatio(
                resolveSafeAndroidPipRational(
                    videoWidth = videoWidth,
                    videoHeight = videoHeight,
                    pixelWidthHeightRatio = pixelWidthHeightRatio,
                    fallbackPortrait = fallbackPortrait,
                )
            )
            .setActions(buildPipPlaybackRemoteActions(context, player, isLiveMode = effectiveLiveMode))
            .applyPipPresentationMetadata(title = effectiveTitle, subtitle = effectiveSubtitle)
        sourceRectHint?.takeUnless { it.isEmpty }?.let(paramsBuilder::setSourceRectHint)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            autoEnterEnabled?.let(paramsBuilder::setAutoEnterEnabled)
            paramsBuilder.setSeamlessResizeEnabled(true)
        }

        onBeforeEnter?.invoke()
        mini.updatePlaybackRoutePipRequest(true)
        if (hostActivity.enterPictureInPictureMode(paramsBuilder.build())) {
            SystemPipEntryResult.ENTERED
        } else {
            mini.updatePlaybackRoutePipRequest(false)
            resolveSystemPipFailureResult(isPictureInPicturePermissionGranted(context))
        }
    } catch (error: IllegalStateException) {
        mini.updatePlaybackRoutePipRequest(false)
        Logger.w("SystemPipEntry", "enterPictureInPictureMode IllegalStateException: ${error.message}")
        resolveSystemPipFailureResult(isPictureInPicturePermissionGranted(context))
    } catch (error: IllegalArgumentException) {
        mini.updatePlaybackRoutePipRequest(false)
        Logger.w("SystemPipEntry", "enterPictureInPictureMode IllegalArgumentException: ${error.message}")
        SystemPipEntryResult.UNSUPPORTED_PARAMS
    } catch (error: SecurityException) {
        mini.updatePlaybackRoutePipRequest(false)
        Logger.w("SystemPipEntry", "enterPictureInPictureMode SecurityException: ${error.message}")
        resolveSystemPipFailureResult(isPictureInPicturePermissionGranted(context))
    }
}

internal fun handleSystemPipEntryFailure(
    result: SystemPipEntryResult,
    context: Context,
    onShowPermissionDialog: () -> Unit,
    onShowFeedback: (String) -> Unit,
) {
    when (result) {
        SystemPipEntryResult.ENTERED,
        SystemPipEntryResult.ALREADY_IN_PIP -> Unit
        SystemPipEntryResult.PERMISSION_DENIED -> onShowPermissionDialog()
        SystemPipEntryResult.UNSUPPORTED_DEVICE -> {
            onShowFeedback(context.getString(R.string.w10v_pip_unsupported))
        }
        SystemPipEntryResult.UNSUPPORTED_PARAMS -> {
            onShowFeedback(context.getString(R.string.w10v_pip_params_unsupported))
        }
        SystemPipEntryResult.TEMPORARILY_UNAVAILABLE -> {
            onShowFeedback(context.getString(R.string.w10v_pip_temp_unavail))
        }
    }
}

@Composable
internal fun SystemPipPermissionDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val context = LocalContext.current
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            AppText(
                context.getString(R.string.pb_pip_perm_title),
                color = AppContentColors.primaryText(),
            )
        },
        text = {
            AppText(
                context.getString(R.string.pb_pip_perm_message),
                color = AppContentColors.secondaryText(),
            )
        },
        confirmButton = {
            AppDialogAction(
                onClick = {
                    onDismiss()
                    openPictureInPictureSettings(context)
                },
            ) {
                AppText(context.getString(R.string.pb_pip_perm_go_settings))
            }
        },
        dismissButton = {
            AppDialogAction(onClick = onDismiss) {
                AppText(
                    context.getString(R.string.pb_pip_perm_later),
                    color = AppContentColors.secondaryText(),
                )
            }
        },
    )
}
