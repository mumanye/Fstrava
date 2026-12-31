package com.ostrava.app.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.ostrava.app.OstravaApp
import com.ostrava.app.data.OfflineMapRegion
import com.ostrava.app.domain.TrackPoint
import com.ostrava.app.ui.components.OPENFREEMAP_DARK_STYLE
import com.ostrava.app.ui.components.OPENFREEMAP_LIGHT_STYLE
import com.ostrava.app.ui.components.RouteMap
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import java.util.Locale
import kotlin.math.roundToInt

private val DEFAULT_MAP_CENTER = LatLng(20.0, 0.0)

@SuppressLint("MissingPermission")
@Composable
fun MapScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val offlineMaps = remember {
        (context.applicationContext as OstravaApp).container.offlineMapRepository
    }
    val savedMaps by offlineMaps.regions.collectAsStateWithLifecycle()
    val message by offlineMaps.message.collectAsStateWithLifecycle()
    val darkTheme = androidx.compose.foundation.isSystemInDarkTheme()

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var locationRequest by remember { mutableIntStateOf(0) }
    var center by remember { mutableStateOf(DEFAULT_MAP_CENTER) }
    var zoom by remember { mutableStateOf(2.5) }
    var currentFix by remember { mutableStateOf<TrackPoint?>(null) }
    var showSavedMaps by remember { mutableStateOf(false) }
    var focusedMap by remember { mutableStateOf<OfflineMapRegion?>(null) }
    val styleUrl = focusedMap?.styleUrl ?: if (darkTheme) OPENFREEMAP_DARK_STYLE else OPENFREEMAP_LIGHT_STYLE

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        hasLocationPermission =
            results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (hasLocationPermission) {
            locationRequest++
            focusedMap = null
            offlineMaps.clearMessage()
        } else {
            offlineMaps.showMessage("Location permission denied. You can still pan and zoom the map.")
        }
    }

    LaunchedEffect(offlineMaps) {
        offlineMaps.refresh()
    }

    LaunchedEffect(locationRequest, hasLocationPermission) {
        if (locationRequest == 0 || !hasLocationPermission) return@LaunchedEffect

        val client = LocationServices.getFusedLocationProviderClient(context)
        client.lastLocation
            .addOnSuccessListener { location ->
                if (location != null) {
                    center = LatLng(location.latitude, location.longitude)
                    zoom = 15.5
                    currentFix = location.asTrackPoint()
                    offlineMaps.clearMessage()
                } else {
                    client.getCurrentLocation(
                        Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                        CancellationTokenSource().token,
                    ).addOnSuccessListener { currentLocation ->
                        if (currentLocation != null) {
                            center = LatLng(currentLocation.latitude, currentLocation.longitude)
                            zoom = 15.5
                            currentFix = currentLocation.asTrackPoint()
                            offlineMaps.clearMessage()
                        } else {
                            offlineMaps.showMessage("Couldn't get your location. Try again or browse the map manually.")
                        }
                    }.addOnFailureListener { error ->
                        offlineMaps.showMessage("Couldn't get your location: ${error.localizedMessage ?: "try again"}")
                    }
                }
            }
            .addOnFailureListener { error ->
                offlineMaps.showMessage("Couldn't get your location: ${error.localizedMessage ?: "try again"}")
            }
    }

    val activeDownload = savedMaps.firstOrNull { it.isDownloading }

    Box(modifier = modifier.fillMaxSize()) {
        RouteMap(
            points = emptyList(),
            currentFix = currentFix,
            modifier = Modifier.fillMaxSize(),
            initialCenter = center,
            initialZoom = zoom,
            focusBounds = focusedMap?.bounds,
            styleUrlOverride = focusedMap?.styleUrl,
            onMapReady = { mapLibreMap = it },
        )

        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(12.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            tonalElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Save this area for offline use", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Downloads the visible area at nearby zoom levels. Each download is limited to 3,000 tiles and 50 MB.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        val map = mapLibreMap
                        if (map == null) {
                            offlineMaps.showMessage("The map is still loading. Try again in a moment.")
                        } else {
                            val maxZoom = map.cameraPosition.zoom.roundToInt().coerceIn(8, 18)
                            offlineMaps.download(
                                bounds = map.projection.visibleRegion.latLngBounds,
                                styleUrl = styleUrl,
                                minZoom = (maxZoom - 4).coerceAtLeast(4),
                                maxZoom = maxZoom,
                                pixelRatio = context.resources.displayMetrics.density,
                            )
                        }
                    },
                    enabled = mapLibreMap != null && activeDownload == null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (activeDownload == null) "Download visible area" else "Download in progress")
                }
                TextButton(
                    onClick = { showSavedMaps = true },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("Saved maps (${savedMaps.size})")
                }
                if (activeDownload != null) {
                    Text(
                        "Saving ${activeDownload.name} · ${activeDownload.completedTileCount} tiles",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    activeDownload.progress?.let { progress ->
                        LinearProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
                    } ?: LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                message?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        FloatingActionButton(
            onClick = {
                if (hasLocationPermission) {
                    focusedMap = null
                    locationRequest++
                } else {
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .size(56.dp),
        ) {
            Icon(Icons.Filled.MyLocation, contentDescription = "Center map on my location")
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        ) {
            Text(
                "© OpenFreeMap · © OpenMapTiles · © OpenStreetMap contributors",
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showSavedMaps) {
        SavedMapsDialog(
            maps = savedMaps,
            onDelete = offlineMaps::delete,
            onView = { map ->
                if (map.bounds == null) {
                    offlineMaps.showMessage("Couldn't read the saved bounds for ${map.name}.")
                } else {
                    focusedMap = map
                    showSavedMaps = false
                }
            },
            onDismiss = { showSavedMaps = false },
        )
    }
}

@Composable
private fun SavedMapsDialog(
    maps: List<OfflineMapRegion>,
    onDelete: (Long) -> Unit,
    onView: (OfflineMapRegion) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Offline maps") },
        text = {
            if (maps.isEmpty()) {
                Text("No saved map areas yet. Pan and zoom to an area, then download it here.")
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    maps.forEach { map ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(map.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    map.statusDescription(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { onView(map) }) {
                                Text("View")
                            }
                            IconButton(onClick = { onDelete(map.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete ${map.name}")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

private fun OfflineMapRegion.statusDescription(): String = when {
    isDownloading -> "Downloading · $completedTileCount tiles · ${formatMegabytes(completedBytes)}"
    isComplete -> "Ready offline · $completedTileCount tiles · ${formatMegabytes(completedBytes)}"
    else -> "Incomplete · $completedTileCount tiles · ${formatMegabytes(completedBytes)}"
}

private fun formatMegabytes(bytes: Long): String =
    when {
        bytes < 1_000L -> "$bytes B"
        bytes < 1_000_000L -> String.format(Locale.getDefault(), "%.0f kB", bytes / 1_000f)
        else -> String.format(Locale.getDefault(), "%.1f MB", bytes / 1_000_000f)
    }

private fun android.location.Location.asTrackPoint() = TrackPoint(
    latitude = latitude,
    longitude = longitude,
    altitude = if (hasAltitude()) altitude else 0.0,
    timeMillis = time,
    speedMps = 0f,
    segment = 0,
)
