package com.ostrava.app.ui.components

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ostrava.app.domain.TrackPoint
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

const val OPENFREEMAP_LIGHT_STYLE = "https://tiles.openfreemap.org/styles/liberty"
const val OPENFREEMAP_DARK_STYLE = "https://tiles.openfreemap.org/styles/dark"

private const val ROUTE_SOURCE_ID = "ostrava-route-source"
private const val ROUTE_LAYER_ID = "ostrava-route-layer"
private const val MARKER_SOURCE_ID = "ostrava-marker-source"
private const val MARKER_LAYER_ID = "ostrava-marker-layer"

/**
 * OpenFreeMap view rendering the recorded route, one line per pause-segment.
 * [followLast] keeps the camera on the latest fix during live recording.
 */
@Composable
fun RouteMap(
    points: List<TrackPoint>,
    modifier: Modifier = Modifier,
    currentFix: TrackPoint? = null,
    followLast: Boolean = false,
    interactive: Boolean = true,
    initialCenter: LatLng? = null,
    initialZoom: Double = 16.0,
    focusBounds: LatLngBounds? = null,
    styleUrlOverride: String? = null,
    onMapReady: (MapLibreMap) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val routeColor = MaterialTheme.colorScheme.primary.toArgb()
    val markerStrokeColor = MaterialTheme.colorScheme.surface.toArgb()
    val darkTheme = isSystemInDarkTheme()
    val styleUrl = styleUrlOverride ?: if (darkTheme) OPENFREEMAP_DARK_STYLE else OPENFREEMAP_LIGHT_STYLE
    val currentOnMapReady by rememberUpdatedState(onMapReady)

    val mapView = remember(context) {
        MapView(context).apply { onCreate(null) }
    }
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var lastFollowTarget by remember { mutableStateOf<LatLng?>(null) }
    var lastInitialCamera by remember { mutableStateOf<Pair<LatLng?, Double>?>(null) }
    var lastFittedPoints by remember { mutableStateOf<List<TrackPoint>?>(null) }

    DisposableEffect(lifecycleOwner, mapView) {
        var started = false
        var resumed = false
        var destroyed = false

        fun start() {
            if (!started) {
                mapView.onStart()
                started = true
            }
        }

        fun resume() {
            start()
            if (!resumed) {
                mapView.onResume()
                resumed = true
            }
        }

        fun pause() {
            if (resumed) {
                mapView.onPause()
                resumed = false
            }
        }

        fun stop() {
            pause()
            if (started) {
                mapView.onStop()
                started = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> start()
                Lifecycle.Event.ON_RESUME -> resume()
                Lifecycle.Event.ON_PAUSE -> pause()
                Lifecycle.Event.ON_STOP -> stop()
                Lifecycle.Event.ON_DESTROY -> {
                    stop()
                    mapView.onDestroy()
                    destroyed = true
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) start()
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) resume()

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stop()
            if (!destroyed) mapView.onDestroy()
        }
    }

    AndroidView(
        factory = {
            mapView.apply {
                getMapAsync { map ->
                    map.moveCamera(
                        CameraUpdateFactory.newCameraPosition(
                            CameraPosition.Builder()
                                .target(LatLng(0.0, 0.0))
                                .zoom(16.0)
                                .build(),
                        ),
                    )
                    mapLibreMap = map
                }
            }
        },
        modifier = modifier,
    )

    LaunchedEffect(mapLibreMap, styleUrl) {
        val map = mapLibreMap ?: return@LaunchedEffect
        map.setStyle(Style.Builder().fromUri(styleUrl)) { loadedStyle ->
            style = loadedStyle
            currentOnMapReady(map)
        }
    }

    LaunchedEffect(
        mapLibreMap,
        style,
        points,
        currentFix,
        followLast,
        interactive,
        initialCenter,
        initialZoom,
        focusBounds,
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val loadedStyle = style ?: return@LaunchedEffect

        map.uiSettings.isScrollGesturesEnabled = interactive
        map.uiSettings.isZoomGesturesEnabled = interactive
        map.uiSettings.isRotateGesturesEnabled = interactive
        map.uiSettings.isTiltGesturesEnabled = interactive

        if (loadedStyle.getSource(ROUTE_SOURCE_ID) == null) {
            loadedStyle.addSource(
                GeoJsonSource(ROUTE_SOURCE_ID, FeatureCollection.fromFeatures(emptyArray<Feature>())),
            )
            loadedStyle.addSource(
                GeoJsonSource(MARKER_SOURCE_ID, FeatureCollection.fromFeatures(emptyArray<Feature>())),
            )
            loadedStyle.addLayer(
                LineLayer(ROUTE_LAYER_ID, ROUTE_SOURCE_ID).withProperties(
                    lineColor(routeColor),
                    lineWidth(4f),
                    lineCap(Property.LINE_CAP_ROUND),
                    lineJoin(Property.LINE_JOIN_ROUND),
                ),
            )
            loadedStyle.addLayer(
                CircleLayer(MARKER_LAYER_ID, MARKER_SOURCE_ID).withProperties(
                    circleRadius(6f),
                    circleColor(routeColor),
                    circleStrokeColor(markerStrokeColor),
                    circleStrokeWidth(2f),
                ),
            )
        }

        val routeSource = loadedStyle.getSourceAs<GeoJsonSource>(ROUTE_SOURCE_ID)
        routeSource?.setGeoJson(routeFeatureCollection(points))
        val markerSource = loadedStyle.getSourceAs<GeoJsonSource>(MARKER_SOURCE_ID)
        markerSource?.setGeoJson(markerFeatureCollection(currentFix ?: points.lastOrNull()))

        val markerPoint = currentFix ?: points.lastOrNull()
        if (focusBounds != null) {
            mapView.doOnLayout {
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(focusBounds, 48), 0)
            }
        } else if (followLast && markerPoint != null) {
            val target = LatLng(markerPoint.latitude, markerPoint.longitude)
            if (lastFollowTarget != target) {
                map.animateCamera(CameraUpdateFactory.newLatLng(target), 250)
                lastFollowTarget = target
            }
        } else if (!followLast && points.size >= 2 && lastFittedPoints != points) {
            val bounds = LatLngBounds.Builder().apply {
                points.forEach { include(LatLng(it.latitude, it.longitude)) }
            }.build()
            mapView.doOnLayout {
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 48), 0)
            }
            lastFittedPoints = points
        } else if (initialCenter != null && lastInitialCamera != (initialCenter to initialZoom)) {
            map.moveCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder()
                        .target(initialCenter)
                        .zoom(initialZoom)
                        .build(),
                ),
            )
            lastInitialCamera = initialCenter to initialZoom
        } else if (!followLast && points.size < 2 && markerPoint != null) {
            map.moveCamera(CameraUpdateFactory.newLatLng(LatLng(markerPoint.latitude, markerPoint.longitude)))
        }
    }
}

private fun routeFeatureCollection(points: List<TrackPoint>): FeatureCollection {
    val features = points.groupBy { it.segment }
        .toSortedMap()
        .values
        .filter { it.size >= 2 }
        .map { segment ->
            Feature.fromGeometry(
                LineString.fromLngLats(segment.map { Point.fromLngLat(it.longitude, it.latitude) }),
            )
        }
    return FeatureCollection.fromFeatures(features.toTypedArray())
}

private fun markerFeatureCollection(point: TrackPoint?): FeatureCollection {
    val features = if (point == null) {
        emptyList()
    } else {
        listOf(Feature.fromGeometry(Point.fromLngLat(point.longitude, point.latitude)))
    }
    return FeatureCollection.fromFeatures(features.toTypedArray())
}
