package com.anchorwatch.app.service

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.*
import android.util.Log
import androidx.core.app.NotificationCompat
import com.anchorwatch.app.ui.MainActivity
import com.google.android.gms.location.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class GpsService : Service() {

    companion object {
        const val CHANNEL_ID = "anchorwatch_channel"
        const val NOTIFICATION_ID = 1
        const val TAG = "GpsService"

        val currentLocation = MutableStateFlow<Location?>(null)
        val gpsLostSeconds = MutableStateFlow(0L)
        val lastAccuracy = MutableStateFlow(0f)

        // Track points — in memory only, cleared on service restart
        val trackPoints = MutableStateFlow<List<Location>>(emptyList())
        var trackMinDistanceM = 5f  // updated from settings
    }

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private lateinit var wakeLock: PowerManager.WakeLock
    private val handler = Handler(Looper.getMainLooper())
    private var gpsLossCounter = 0L

    var refreshIntervalMs: Long = 3000L
    var accuracyThresholdM: Float = 15f

    private val gpsLossRunnable = object : Runnable {
        override fun run() {
            gpsLossCounter++
            gpsLostSeconds.value = gpsLossCounter
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        acquireWakeLock()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(
            NOTIFICATION_ID,
            buildNotification("AnchorWatch running"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        )
        startLocationUpdates()
        return START_STICKY
    }

    private fun startLocationUpdates() {
        val request = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY, refreshIntervalMs)
            .setMinUpdateIntervalMillis(refreshIntervalMs)
            .setMinUpdateDistanceMeters(0f)
            .build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return

                if (location.accuracy > accuracyThresholdM) {
                    Log.d(TAG, "Fix rejected: ${location.accuracy}m")
                    return
                }

                // Reset GPS loss timer
                handler.removeCallbacks(gpsLossRunnable)
                gpsLossCounter = 0
                gpsLostSeconds.value = 0
                lastAccuracy.value = location.accuracy
                currentLocation.value = location

                // Record track point if far enough from last point
                addTrackPoint(location)
            }

            override fun onLocationAvailability(availability: LocationAvailability) {
                if (!availability.isLocationAvailable) {
                    handler.post(gpsLossRunnable)
                }
            }
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                request, locationCallback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permission not granted: ${e.message}")
        }
    }

    private fun addTrackPoint(location: Location) {
        val current = trackPoints.value
        val last = current.lastOrNull()

        // Add point if this is the first or far enough from last
        if (last == null || location.distanceTo(last) >= trackMinDistanceM) {
            trackPoints.value = current + location
            Log.d(TAG, "Track point added. Total: ${trackPoints.value.size}")
        }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "AnchorWatch::GpsWakeLock")
        wakeLock.acquire()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "AnchorWatch",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "GPS anchor watch active" }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AnchorWatch")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        fusedLocationClient.removeLocationUpdates(locationCallback)
        handler.removeCallbacks(gpsLossRunnable)
        if (wakeLock.isHeld) wakeLock.release()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
