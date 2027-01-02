package com.android.purebilibili.core.ui.components

import androidx.compose.ui.graphics.GraphicsLayerScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppLiquidGlassBackToTopTransformTest {

    @Test
    fun applyBackToTopBackdropTransformComposesElasticAndDragScale() {
        val scope = GraphicsLayerScope()
        val elasticBlock: GraphicsLayerScope.() -> Unit = {
            translationX = 6f
            translationY = -4f
            scaleX = 1.08f
            scaleY = 1.12f
        }

        scope.applyBackToTopBackdropTransform(
            elasticLayerBlock = elasticBlock,
            dragScale = 1.15f,
            dragAlpha = 0.88f,
        )

        assertEquals(6f, scope.translationX, 0.0001f)
        assertEquals(-4f, scope.translationY, 0.0001f)
        assertEquals(1.08f * 1.15f, scope.scaleX, 0.0001f)
        assertEquals(1.12f * 1.15f, scope.scaleY, 0.0001f)
        assertEquals(0.88f, scope.alpha, 0.0001f)
    }

    @Test
    fun resolveBackToTopDragBoundsLeavesMarginInsideViewport() {
        val bounds = resolveBackToTopDragBoundsPx(
            screenWidthPx = 1080f,
            screenHeightPx = 2400f,
            density = 3f,
        )

        assertEquals(-(1080f - 240f), bounds.minX, 0.0001f)
        assertEquals(12f, bounds.maxX, 0.0001f)
        assertEquals(-(2400f * 0.72f), bounds.minY, 0.0001f)
        assertEquals(48f, bounds.maxY, 0.0001f)
        assertTrue(bounds.minX < bounds.maxX)
        assertTrue(bounds.minY < bounds.maxY)
    }

    @Test
    fun resolveBackToTopDragBoundsDoesNotInvertOnVeryNarrowViewport() {
        val bounds = resolveBackToTopDragBoundsPx(
            screenWidthPx = 120f,
            screenHeightPx = 400f,
            density = 3f,
        )

        assertEquals(0f, bounds.minX, 0.0001f)
        assertTrue(bounds.minX <= bounds.maxX)
        assertTrue(bounds.minY <= bounds.maxY)
    }
}
