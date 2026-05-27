package com.anchorwatch.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.anchorwatch.app.R
import com.anchorwatch.app.repository.SettingsRepository
import com.anchorwatch.app.service.AnchorAlarmService
import com.anchorwatch.app.service.GpsService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvAnchorStatus: TextView
    private lateinit var tvDistance: TextView
    private lateinit var tvAlarmStatus: TextView
    private lateinit var btnSetAnchor: Button
    private lateinit var btnSetAnchorOffset: Button
    private lateinit var btnClearAnchor: Button
    private lateinit var btnSilence: Button
    private lateinit var repo: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repo = SettingsRepository(this)

        tvStatus = findViewById(R.id.tvStatus)
        tvAnchorStatus = findViewById(R.id.tvAnchorStatus)
        tvDistance = findViewById(R.id.tvDistance)
        tvAlarmStatus = findViewById(R.id.tvAlarmStatus)
        btnSetAnchor = findViewById(R.id.btnSetAnchor)
        btnSetAnchorOffset = findViewById(R.id.btnSetAnchorOffset)
        btnClearAnchor = findViewById(R.id.btnClearAnchor)
        btnSilence = findViewById(R.id.btnSilence)

        // Set Anchor at current location
        btnSetAnchor.setOnClickListener {
            lifecycleScope.launch {
                val location = GpsService.currentLocation.value
                if (location != null) {
                    AnchorAlarmService.setAnchor(location.latitude, location.longitude)
                    updateAnchorDisplay()
                }
            }
        }

        // Set Anchor by distance and bearing
        btnSetAnchorOffset.setOnClickListener {
            val intent = Intent(this, SettingsActivity::class.java)
            startActivity(intent)
        }

        // Clear Anchor
        btnClearAnchor.setOnClickListener {
            lifecycleScope.launch {
                AnchorAlarmService.clearAnchor()
                updateAnchorDisplay()
            }
        }

        // Silence Alarm
        btnSilence.setOnClickListener {
            AnchorAlarmService.silenceAlarm()
            btnSilence.isEnabled = false
        }

        // Update GPS status
        lifecycleScope.launch {
            GpsService.currentLocation.collect { location ->
                if (location != null) {
                    tvStatus.text = "📍 ${location.latitude.roundToInt()}°, ${location.longitude.roundToInt()}°"
                } else {
                    tvStatus.text = "Waiting for GPS..."
                }
            }
        }

        // Update anchor status and distance
        lifecycleScope.launch {
            AnchorAlarmService.anchorLocation.collect { anchor ->
                updateAnchorDisplay()
                updateDistance()
            }
        }

        // Update alarm status
        lifecycleScope.launch {
            AnchorAlarmService.alarmTriggered.collect { triggered ->
                if (triggered) {
                    tvAlarmStatus.text = "🚨 ALARM TRIGGERED!"
                    tvAlarmStatus.setTextColor(0xFFEF5350.toInt())
                    btnSilence.isEnabled = true
                } else {
                    tvAlarmStatus.text = ""
                    btnSilence.isEnabled = false
                }
            }
        }
    }

    private fun updateAnchorDisplay() {
        lifecycleScope.launch {
            val anchor = AnchorAlarmService.anchorLocation.value
            if (anchor != null) {
                tvAnchorStatus.text = "⚓ Anchor Set"
                tvAnchorStatus.setTextColor(0xFF90CAF9.toInt())
                btnClearAnchor.isEnabled = true
            } else {
                tvAnchorStatus.text = "⚓ No Anchor Set"
                tvAnchorStatus.setTextColor(0xFF90CAF9.toInt())
                btnClearAnchor.isEnabled = false
            }
        }
    }

    private fun updateDistance() {
        lifecycleScope.launch {
            val location = GpsService.currentLocation.value
            val anchor = AnchorAlarmService.anchorLocation.value
            if (location != null && anchor != null) {
                val distance = calculateDistance(
                    location.latitude, location.longitude,
                    anchor.latitude, anchor.longitude
                )
                val radius = repo.alarmRadius.first()
                tvDistance.text = "Distance: ${distance.toInt()}m / Radius: ${radius}m"
                tvDistance.setTextColor(
                    if (distance > radius) 0xFFA5D6A7.toInt() else 0xFFEF5350.toInt()
                )
            }
        }
    }

    private fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val R = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.asin(Math.sqrt(a))
        return R * c
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.menu_map -> {
                startActivity(Intent(this, MapActivity::class.java))
                true
            }
            R.id.menu_settings -> {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            }
            R.id.menu_exit -> {
                finish()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun onResume() {
        super.onResume()
        updateAnchorDisplay()
        updateDistance()
    }
}
