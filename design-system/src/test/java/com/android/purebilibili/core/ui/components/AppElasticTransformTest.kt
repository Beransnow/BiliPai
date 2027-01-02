package com.android.purebilibili.core.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppElasticTransformTest {

    @Test
    fun extremeDragOnRegularControlSmoothlySaturatesWithinMaxStretch() {
        val size = Size(144f, 144f) // 48dp @ 3x
        val expansionPx = 12f // 4dp @ 3x

        val mild = resolveAppElasticTransform(
            size = size,
            press = 1f,
            drag = Offset(0f, 72f),
            expansionPx = expansionPx,
        )
        val medium = resolveAppElasticTransform(
            size = size,
            press = 1f,
            drag = Offset(0f, 360f),
            expansionPx = expansionPx,
        )
        val extreme = resolveAppElasticTransform(
            size = size,
            press = 1f,
            drag = Offset(0f, 1600f),
            expansionPx = expansionPx,
        )

        val expectedBase = 1f + expansionPx / size.height
        assertEquals(expectedBase, mild.baseScale, 0.0001f)
        assertTrue(mild.scaleY > expectedBase + 0.03f, "mild drag should stay responsive: ${mild.scaleY}")
        assertTrue(medium.scaleY > mild.scaleY, "stretch should increase monotonically")
        assertTrue(extreme.scaleY >= medium.scaleY, "extreme drag should remain monotonic")
        assertTrue(
            extreme.scaleY <= expectedBase + APP_ELASTIC_MAX_DRAG_STRETCH + 0.0001f,
            "extreme vertical stretch must stay bounded: ${extreme.scaleY}",
        )
        assertEquals(expectedBase, extreme.scaleX, 0.0001f)
    }

    @Test
    fun regularControlTranslationStaysWithinQuarterShortSide() {
        val size = Size(144f, 144f)
        val extreme = resolveAppElasticTransform(
            size = size,
            press = 1f,
            drag = Offset(4000f, -4000f),
            expansionPx = 12f,
        )
        val limit = size.minDimension * 0.25f
        assertTrue(extreme.translation.x in -limit..limit, "x=${extreme.translation.x}, limit=$limit")
        assertTrue(extreme.translation.y in -limit..limit, "y=${extreme.translation.y}, limit=$limit")
    }

    @Test
    fun popupNormalizeToShortSideKeepsBoundedScaleAndTranslation() {
        val size = Size(720f, 900f)
        val expansionPx = appPopupElasticExpansionPx(size.minDimension, 12f)
        val transform = resolveAppElasticTransform(
            size = size,
            press = 1f,
            drag = Offset(600f, 0f),
            expansionPx = expansionPx,
            normalizeToShortSide = true,
            dragReferencePx = 120f,
        )
        val expectedBase = 1f + expansionPx / size.minDimension
        assertEquals(expectedBase, transform.baseScale, 0.0001f)
        assertTrue(transform.scaleX > expectedBase)
        assertTrue(transform.translation.x <= size.minDimension * 0.25f)
    }
}
