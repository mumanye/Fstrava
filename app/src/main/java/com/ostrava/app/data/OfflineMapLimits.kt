package com.ostrava.app.data

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan
import kotlin.math.PI

internal object OfflineMapLimits {
    const val MAX_TILES = 3_000L
    const val MAX_BYTES = 50_000_000L

    fun estimateTileCount(
        north: Double,
        east: Double,
        south: Double,
        west: Double,
        minZoom: Int,
        maxZoom: Int,
    ): Long {
        require(north in -90.0..90.0 && south in -90.0..90.0 && north >= south)
        require(east in -180.0..180.0 && west in -180.0..180.0)
        require(minZoom >= 0 && maxZoom >= minZoom && maxZoom <= 22)

        return (minZoom..maxZoom).sumOf { zoom ->
            val tileCountPerAxis = 1 shl zoom
            val westTile = xTile(west, tileCountPerAxis)
            val eastTile = xTile(east, tileCountPerAxis)
            val xTileCount = if (west <= east) {
                eastTile - westTile + 1
            } else {
                tileCountPerAxis - westTile + eastTile + 1
            }
            val northTile = yTile(north, tileCountPerAxis)
            val southTile = yTile(south, tileCountPerAxis)
            xTileCount.toLong() * (southTile - northTile + 1)
        }
    }

    private fun xTile(longitude: Double, tilesPerAxis: Int): Int =
        floor((longitude + 180.0) / 360.0 * tilesPerAxis)
            .toInt()
            .coerceIn(0, tilesPerAxis - 1)

    private fun yTile(latitude: Double, tilesPerAxis: Int): Int {
        val radians = Math.toRadians(latitude.coerceIn(-85.05112878, 85.05112878))
        val mercatorY = (1.0 - ln(tan(radians) + 1.0 / cos(radians)) / PI) / 2.0
        return floor(mercatorY * tilesPerAxis).toInt().coerceIn(0, tilesPerAxis - 1)
    }
}
