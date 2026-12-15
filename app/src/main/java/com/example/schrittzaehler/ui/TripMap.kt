package com.example.schrittzaehler.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.schrittzaehler.trip.GeoPoint
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource

private const val SRC_WALK = "trip-walk"
private const val SRC_FERRY = "trip-ferry"
private const val SRC_POS = "trip-pos"
private const val SRC_DEST = "trip-dest"
private const val SRC_PICK_START = "pick-start"
private const val SRC_PICK_DEST = "pick-dest"
private const val IMG_PIN = "pin-red"

private fun pinBitmap(): Bitmap {
    val w = 64; val h = 88
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val path = Path().apply {
        moveTo(w / 2f, h - 2f)
        cubicTo(w * 0.05f, h * 0.55f, 2f, h * 0.42f, 2f, w / 2f)
        arcTo(2f, 2f, w - 2f, w - 2f, 180f, 180f, false)
        cubicTo(w - 2f, h * 0.42f, w * 0.95f, h * 0.55f, w / 2f, h - 2f)
        close()
    }
    p.color = 0xFFE53935.toInt(); p.style = Paint.Style.FILL; c.drawPath(path, p)
    p.color = 0xFFFFFFFF.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 4f; c.drawPath(path, p)
    p.style = Paint.Style.FILL; c.drawCircle(w / 2f, w / 2f, 9f, p)
    return bmp
}

/**
 * Vollbild-Karte. Gezeichnet wird ausschließlich, was in [data] steht – die Route voraus gelangt nie hierher.
 * Zoomen, Schwenken und Drehen übernimmt MapLibre.
 */
@Composable
fun TripMap(
    data: MapData,
    flyTo: GeoPoint?,
    flyToken: Int,
    initialCamera: DoubleArray?,
    onCamera: (DoubleArray) -> Unit,
    onTap: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val styleJson = remember { context.assets.open("map_style_dark.json").bufferedReader().use { it.readText() } }
    val mapView = remember {
        MapLibre.getInstance(context.applicationContext)
        // Größerer Kachel-Cache: bereits gesehene Kartenbereiche bleiben auch ohne Internet sichtbar.
        try {
            OfflineManager.getInstance(context.applicationContext).setMaximumAmbientCacheSize(
                200L * 1024 * 1024,
                object : OfflineManager.FileSourceCallback {
                    override fun onSuccess() {}
                    override fun onError(message: String) {}
                },
            )
        } catch (e: Exception) { /* Cache bleibt bei der Standardgröße */ }
        MapView(context)
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val tap by rememberUpdatedState(onTap)
    val camCb by rememberUpdatedState(onCamera)
    val initial = remember { initialCamera }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_CREATE -> mapView.onCreate(Bundle())
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> {}
            }
        }
        // Die Karte wird erst im laufenden Zustand eingebunden: fehlende Start-Ereignisse nachholen.
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) mapView.onCreate(Bundle())
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    DisposableEffect(mapView) {
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isRotateGesturesEnabled = true
            m.uiSettings.isCompassEnabled = true
            m.uiSettings.isTiltGesturesEnabled = false
            m.uiSettings.isAttributionEnabled = true
            m.uiSettings.isLogoEnabled = false
            m.setMinZoomPreference(1.0)
            m.setMaxZoomPreference(19.0)
            if (initial != null && initial.size >= 4) {
                m.cameraPosition = CameraPosition.Builder()
                    .target(LatLng(initial[0], initial[1])).zoom(initial[2]).bearing(initial[3]).build()
            } else {
                m.cameraPosition = CameraPosition.Builder().target(LatLng(30.0, 10.0)).zoom(1.6).build()
            }
            m.addOnMapClickListener { ll -> tap(GeoPoint(ll.latitude, ll.longitude)); true }
            m.addOnMapLongClickListener { ll -> tap(GeoPoint(ll.latitude, ll.longitude)); true }
            m.addOnCameraIdleListener {
                val c = m.cameraPosition
                val t = c.target
                if (t != null) camCb(doubleArrayOf(t.latitude, t.longitude, c.zoom, c.bearing))
            }
            m.setStyle(Style.Builder().fromJson(styleJson)) { s ->
                s.addImage(IMG_PIN, pinBitmap())
                s.addSource(GeoJsonSource(SRC_WALK, data.walkJson))
                s.addSource(GeoJsonSource(SRC_FERRY, data.ferryJson))
                s.addSource(GeoJsonSource(SRC_POS, data.positionJson))
                s.addSource(GeoJsonSource(SRC_DEST, data.destinationJson))
                s.addSource(GeoJsonSource(SRC_PICK_START, data.pickStartJson))
                s.addSource(GeoJsonSource(SRC_PICK_DEST, data.pickDestJson))
                val width = Expression.interpolate(
                    Expression.exponential(1.4f), Expression.zoom(),
                    Expression.stop(1, 2f), Expression.stop(10, 4f), Expression.stop(18, 9f),
                )
                s.addLayer(
                    LineLayer("l-walk", SRC_WALK).withProperties(
                        PropertyFactory.lineColor("#22C55E"), PropertyFactory.lineWidth(width),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    ),
                )
                s.addLayer(
                    LineLayer("l-ferry", SRC_FERRY).withProperties(
                        PropertyFactory.lineColor("#22C55E"), PropertyFactory.lineWidth(width),
                        PropertyFactory.lineDasharray(arrayOf(1.5f, 2f)),
                    ),
                )
                s.addLayer(
                    CircleLayer("c-pick-start", SRC_PICK_START).withProperties(
                        PropertyFactory.circleRadius(8f), PropertyFactory.circleColor("#22C55E"),
                        PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(3f),
                    ),
                )
                s.addLayer(
                    SymbolLayer("s-pick-dest", SRC_PICK_DEST).withProperties(
                        PropertyFactory.iconImage(IMG_PIN), PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                        PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
                    ),
                )
                s.addLayer(
                    SymbolLayer("s-dest", SRC_DEST).withProperties(
                        PropertyFactory.iconImage(IMG_PIN), PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                        PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
                    ),
                )
                s.addLayer(
                    CircleLayer("c-pos-halo", SRC_POS).withProperties(
                        PropertyFactory.circleRadius(16f), PropertyFactory.circleColor("#3B82F6"),
                        PropertyFactory.circleOpacity(0.3f),
                    ),
                )
                s.addLayer(
                    CircleLayer("c-pos", SRC_POS).withProperties(
                        PropertyFactory.circleRadius(8f), PropertyFactory.circleColor("#3B82F6"),
                        PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(3f),
                    ),
                )
                style = s
            }
        }
        onDispose { map = null; style = null }
    }

    // Daten in die Quellen schreiben, sobald sich etwas ändert.
    LaunchedEffect(style, data) {
        val s = style ?: return@LaunchedEffect
        (s.getSource(SRC_WALK) as? GeoJsonSource)?.setGeoJson(data.walkJson)
        (s.getSource(SRC_FERRY) as? GeoJsonSource)?.setGeoJson(data.ferryJson)
        (s.getSource(SRC_POS) as? GeoJsonSource)?.setGeoJson(data.positionJson)
        (s.getSource(SRC_DEST) as? GeoJsonSource)?.setGeoJson(data.destinationJson)
        (s.getSource(SRC_PICK_START) as? GeoJsonSource)?.setGeoJson(data.pickStartJson)
        (s.getSource(SRC_PICK_DEST) as? GeoJsonSource)?.setGeoJson(data.pickDestJson)
    }

    // Beim ersten Öffnen ohne gemerkte Kamera zur aktuellen Position springen.
    var jumped by remember { mutableStateOf(initial != null) }
    LaunchedEffect(map, data.position) {
        val m = map ?: return@LaunchedEffect
        val p = data.position ?: return@LaunchedEffect
        if (!jumped) {
            jumped = true
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.lat, p.lon), 11.0))
        }
    }
    LaunchedEffect(map, flyToken) {
        val m = map ?: return@LaunchedEffect
        val p = flyTo ?: return@LaunchedEffect
        m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.lat, p.lon), maxOf(m.cameraPosition.zoom, 9.0)))
    }

    AndroidView(factory = { mapView as View }, modifier = modifier)
}
