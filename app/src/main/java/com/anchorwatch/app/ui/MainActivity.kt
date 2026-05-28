package com.anchorwatch.app.ui

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.anchorwatch.app.R
import com.anchorwatch.app.service.AnchorAlarmService
import com.anchorwatch.app.service.GpsService
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val PERMISSION_REQUEST_CODE = 100

    private val requiredPermissions = mutableListOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.SEND_SMS,
        Manifest.permission.RECEIVE_SMS,
        Manifest.permission.READ_SMS
    ).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        supportActionBar?.title = "AnchorWatch"

        if (hasAllPermissions()) {
            startServices()
        } else {
            ActivityCompat.requestPermissions(
                this, requiredPermissions, PERMISSION_REQUEST_CODE)
        }

        setupUI()
    }

    private fun hasAllPermissions(): Boolean {
        return requiredPermissions.all {
            ContextCompat.checkSelfPermission(this, it) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startServices()
            } else {
                Toast.makeText(this,
                    "Location permission is required for AnchorWatch to work",
                    Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun startServices() {
        startForegroundService(Intent(this, GpsService::class.java))
        startForegroundService(Intent(this, AnchorAlarmService::class.java))
    }

    private fun setupUI() {
        val tvStatus = findViewById<TextView>(R.id.tvStatus)
        val tvAnchorStatus = findViewById<TextView>(R.id.tvAnchorStatus)
        val tvDistance = findViewById<TextView>(R.id.tvDistance)
        val tvAlarmStatus = findViewById<TextView>(R.id.tvAlarmStatus)
        val btnSetAnchor = findViewById<Button>(R.id.btnSetAnchor)
        val btnSetAnchorOffset = findViewById<Button>(R.id.btnSetAnchorOffset)
        val btnClearAnchor = findViewById<Button>(R.id.btnClearAnchor)
        val btnSilence = findViewById<Button>(R.id.btnSilence)

        lifecycleScope.launch {
            GpsService.currentLocation.collect { location ->
                val accuracy = GpsService.lastAccuracy.value
                val gpsLost = GpsService.gpsLostSeconds.value
                tvStatus.text = if (location != null) {
                    "Lat: ${"%.6f".format(location.latitude)}\n" +
                    "Lon: ${"%.6f".format(location.longitude)}\n" +
                    "Accuracy: ${accuracy.toInt()}m  |  GPS lost: ${gpsLost}s"
                } else {
                    "Waiting for GPS..."
                }
            }
        }

        lifecycleScope.launch {
            AnchorAlarmService.anchorSet.collect { set ->
                tvAnchorStatus.text = if (set) "⚓ Anchor Set" else "⚓ No Anchor Set"
                btnClearAnchor.isEnabled = set
            }
        }

        lifecycleScope.launch {
            AnchorAlarmService.distanceFromAnchor.collect { distance ->
                tvDistance.text = if (AnchorAlarmService.anchorSet.value)
                    "Distance from anchor: ${distance.toInt()}m"
                else ""
            }
        }

        lifecycleScope.launch {
            AnchorAlarmService.alarmActive.collect { active ->
                tvAlarmStatus.text = if (active) "🚨 ALARM ACTIVE" else ""
                btnSilence.isEnabled = active
            }
        }

        btnSetAnchor.setOnClickListener {
            startService(Intent(this, AnchorAlarmService::class.java)
                .apply { action = AnchorAlarmService.ACTION_SET_ANCHOR })
        }

        btnSetAnchorOffset.setOnClickListener {
            showAnchorOffsetDialog()
        }

        btnClearAnchor.setOnClickListener {
            startService(Intent(this, AnchorAlarmService::class.java)
                .apply { action = AnchorAlarmService.ACTION_CLEAR_ANCHOR })
        }

        btnSilence.setOnClickListener {
            startService(Intent(this, AnchorAlarmService::class.java)
                .apply { action = AnchorAlarmService.ACTION_SILENCE })
        }
    }

    private fun showAnchorOffsetDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 40, 60, 20)
        }
        val tvDistLabel = TextView(this).apply {
            text = "Distance to anchor (metres)" }
        val etDistance = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "e.g. 30"
        }
        val tvBearLabel = TextView(this).apply {
            text = "Bearing to anchor (degrees 0-360)"
            setPadding(0, 20, 0, 0)
        }
        val etBearing = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "e.g. 270 for West"
        }
        layout.addView(tvDistLabel)
        layout.addView(etDistance)
        layout.addView(tvBearLabel)
        layout.addView(etBearing)

        AlertDialog.Builder(this)
            .setTitle("Set Anchor by Offset")
            .setMessage("Distance and bearing from your position to the anchor.")
            .setView(layout)
            .setPositiveButton("Set Anchor") { _, _ ->
                val distance = etDistance.text.toString().toFloatOrNull()
                val bearing = etBearing.text.toString().toFloatOrNull()
                if (distance != null && bearing != null) {
                    startService(Intent(this, AnchorAlarmService::class.java).apply {
                        action = AnchorAlarmService.ACTION_SET_ANCHOR_OFFSET
                        putExtra(AnchorAlarmService.EXTRA_DISTANCE, distance)
                        putExtra(AnchorAlarmService.EXTRA_BEARING, bearing)
                    })
                } else {
                    Toast.makeText(this,
                        "Please enter valid distance and bearing",
                        Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.menu_settings -> {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            }
            R.id.menu_map -> {
                startActivity(Intent(this, MapActivity::class.java))
                true
            }
            R.id.menu_exit -> {
                exitApp()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun exitApp() {
        AlertDialog.Builder(this)
            .setTitle("Exit AnchorWatch")
            .setMessage("This will stop all monitoring. Are you sure?")
            .setPositiveButton("Exit") { _, _ ->
                stopService(Intent(this, AnchorAlarmService::class.java))
                stopService(Intent(this, GpsService::class.java))
                finishAffinity()
                android.os.Process.killProcess(android.os.Process.myPid())
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
