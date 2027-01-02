package com.android.purebilibili.feature.video.ui.components

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.purebilibili.core.store.SettingsManager

internal enum class PlayerPipEntryAction {
    SystemPip,
    InAppMini,
}

internal val LocalPlayerPipEntryAction = staticCompositionLocalOf {
    PlayerPipEntryAction.SystemPip
}

internal fun resolvePlayerPipEntryAction(
    mode: SettingsManager.MiniPlayerMode,
    systemPipSupported: Boolean,
    stopPlaybackOnExit: Boolean = false,
    backgroundPlaybackEnabled: Boolean = true,
    supportsInAppMini: Boolean = true,
): PlayerPipEntryAction {
    if (!supportsInAppMini) {
        return PlayerPipEntryAction.SystemPip
    }
    return if (backgroundPlaybackEnabled && systemPipSupported && mode.supportsSystemPip) {
        PlayerPipEntryAction.SystemPip
    } else {
        PlayerPipEntryAction.InAppMini
    }
}

@Composable
internal fun rememberPlayerPipEntryAction(
    supportsInAppMini: Boolean = true,
): PlayerPipEntryAction {
    val context = LocalContext.current
    val miniPlayerMode by remember(context) {
        SettingsManager.getMiniPlayerMode(context)
    }.collectAsStateWithLifecycle(
        initialValue = remember(context) { SettingsManager.getMiniPlayerModeSync(context) },
    )
    val effectiveBackgroundPlayback by remember(context) {
        SettingsManager.effectiveBackgroundPlayback(context)
    }.collectAsStateWithLifecycle(
        initialValue = remember(context) {
            SettingsManager.getBackgroundPlaybackEnabledSync(context)
        },
    )
    val systemPipSupported = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }
    return remember(miniPlayerMode, effectiveBackgroundPlayback, systemPipSupported, supportsInAppMini) {
        resolvePlayerPipEntryAction(
            mode = miniPlayerMode,
            systemPipSupported = systemPipSupported,
            backgroundPlaybackEnabled = effectiveBackgroundPlayback,
            supportsInAppMini = supportsInAppMini,
        )
    }
}
