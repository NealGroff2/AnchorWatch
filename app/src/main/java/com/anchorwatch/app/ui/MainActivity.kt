package com.anchorwatch.app.ui

import android.os.Bundle
import android.view.View
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.anchorwatch.app.R
import com.anchorwatch.app.repository.SettingsRepository
import com.anchorwatch.app.service.AnchorAlarmService
import com.anchorwatch.app.service.GpsService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline

class MapActivity : AppCompatActivity() {

    private lateinit var mapView: MapView
    private lateinit var repo: SettingsRepository
    private var boatMarker: Marker? = null
    private var anchorMarker: Marker? = null
    private var radiusCircle: Polygon? = null
    private var trackLine: Polyline? = null
    private var centredOnBoat = false
    private var currentTileMode = TileMode.OSM

    enum class TileMode { BLANK, OSM, SATELLITE, SEAMAP }

    companion object {
        val ESRI_SATELLITE = object : OnlineTileSourceBase(
            "ESRI_Satellite", 0, 19, 256, ".jpg",
            arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/")
        ) {
            override fun getTileURLString(pMapTileIndex: Long): String {
                val zoom = MapTileIndex.getZoom(pMapTileIndex).toInt()
                val x = MapTileIndex.getX(pMapTileIndex).toInt()
                val y = MapTileIndex.getY(pMapTileIndex).toInt()
                return "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$zoom/$y/$x"
            }
        }

        val OPEN_SEA_MAP = object : OnlineTileSourceBase(
            "OpenSeaMap", 0, 19, 256, ".png",
            arrayOf("https://tiles.openseamap.org/seamark/")
        ) {
            override fun getTileURLString(pMapTileIndex: Long): String {
                val zoom = MapTileIndex.getZoom(pMapTileIndex).toInt()
                val x = MapTileIndex.getX(pMapTileIndex).toInt()
                val y = MapTileIndex.getY(pMapTileIndex).toInt()
                return "https://tiles.openseamap.org/seamark/$zoom/$x/$y.png"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // OSMDroid needs this before setContentView
        Configuration.getInstance().load(
            applicationContext,
            androidx.preference.PreferenceManager.getDefaultSharedPreferences(applicationContext)
        )
        Configuration.getInstance().userAgentValue = packageName

        setContentView(R.layout.activity_map)
        supportActionBar?.title = "Map"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        repo = SettingsRepository(this)

        mapView = findViewById(R.id.mapView)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(16.0)
        setTileMode(TileMode.OSM)

        lifecycleScope.launch {
            GpsService.trackMinDistanceM = repo.trackMinDistance.first()
        }

        findViewById<Button>(R.id.btnBlank).setOnClickListener {
            setTileMode(TileMode.BLANK) }
        findViewById<Button>(R.id.btnOSM).setOnClickListener {
            setTileMode(TileMode.OSM) }
        findViewById<Button>(R.id.btnSatellite).setOnClickListener {
            setTileMode(TileMode.SATELLITE) }
        findViewById<Button>(R.id.btnSeaMap).setOnClickListener {
            setTileMode(TileMode.SEAMAP) }

        // Boat position and track
        lifecycleScope.launch {
            GpsService.currentLocation.collect { location ->
                location ?: return@collect
                val point = GeoPoint(location.latitude, location.longitude)

                if (!centredOnBoat) {
                    mapView.controller.setCenter(point)
                    centredOnBoat = true
                }

                if (boatMarker == null) {
                    boatMarker = Marker(mapView).apply {
                        title = "Boat"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        icon = resources.getDrawable(
                            android.R.drawable.ic_menu_compass, theme)
                    }
                    mapView.overlays.add(boatMarker)
                }
                boatMarker?.position = point
                updateTrack()
                mapView.invalidate()
            }
        }

        // Anchor position and radius
        lifecycleScope.launch {
            AnchorAlarmService.anchorLocation.collect { anchor ->
                anchor ?: run {
                    anchorMarker?.let { mapView.overlays.remove(it) }
                    anchorMarker = null
                    radiusCircle?.let { mapView.overlays.remove(it) }
                    radiusCircle = null
                    mapView.invalidate()
                    return@collect
                }

                val anchorPoint = GeoPoint(anchor.latitude, anchor.longitude)

                if (anchorMarker == null) {
                    anchorMarker = Marker(mapView).apply {
                        title = "Anchor"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        icon = resources.getDrawable(
                            android.R.drawable.ic_menu_mylocation, theme)
                    }
                    mapView.overlays.add(anchorMarker)
                }
                anchorMarker?.position = anchorPoint

                val radius = repo.alarmRadius.first().toDouble()
                drawRadiusCircle(anchorPoint, radius)
                mapView.invalidate()
            }
        }
    }

    private fun updateTrack() {
        val points = GpsService.trackPoints.value
        if (points.size < 2) return
        trackLine?.let { mapView.overlays.remove(it) }
        trackLine = Polyline(mapView).apply {
            setPoints(points.map { GeoPoint(it.latitude, it.longitude) })
            color = 0xFF00BCD4.toInt()
            width = 4f
            title = "Boat track"
        }
        mapView.overlays.add(0, trackLine)
    }

    private fun drawRadiusCircle(center: GeoPoint, radiusMetres: Double) {
        radiusCircle?.let { mapView.overlays.remove(it) }
        radiusCircle = Polygon(mapView).apply {
            points = Polygon.pointsAsCircle(center, radiusMetres)
            fillColor = 0x220000FF
            strokeColor = 0xFF0000FF.toInt()
            strokeWidth = 2f
            title = "Alarm radius"
        }
        mapView.overlays.add(0, radiusCircle)
    }

    private fun setTileMode(mode: TileMode) {
        currentTileMode = mode
        when (mode) {
            TileMode.BLANK -> mapView.visibility = View.INVISIBLE
            TileMode.OSM -> {
                mapView.visibility = View.VISIBLE
                mapView.setTileSource(TileSourceFactory.MAPNIK)
            }
            TileMode.SATELLITE -> {
                mapView.visibility = View.VISIBLE
                mapView.setTileSource(ESRI_SATELLITE)
            }
            TileMode.SEAMAP -> {
                mapView.visibility = View.VISIBLE
                mapView.setTileSource(OPEN_SEA_MAP)
            }
        }
        mapView.invalidate()
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
