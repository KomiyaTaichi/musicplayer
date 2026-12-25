package com.example

import com.example.ui.components.computeDragTargetItemIndex
import com.example.ui.components.computeGridItemsPerRow
import com.example.ui.components.computeScrollbarThumbMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FastScrollbarTest {

    @Test
    fun computeScrollbarThumbMetrics_returnsNullWhenListFitsInViewport() {
        assertNull(
            computeScrollbarThumbMetrics(
                trackHeightPx = 1000f,
                minThumbHeightPx = 88f,
                totalItems = 5,
                visibleItemCount = 8,
                firstVisibleItemIndex = 0,
                firstVisibleItemFraction = 0f,
            ),
        )
        assertNull(
            computeScrollbarThumbMetrics(
                trackHeightPx = 0f,
                minThumbHeightPx = 88f,
                totalItems = 100,
                visibleItemCount = 10,
                firstVisibleItemIndex = 0,
                firstVisibleItemFraction = 0f,
            ),
        )
    }

    @Test
    fun computeScrollbarThumbMetrics_tracksStartMiddleEndAndEnforcesMinThumbHeight() {
        val start = computeScrollbarThumbMetrics(
            trackHeightPx = 1000f,
            minThumbHeightPx = 80f,
            totalItems = 200,
            visibleItemCount = 10,
            firstVisibleItemIndex = 0,
            firstVisibleItemFraction = 0f,
        )
        assertNotNull(start)
        assertEquals(80f, start!!.thumbHeightPx, 0.01f)
        assertEquals(0f, start.thumbOffsetPx, 0.01f)
        assertEquals(920f, start.maxThumbOffsetPx, 0.01f)

        val end = computeScrollbarThumbMetrics(
            trackHeightPx = 1000f,
            minThumbHeightPx = 80f,
            totalItems = 200,
            visibleItemCount = 10,
            firstVisibleItemIndex = 190,
            firstVisibleItemFraction = 0f,
        )
        assertNotNull(end)
        assertEquals(920f, end!!.thumbOffsetPx, 0.01f)

        val mid = computeScrollbarThumbMetrics(
            trackHeightPx = 1000f,
            minThumbHeightPx = 80f,
            totalItems = 100,
            visibleItemCount = 10,
            firstVisibleItemIndex = 45,
            firstVisibleItemFraction = 0f,
        )
        assertNotNull(mid)
        assertEquals(100f, mid!!.thumbHeightPx, 0.01f)
        assertEquals(450f, mid.thumbOffsetPx, 0.01f)
    }

    @Test
    fun computeDragTargetItemIndex_clampsToValidRange() {
        assertEquals(0, computeDragTargetItemIndex(-0.5f, totalItems = 50, visibleItemCount = 10))
        assertEquals(0, computeDragTargetItemIndex(0f, totalItems = 50, visibleItemCount = 10))
        assertEquals(20, computeDragTargetItemIndex(0.5f, totalItems = 50, visibleItemCount = 10))
        assertEquals(40, computeDragTargetItemIndex(1f, totalItems = 50, visibleItemCount = 10))
        assertEquals(40, computeDragTargetItemIndex(1.8f, totalItems = 50, visibleItemCount = 10))
        assertEquals(0, computeDragTargetItemIndex(0.5f, totalItems = 0, visibleItemCount = 10))
    }

    @Test
    fun computeGridItemsPerRow_countsFirstVisibleRow() {
        assertEquals(2, computeGridItemsPerRow(listOf(0, 0, 1, 1, 2, 2)))
        assertEquals(3, computeGridItemsPerRow(listOf(1, 1, 1, 2, 2)))
        assertEquals(2, computeGridItemsPerRow(emptyList(), fallbackColumns = 2))
    }
}
