package com.ostrava.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class OfflineMapRegion(
    val id: Long,
    val name: String,
    val bounds: LatLngBounds? = null,
    val styleUrl: String? = null,
    val completedTileCount: Long = 0,
    val completedBytes: Long = 0,
    val progress: Float? = null,
    val isComplete: Boolean = false,
    val isDownloading: Boolean = false,
)

class OfflineMapRepository(context: Context) {

    private val appContext = context.applicationContext
    private val manager = OfflineManager.getInstance(appContext).apply {
        setOfflineMapboxTileCountLimit(Long.MAX_VALUE)
    }
    private val regionHandles = mutableMapOf<Long, OfflineRegion>()
    private val sizeLimitFailures = mutableSetOf<Long>()

    private val _regions = MutableStateFlow<List<OfflineMapRegion>>(emptyList())
    val regions: StateFlow<List<OfflineMapRegion>> = _regions.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun clearMessage() {
        _message.value = null
    }

    fun showMessage(message: String) {
        _message.value = message
    }

    fun refresh() {
        _message.value = null
        manager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                regionHandles.values.forEach { it.setObserver(null) }
                regionHandles.clear()
                sizeLimitFailures.clear()

                val loadedRegions = offlineRegions.orEmpty()
                _regions.value = loadedRegions.map { region ->
                    val name = regionName(region)
                    regionHandles[region.id] = region
                    observe(region, name)
                    regionInfo(region, name, null)
                }
                loadedRegions.forEach { region ->
                    region.getStatus(statusCallback(region, regionName(region)))
                }
            }

            override fun onError(error: String) {
                _message.value = "Couldn't load offline maps: $error"
            }
        })
    }

    fun download(
        bounds: LatLngBounds,
        styleUrl: String,
        minZoom: Int,
        maxZoom: Int,
        pixelRatio: Float,
    ) {
        val northEast = bounds.northEast
        val southWest = bounds.southWest
        val estimatedTiles = OfflineMapLimits.estimateTileCount(
            north = northEast.latitude,
            east = northEast.longitude,
            south = southWest.latitude,
            west = southWest.longitude,
            minZoom = minZoom,
            maxZoom = maxZoom,
        )
        if (estimatedTiles > OfflineMapLimits.MAX_TILES - TILE_ESTIMATE_BUFFER) {
            _message.value =
                "This view is too large to save within OpenFreeMap's 3,000-tile limit. Zoom in and try again."
            return
        }

        _message.value = null
        val name = "Offline area ${
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("MMM d, HH:mm:ss", Locale.getDefault()))
        }"
        val definition = OfflineTilePyramidRegionDefinition(
            styleUrl,
            bounds,
            minZoom.toDouble(),
            maxZoom.toDouble(),
            pixelRatio,
        )

        manager.createOfflineRegion(
            definition,
            name.toByteArray(Charsets.UTF_8),
            object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(offlineRegion: OfflineRegion) {
                    regionHandles[offlineRegion.id] = offlineRegion
                    updateRegion(OfflineMapRegion(offlineRegion.id, name, isDownloading = true))
                    observe(offlineRegion, name)
                    offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                    _message.value = "Saving $name for offline use."
                }

                override fun onError(error: String) {
                    _message.value = "Couldn't start offline map download: $error"
                }
            },
        )
    }

    fun delete(regionId: Long) {
        val region = regionHandles[regionId]
        if (region == null) {
            _message.value = "Couldn't find that offline map. Refresh the list and try again."
            refresh()
            return
        }

        region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        region.setObserver(null)
        region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
            override fun onDelete() {
                regionHandles.remove(regionId)
                sizeLimitFailures.remove(regionId)
                _regions.value = _regions.value.filterNot { it.id == regionId }
                _message.value = "Offline map deleted."
            }

            override fun onError(error: String) {
                _message.value = "Couldn't delete offline map: $error"
            }
        })
    }

    private fun observe(region: OfflineRegion, name: String) {
        region.setObserver(object : OfflineRegion.OfflineRegionObserver {
            override fun onStatusChanged(status: OfflineRegionStatus) {
                if (
                    status.completedTileCount > OfflineMapLimits.MAX_TILES ||
                    status.completedResourceSize > MAX_SAFE_DOWNLOAD_BYTES
                ) {
                    removeOversizedRegion(region, name)
                    return
                }

                updateRegion(regionInfo(region, name, status))
                if (status.isComplete) {
                    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                    region.setObserver(null)
                    _message.value = "$name is ready for offline use."
                }
            }

            override fun onError(error: OfflineRegionError) {
                _message.value = "Offline map download error: ${error.message}"
            }

            override fun mapboxTileCountLimitExceeded(limit: Long) {
                _message.value = "The map SDK stopped the download at its device tile limit ($limit)."
                region.setDownloadState(OfflineRegion.STATE_INACTIVE)
            }
        })
    }

    private fun statusCallback(
        region: OfflineRegion,
        name: String,
    ) = object : OfflineRegion.OfflineRegionStatusCallback {
        override fun onStatus(status: OfflineRegionStatus?) {
            if (status == null) {
                _message.value = "Couldn't read offline map status: status unavailable."
                return
            }
            updateRegion(regionInfo(region, name, status))
        }

        override fun onError(error: String?) {
            _message.value = "Couldn't read offline map status: ${error ?: "unknown error"}"
        }
    }

    private fun regionInfo(
        region: OfflineRegion,
        name: String,
        status: OfflineRegionStatus?,
    ): OfflineMapRegion {
        val tileDefinition = region.definition as? OfflineTilePyramidRegionDefinition
        val progress = if (
            status?.isRequiredResourceCountPrecise == true &&
            status.requiredResourceCount > 0
        ) {
            (status.completedResourceCount.toFloat() / status.requiredResourceCount).coerceIn(0f, 1f)
        } else {
            null
        }
        return OfflineMapRegion(
            id = region.id,
            name = name,
            bounds = tileDefinition?.bounds,
            styleUrl = tileDefinition?.styleURL,
            completedTileCount = status?.completedTileCount ?: 0,
            completedBytes = status?.completedResourceSize ?: 0,
            progress = progress,
            isComplete = status?.isComplete == true,
            isDownloading = status?.let {
                it.downloadState == OfflineRegion.STATE_ACTIVE && !it.isComplete
            } == true,
        )
    }

    private fun updateRegion(region: OfflineMapRegion) {
        _regions.value = (_regions.value.filterNot { it.id == region.id } + region)
            .sortedBy { it.name }
    }

    private fun removeOversizedRegion(region: OfflineRegion, name: String) {
        if (!sizeLimitFailures.add(region.id)) return

        region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        region.setObserver(null)
        region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
            override fun onDelete() {
                regionHandles.remove(region.id)
                _regions.value = _regions.value.filterNot { it.id == region.id }
                _message.value =
                    "$name exceeded the OpenFreeMap download limits and was removed. Zoom in and try a smaller area."
            }

            override fun onError(error: String) {
                _message.value = "The map exceeded its download limits and could not be removed: $error"
            }
        })
    }

    private fun regionName(region: OfflineRegion): String =
        region.metadata.toString(Charsets.UTF_8).ifBlank { "Offline area ${region.id}" }

    private companion object {
        const val TILE_ESTIMATE_BUFFER = 100L
        const val MAX_SAFE_DOWNLOAD_BYTES = OfflineMapLimits.MAX_BYTES - 2_000_000L
    }
}
