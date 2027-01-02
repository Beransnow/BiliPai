package com.android.purebilibili.core.util

import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val DEFAULT_MIN_SYSTEM_BRIGHTNESS = 1
private const val DEFAULT_MAX_SYSTEM_BRIGHTNESS = 255
private const val KEY_SCREEN_BRIGHTNESS_FLOAT = "screen_brightness_float"

// AOSP BrightnessUtils (API 28+) HLG perceptual curve constants used by Android's system brightness slider.
private const val BRIGHTNESS_GAMMA_R = 0.5f
private const val BRIGHTNESS_GAMMA_A = 0.17883277f
private const val BRIGHTNESS_GAMMA_B = 0.28466892f
private const val BRIGHTNESS_GAMMA_C = 0.55991073f

internal fun convertLinearToPerceptualBrightness(linearFraction: Float): Float {
    if (!linearFraction.isFinite()) return 0.5f
    val clamped = linearFraction.coerceIn(0f, 1f)
    if (clamped <= 0f) return 0f
    if (clamped >= 1f) return 1f
    val scaled = clamped * 12f
    val gamma = if (scaled <= 1f) {
        sqrt(scaled) * BRIGHTNESS_GAMMA_R
    } else {
        BRIGHTNESS_GAMMA_A * ln(scaled - BRIGHTNESS_GAMMA_B) + BRIGHTNESS_GAMMA_C
    }
    return gamma.coerceIn(0f, 1f)
}

internal fun convertPerceptualToLinearBrightness(perceptualFraction: Float): Float {
    if (!perceptualFraction.isFinite()) return 0.5f
    val clamped = perceptualFraction.coerceIn(0f, 1f)
    if (clamped <= 0f) return 0f
    if (clamped >= 1f) return 1f
    val scaled = if (clamped <= BRIGHTNESS_GAMMA_R) {
        val ratio = clamped / BRIGHTNESS_GAMMA_R
        ratio * ratio
    } else {
        exp((clamped - BRIGHTNESS_GAMMA_C) / BRIGHTNESS_GAMMA_A) + BRIGHTNESS_GAMMA_B
    }
    return (scaled / 12f).coerceIn(0f, 1f)
}

internal fun linearBrightnessToSliderFraction(
    linearFraction: Float,
    usePerceptualCurve: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
): Float {
    if (!linearFraction.isFinite()) return 0.5f
    val clamped = linearFraction.coerceIn(0f, 1f)
    return if (usePerceptualCurve) {
        convertLinearToPerceptualBrightness(clamped)
    } else {
        clamped
    }
}

internal fun sliderFractionToLinearBrightness(
    sliderFraction: Float,
    usePerceptualCurve: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
): Float {
    if (!sliderFraction.isFinite()) return 0.5f
    val clamped = sliderFraction.coerceIn(0f, 1f)
    return if (usePerceptualCurve) {
        convertPerceptualToLinearBrightness(clamped)
    } else {
        clamped
    }
}

internal data class SystemBrightnessRange(
    val min: Int,
    val max: Int,
)

internal fun resolveSystemBrightnessRange(
    configuredMin: Int?,
    configuredMax: Int?,
    observedValue: Int? = null,
): SystemBrightnessRange {
    val safeMin = (configuredMin ?: DEFAULT_MIN_SYSTEM_BRIGHTNESS).coerceAtLeast(1)
    val baseMax = (configuredMax ?: DEFAULT_MAX_SYSTEM_BRIGHTNESS)
        .takeIf { it > safeMin }
        ?: DEFAULT_MAX_SYSTEM_BRIGHTNESS.coerceAtLeast(safeMin + 1)
    val effectiveMax = if (observedValue != null && observedValue > baseMax) {
        observedValue
    } else {
        baseMax
    }
    return SystemBrightnessRange(min = safeMin, max = effectiveMax)
}

internal fun normalizeSystemBrightness(
    rawValue: Int,
    range: SystemBrightnessRange,
): Float {
    val span = (range.max - range.min).coerceAtLeast(1)
    return ((rawValue - range.min).toFloat() / span.toFloat()).coerceIn(0f, 1f)
}

internal fun denormalizeSystemBrightness(
    fraction: Float,
    range: SystemBrightnessRange,
): Int {
    val clamped = fraction.coerceIn(0f, 1f)
    val span = (range.max - range.min).coerceAtLeast(1)
    return (range.min + clamped * span).roundToInt().coerceIn(range.min, range.max)
}

enum class SystemBrightnessWriteStatus {
    SUCCESS,
    PERMISSION_DENIED,
    WRITE_FAILED,
}

internal fun shouldClearWindowBrightnessOverrideAfterSystemWrite(
    status: SystemBrightnessWriteStatus,
): Boolean = status == SystemBrightnessWriteStatus.SUCCESS

object SystemBrightnessController {

    private const val TAG = "SystemBrightness"

    private val configuredRange: SystemBrightnessRange by lazy {
        val systemResources = Resources.getSystem()
        val minResId = systemResources.getIdentifier(
            "config_screenBrightnessSettingMinimum",
            "integer",
            "android",
        )
        val maxResId = systemResources.getIdentifier(
            "config_screenBrightnessSettingMaximum",
            "integer",
            "android",
        )
        val configuredMin = if (minResId != 0) {
            runCatching { systemResources.getInteger(minResId) }.getOrNull()
        } else {
            null
        }
        val configuredMax = if (maxResId != 0) {
            runCatching { systemResources.getInteger(maxResId) }.getOrNull()
        } else {
            null
        }
        resolveSystemBrightnessRange(
            configuredMin = configuredMin,
            configuredMax = configuredMax,
        )
    }

    fun linearToSliderFraction(linearFraction: Float): Float =
        linearBrightnessToSliderFraction(linearFraction)

    fun sliderToWindowBrightness(sliderFraction: Float): Float =
        sliderFractionToLinearBrightness(sliderFraction).coerceIn(0f, 1f)

    fun readWindowOrSystemBrightnessFraction(
        context: Context,
        windowBrightness: Float,
        fallback: Float = 0.5f,
    ): Float {
        if (windowBrightness >= 0f && windowBrightness.isFinite()) {
            return linearBrightnessToSliderFraction(windowBrightness)
        }
        return readSystemBrightnessFraction(context, fallback)
    }

    fun readSystemBrightnessFraction(
        context: Context,
        fallback: Float = 0.5f,
    ): Float {
        val resolver = context.contentResolver
        val floatBrightness = runCatching {
            Settings.System.getFloat(resolver, KEY_SCREEN_BRIGHTNESS_FLOAT)
        }.getOrNull()
        if (floatBrightness != null && floatBrightness.isFinite() && floatBrightness in 0f..1f) {
            return linearBrightnessToSliderFraction(floatBrightness)
        }
        return runCatching {
            val rawValue = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
            val range = resolveSystemBrightnessRange(
                configuredMin = configuredRange.min,
                configuredMax = configuredRange.max,
                observedValue = rawValue,
            )
            linearBrightnessToSliderFraction(normalizeSystemBrightness(rawValue, range))
        }.getOrDefault(fallback)
    }

    fun clearWindowBrightnessOverride(window: Window?) {
        val layoutParams = window?.attributes ?: return
        if (layoutParams.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
            layoutParams.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = layoutParams
        }
    }

    fun writeSystemBrightnessFraction(
        context: Context,
        fraction: Float,
    ): Boolean = writeSystemBrightnessFractionWithStatus(context, fraction) == SystemBrightnessWriteStatus.SUCCESS

    fun writeSystemBrightnessFractionWithStatus(
        context: Context,
        fraction: Float,
    ): SystemBrightnessWriteStatus {
        if (!Settings.System.canWrite(context)) return SystemBrightnessWriteStatus.PERMISSION_DENIED
        val clampedSlider = fraction.coerceIn(0f, 1f)
        val linearBrightness = sliderFractionToLinearBrightness(clampedSlider)
        val resolver = context.contentResolver
        return try {
            val currentMode = runCatching {
                Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
            }.getOrNull()
            if (currentMode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                )
            }
            val currentRaw = runCatching {
                Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
            }.getOrNull()
            val range = resolveSystemBrightnessRange(
                configuredMin = configuredRange.min,
                configuredMax = configuredRange.max,
                observedValue = currentRaw,
            )
            val targetValue = denormalizeSystemBrightness(linearBrightness, range)
            val intWritten = Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS,
                targetValue,
            )
            val floatWritten = runCatching {
                Settings.System.putFloat(resolver, KEY_SCREEN_BRIGHTNESS_FLOAT, linearBrightness)
            }.getOrDefault(false)
            if (intWritten || floatWritten) {
                SystemBrightnessWriteStatus.SUCCESS
            } else {
                Logger.w(
                    TAG,
                    "writeSystemBrightnessFraction returned false (target=$targetValue, linear=$linearBrightness, slider=$clampedSlider)",
                )
                SystemBrightnessWriteStatus.WRITE_FAILED
            }
        } catch (error: SecurityException) {
            Logger.w(TAG, "writeSystemBrightnessFraction denied by system", error)
            SystemBrightnessWriteStatus.PERMISSION_DENIED
        } catch (error: Throwable) {
            Logger.w(TAG, "writeSystemBrightnessFraction failed", error)
            SystemBrightnessWriteStatus.WRITE_FAILED
        }
    }
}
