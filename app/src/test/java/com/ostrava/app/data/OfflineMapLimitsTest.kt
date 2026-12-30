package com.ostrava.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMapLimitsTest {

    @Test
    fun countsEveryZoomInTheOfflinePyramid() {
        assertEquals(
            5L,
            OfflineMapLimits.estimateTileCount(
                north = 85.0,
                east = 180.0,
                south = -85.0,
                west = -180.0,
                minZoom = 0,
                maxZoom = 1,
            ),
        )
    }

    @Test
    fun rejectsWorldScaleHighZoomDownloadsAgainstProviderLimit() {
        val tileCount = OfflineMapLimits.estimateTileCount(
            north = 85.0,
            east = 180.0,
            south = -85.0,
            west = -180.0,
            minZoom = 0,
            maxZoom = 6,
        )

        assertTrue(tileCount > OfflineMapLimits.MAX_TILES)
    }

    @Test
    fun countsAreasCrossingTheAntimeridian() {
        val tileCount = OfflineMapLimits.estimateTileCount(
            north = 10.0,
            east = -170.0,
            south = -10.0,
            west = 170.0,
            minZoom = 1,
            maxZoom = 1,
        )

        assertEquals(4L, tileCount)
    }
}
