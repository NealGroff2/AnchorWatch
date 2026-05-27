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

        // Start services
        startService(Intent(this, GpsService::class.java))
        startService(Intent(this, AnchorAlarmService::class.java))

        // Set Anchor at current location
        btnSetAnchor.setOnClickListener {
            val intent = Intent(this, AnchorAlarmService::class.java).apply {
                action = AnchorAlarmService.ACTION_SET_ANCHOR
            }
            startService(intent)
            updateAnchorDisplay()
        }

        // Set Anchor by distance and bearing
        btnSetAnchorOffset.setOnClickListener {
            val intent = Intent(this, SettingsActivity::class.java)
            startActivity(intent)
        }

        // Clear Anchor
        btnClearAnchor.setOnClickListener {
            val intent = Intent(this, AnchorAlarmService::class.java).apply {
                action = AnchorAlarmService.ACTION_CLEAR_ANCHOR
            }
            startService(intent)
            updateAnchorDisplay()
        }

        // Silence Alarm
        btnSilence.setOnClickListener {
            val intent = Intent(this, AnchorAlarmService::class.java).apply {
                action = AnchorAlarmService.ACTION_SILENCE
            }
            startService(intent)
            btnSilence.isEnabled = false
        }

        // Update GPS status with lat, lon, accuracy, and time lost
        lifecycleScope.launch {
            GpsService.currentLocation.collect { location ->
                if (location != null) {
                    val accuracy = GpsService.lastAccuracy.value
                    tvStatus.text = "📍 Lat: ${String.format("%.6f", location.latitude)}\n" +
                                   "Lon: ${String.format("%.6f", location.longitude)}\n" +
                                   "Accuracy: ${accuracy.toInt()}m"
                } else {
                    tvStatus.text = "Waiting for GPS..."
                }
            }
        }

        // Update GPS lost time
        lifecycleScope.launch {
            GpsService.gpsLostSeconds.collect { lostSeconds ->
                if (lostSeconds > 0) {
                    tvStatus.append("\nGPS Lost: ${lostSeconds}s")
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
            AnchorAlarmService.alarmActive.collect { triggered ->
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
                val distance = location.distanceTo(anchor)
                val radius = repo.alarmRadius.first()
                tvDistance.text = "Distance: ${distance.toInt()}m / Radius: ${radius.toInt()}m"
                tvDistance.setTextColor(
                    if (distance > radius) 0xFFA5D6A7.toInt() else 0xFFEF5350.toInt()
                )
            }
        }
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
