package cz.vsb.fei.bluetoothdevicelocator.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import cz.vsb.fei.bluetoothdevicelocator.data.DeviceEntity
import cz.vsb.fei.bluetoothdevicelocator.data.LocationData
import cz.vsb.fei.bluetoothdevicelocator.data.LocationEntity
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import cz.vsb.fei.bluetoothdevicelocator.R

/**
 * Initial zoom factor for the map.
 */
private const val INITIAL_MAP_ZOOM_FACTOR = 17.0

/**
 * Scale factor for zooming in on the markers.
 */
private const val ZOOM_IN_SCALE_FACTOR = 2f

/**
 * Color of the line between markers.
 */
private const val BETWEEN_MARKERS_LINE_COLOR = Color.RED

/**
 * Width of the line between markers.
 */
private const val BETWEEN_MARKERS_LINE_WIDTH = 7f

/**
 * Fill color of the device position accuracy circle.
 */
private val ACCURACY_CIRCLE_FILL_COLOR =  Color.argb(45, 30, 136, 229)

/**
 * Stroke color of the device position accuracy circle.
 */
private val ACCURACY_CIRCLE_STROKE_COLOR = Color.rgb(30, 136, 229)

/**
 * Stroke width of the device position accuracy circle.
 */
private const val ACCURACY_CIRCLE_STROKE_WIDTH = 3f

/**
 * Alpha value of the device position markers which are not currently the closest to the user.
 */
private const val OTHER_DEVICE_MARKERS_ALPHA = 0.5f

/**
 * Defines OpenStreetMap component with device and user location.
 * @param device Device to find.
 * @param deviceLocations Locations of the device.
 * @param deviceLocationsRssi Values of RSSI for the device at each location.
 * @param currentLocation Current location of the phone.
 * @param modifier Modifier to apply to the layout.
 */
@Composable
fun OsmDeviceLocatorMap(
    device: DeviceEntity,
    closestLocation: LocationEntity?,
    deviceLocations: List<LocationEntity>,
    deviceLocationsRssi: Map<Long, Float>,
    currentLocation: LocationData?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // mandatory for osmdroid
    remember {
        Configuration.getInstance().userAgentValue = context.packageName
        true
    }

    /**
     * Points on the map with device's locations.
     */
    val devicePoints = remember(deviceLocations) {
        deviceLocations.map { deviceLocation ->
            deviceLocation to GeoPoint(deviceLocation.latitude, deviceLocation.longitude)
        }
    }

    /**
     * Point on the map with the closest device location.
     */
    val closestDevicePoint = remember(closestLocation) {
        if (closestLocation != null)
            Pair(closestLocation, GeoPoint(closestLocation.latitude, closestLocation.longitude)) else null
    }

    /**
     * Point on the map representing centroid of the device's locations.
     */
    val devicePointsCentroid = remember(deviceLocations) {
        if (deviceLocations.isEmpty()) {
            GeoPoint(0.0, 0.0)
        } else {
            deviceLocations.fold(Pair(0.0, 0.0), { netCoordinates, location ->
                Pair(netCoordinates.first + location.latitude, netCoordinates.second + location.longitude)
            }).let {
                GeoPoint(it.first / deviceLocations.size, it.second / deviceLocations.size)
            }
        }
    }

    /**
     * Flag whether both markers have been centered on the map.
     */
    var zoomedToMarkers by remember { mutableStateOf(false) }

    /**
     * Flag whether the markers were centered for the first time.
     */
    var centeredOnBothMarkersForFirstTime by remember { mutableStateOf(false) }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                setDestroyMode(false)
                controller.setZoom(INITIAL_MAP_ZOOM_FACTOR)
                controller.setCenter(devicePointsCentroid)
            }
        },
        update = { mapView ->
            mapView.overlays.clear()

            val userPoint: GeoPoint? = if (currentLocation != null) {
                GeoPoint(currentLocation.latitude, currentLocation.longitude)
            } else {
                null
            }

            drawAccuracyCircles(devicePoints, deviceLocationsRssi, mapView)
            drawDeviceAndUserMarkers(device, devicePoints, closestDevicePoint,userPoint, context, mapView)

            // zoom to markers if first time or when requested via button
            if (!zoomedToMarkers || (!centeredOnBothMarkersForFirstTime && userPoint != null)) {
                zoomedToMarkers = true
                if (userPoint != null) centeredOnBothMarkersForFirstTime = true
                zoomToMarkers(closestDevicePoint, devicePoints, userPoint, mapView)
            }

            mapView.invalidate()
        },
        onRelease = { mapView ->
            try {
                mapView.onDetach()
            } catch (_: Exception) {
                /* do nothing */
            }
        }
    )

    FloatingActionButton(
        onClick = { zoomedToMarkers = false },
        modifier = Modifier.padding(16.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Adjust,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
        )
    }
}

/**
 * Draws device locations accuracy circles on the map.
 * @param devicePoints Points on the map with device locations.
 * @param deviceLocationsRssi Values of RSSI for the device at each location.
 * @param mapView MapView to draw on.
 */
private fun drawAccuracyCircles(
    devicePoints: List<Pair<LocationEntity,GeoPoint>>,
    deviceLocationsRssi: Map<Long, Float>,
    mapView: MapView
) {
    for ((location, devicePoint) in devicePoints) {
        val netAccuracy: Double = location.calculateNetAccuracy(
            0.0, deviceLocationsRssi[location.locationId] ?: 0f)

        if (netAccuracy > 0.0) {
            val accuracyCircle = Polygon(mapView).apply {
                points = Polygon.pointsAsCircle(
                    devicePoint, netAccuracy)
                fillPaint.color = ACCURACY_CIRCLE_FILL_COLOR
                outlinePaint.color = ACCURACY_CIRCLE_STROKE_COLOR
                outlinePaint.strokeWidth = ACCURACY_CIRCLE_STROKE_WIDTH
                outlinePaint.style = Paint.Style.STROKE
            }
            mapView.overlays.add(accuracyCircle)
        }
    }
}

/**
 * Draws device and user markers on the map.
 * @param device Device to find.
 * @param devicePoints Points on the map with device locations.
 * @param closestDevicePoint Point on the map with the closest device location.
 * @param userPoint Point on the map with user location.
 * @param context Context to use.
 * @param mapView MapView to draw on.
 */
private fun drawDeviceAndUserMarkers(
    device: DeviceEntity,
    devicePoints: List<Pair<LocationEntity,GeoPoint>>,
    closestDevicePoint: Pair<LocationEntity,GeoPoint>?,
    userPoint: GeoPoint?,
    context: Context,
    mapView: MapView
) {
    val deviceMarkers = devicePoints.map { (location, devicePoint) ->
        Marker(mapView).apply {
            position = devicePoint
            title = "${device.name}\n${location.timestamp.toFormattedString()}"
            alpha = if (location.locationId == closestDevicePoint?.first?.locationId)
                1f else OTHER_DEVICE_MARKERS_ALPHA
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
    }

    val userMarker = if (userPoint != null) {
        Marker(mapView).apply {
            position = userPoint
            title = context.resources.getString(R.string.my_location_label)
            icon = ContextCompat.getDrawable(context, android.R.drawable.ic_menu_mylocation)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        }
    } else {
        null
    }

    drawLineBetweenMarkers(closestDevicePoint?.second, userPoint, mapView)
    mapView.overlays.addAll(deviceMarkers)
    if (userMarker != null) mapView.overlays.add(userMarker)
}

/**
 * Draws line between markers on the map.
 * @param closestDevicePoint Point on the map with the closest device location.
 * @param userPoint Point on the map with user location.
 * @param mapView MapView to draw on.
 */
private fun drawLineBetweenMarkers(
    closestDevicePoint: GeoPoint?,
    userPoint: GeoPoint?,
    mapView: MapView
) {
    if (userPoint == null || closestDevicePoint == null) return

    val line = Polyline(mapView).apply {
        outlinePaint.color = BETWEEN_MARKERS_LINE_COLOR
        outlinePaint.strokeWidth = BETWEEN_MARKERS_LINE_WIDTH
        outlinePaint.style = Paint.Style.STROKE
        addPoint(closestDevicePoint)
        addPoint(userPoint)
    }

    mapView.overlays.add(line)
}

/**
 * Zooms to markers on the map.
 * @param closestDevicePoint Point on the map with the closest device location.
 * @param userPoint Point on the map with user location.
 * @param mapView MapView to draw on.
 */
private fun zoomToMarkers(
    closestDevicePoint: Pair<LocationEntity, GeoPoint>?,
    devicePoints: List<Pair<LocationEntity, GeoPoint>>,
    userPoint: GeoPoint?,
    mapView: MapView
) {
    mapView.post {
        if(mapView.height == 0 || mapView.width == 0) return@post

        val pointsToFrame = buildList {
            if (userPoint != null && closestDevicePoint != null) {
                add(closestDevicePoint.second)
                add(userPoint)
            } else {
                addAll(devicePoints.map { it.second })
            }
        }
        if (pointsToFrame.isEmpty()) return@post

        val box = BoundingBox.fromGeoPointsSafe(pointsToFrame)
            .increaseByScale(ZOOM_IN_SCALE_FACTOR)
        if (pointsToFrame.size > 1) {
            mapView.zoomToBoundingBox(box, true, 120)
        } else if (pointsToFrame.size == 1) {
            mapView.controller.setZoom(INITIAL_MAP_ZOOM_FACTOR)
            mapView.controller.animateTo(pointsToFrame.first())
        }
    }
}
