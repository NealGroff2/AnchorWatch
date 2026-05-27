package com.anchorwatch.app.service

import android.app.*
import android.content.Intent
import android.location.Location
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.*
import android.telephony.SmsManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.anchorwatch.app.repository.SettingsRepository
import com.anchorwatch.app.ui.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlin.math.*

class AnchorAlarmService : Service() {

    companion object {
        const val TAG = "AnchorAlarmService"
        const val CHANNEL_ID = "anchor_alarm_channel"
        const val NOTIFICATION_ID = 2

        const val ACTION_SET_ANCHOR = "SET_ANCHOR"
        const val ACTION_CLEAR_ANCHOR = "CLEAR_ANCHOR"
        const val ACTION_SILENCE = "SILENCE_ALARM"
        const val ACTION_TEST_AUDIO = "TEST_AUDIO"
        const val ACTION_TEST_SMS = "TEST_SMS"
        const val ACTION_SET_ANCHOR_OFFSET = "SET_ANCHOR_OFFSET"

        const val EXTRA_DISTANCE = "EXTRA_DISTANCE"
        const val EXTRA_BEARING = "EXTRA_BEARING"

        val anchorLocation = MutableStateFlow<Location?>(null)
        val distanceFromAnchor = MutableStateFlow(0f)
        val alarmActive = MutableStateFlow(false)
        val anchorSet = MutableStateFlow(false)
    }

    private lateinit var repo: SettingsRepository
    private var mediaPlayer: MediaPlayer? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val handler = Handler(Looper.getMainLooper())

    private var smsSent = false
    private var alarmTriggeredTime = 0L
    private val ALARM_COOLDOWN_MS = 60000L

    private val watchRunnable = object : Runnable {
        override fun run() {
            checkAnchor()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        repo = SettingsRepository(this)
        createNotificationChannel()
        resetAlarmState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification("Anchor watch active"))

        when (intent?.action) {
            ACTION_SET_ANCHOR -> setAnchor()
            ACTION_SET_ANCHOR_OFFSET -> {
                val distance = intent.getFloatExtra(EXTRA_DISTANCE, 0f)
                val bearing = intent.getFloatExtra(EXTRA_BEARING, 0f)
                setAnchorWithOffset(distance, bearing)
            }
            ACTION_CLEAR_ANCHOR -> clearAnchor()
            ACTION_SILENCE -> silenceAlarm()
            ACTION_TEST_AUDIO -> testAudio()
            ACTION_TEST_SMS -> testSms()
            else -> {
                handler.removeCallbacks(watchRunnable)
                handler.post(watchRunnable)
            }
        }
        return START_STICKY
    }

    private fun resetAlarmState() {
        alarmActive.value = false
        anchorSet.value = false
        anchorLocation.value = null
        distanceFromAnchor.value = 0f
        smsSent = false
        alarmTriggeredTime = 0L
        stopAlarmSound()
    }

    private fun setAnchor() {
        val current = GpsService.currentLocation.value
        if (current != null) {
            anchorLocation.value = current
            anchorSet.value = true
            smsSent = false
            alarmTriggeredTime = 0L
            silenceAlarm()
            Log.d(TAG, "Anchor set at ${current.latitude}, ${current.longitude}")
            updateNotification("Anchor set — watching")
        }
    }

    private fun setAnchorWithOffset(distanceMetres: Float, bearingDegrees: Float) {
        val current = GpsService.currentLocation.value ?: return
        val earthRadius = 6371000.0
        val lat1 = Math.toRadians(current.latitude)
        val lon1 = Math.toRadians(current.longitude)
        val bearing = Math.toRadians(bearingDegrees.toDouble())
        val d = distanceMetres.toDouble()

        val lat2 = asin(
            sin(lat1) * cos(d / earthRadius) +
            cos(lat1) * sin(d / earthRadius) * cos(bearing)
        )
        val lon2 = lon1 + atan2(
            sin(bearing) * sin(d / earthRadius) * cos(lat1),
            cos(d / earthRadius) - sin(lat1) * sin(lat2)
        )

        val anchorLoc = Location("offset").apply {
            latitude = Math.toDegrees(lat2)
            longitude = Math.toDegrees(lon2)
        }
        anchorLocation.value = anchorLoc
        anchorSet.value = true
        smsSent = false
        alarmTriggeredTime = 0L
        silenceAlarm()
        Log.d(TAG, "Anchor set by offset: ${anchorLoc.latitude}, ${anchorLoc.longitude}")
        updateNotification("Anchor set by offset — watching")
    }

    private fun clearAnchor() {
        Log.d(TAG, "Clearing anchor")
        handler.removeCallbacks(watchRunnable)
        resetAlarmState()
        updateNotification("Anchor watch active")
        handler.post(watchRunnable)
    }

    private fun checkAnchor() {
        val anchor = anchorLocation.value ?: return
        val boat = GpsService.currentLocation.value ?: return
        val distance = boat.distanceTo(anchor)
        distanceFromAnchor.value = distance

        serviceScope.launch {
            val radius = repo.alarmRadius.first()
            val now = SystemClock.elapsedRealtime()

            if (distance > radius) {
                if (!alarmActive.value &&
                    (now - alarmTriggeredTime) > ALARM_COOLDOWN_MS) {
                    Log.w(TAG, "DRAG DETECTED! ${distance}m > ${radius}m")
                    triggerAlarm(distance, radius)
                }
            } else {
                if (alarmActive.value) {
                    Log.d(TAG, "Back inside radius — auto silencing")
                    silenceAlarm()
                }
            }
        }
    }

    private fun triggerAlarm(distance: Float, radius: Float) {
        alarmActive.value = true
        alarmTriggeredTime = SystemClock.elapsedRealtime()
        playAlarmSound()
        updateNotification("ANCHOR DRAG! ${distance.toInt()}m > ${radius.toInt()}m")

        if (!smsSent) {
            serviceScope.launch {
                val number = repo.smsNumber.first()
                val boat = GpsService.currentLocation.value
                if (number.isNotEmpty() && boat != null) {
                    sendSms(
                        number,
                        "ANCHOR DRAG ALARM! Boat: " +
                        "${"%.6f".format(boat.latitude)}," +
                        "${"%.6f".format(boat.longitude)} " +
                        "Distance: ${distance.toInt()}m from anchor"
                    )
                    smsSent = true
                }
            }
        }
    }

    private fun silenceAlarm() {
        alarmActive.value = false
        alarmTriggeredTime = 0L
        stopAlarmSound()
        updateNotification(
            if (anchorSet.value) "Anchor set — watching" else "Anchor watch active")
        Log.d(TAG, "Alarm silenced")
    }

    private fun playAlarmSound() {
        stopAlarmSound()
        serviceScope.launch {
            val soundUriStr = repo.alarmSoundUri.first()
            val soundUri = if (soundUriStr.isNotEmpty()) {
                Uri.parse(soundUriStr)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            }
            try {
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(this@AnchorAlarmService, soundUri)
                    isLooping = true
                    prepare()
                    start()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to play sound: ${e.message}")
            }
        }
    }

    private fun stopAlarmSound() {
        mediaPlayer?.apply {
            try {
                if (isPlaying) stop()
                release()
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping sound: ${e.message}")
            }
        }
        mediaPlayer = null
    }

    private fun sendSms(number: String, message: String) {
        try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            smsManager.sendTextMessage(number, null, message, null, null)
            Log.d(TAG, "SMS sent to $number")
        } catch (e: Exception) {
            Log.e(TAG, "SMS failed: ${e.message}")
        }
    }

    private fun testAudio() {
        playAlarmSound()
        handler.postDelayed({ stopAlarmSound() }, 5000)
    }

    private fun testSms() {
        serviceScope.launch {
            val number = repo.smsNumber.first()
            val boat = GpsService.currentLocation.value
            if (number.isNotEmpty() && boat != null) {
                sendSms(number,
                    "ANCHORWATCH TEST: Position: " +
                    "${"%.6f".format(boat.latitude)}," +
                    "${"%.6f".format(boat.longitude)}")
            } else {
                Log.w(TAG, "Test SMS failed — no number or no GPS")
            }
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Anchor Alarm",
            NotificationManager.IMPORTANCE_HIGH
        ).apply { description = "Anchor drag alarm" }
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
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(watchRunnable)
        stopAlarmSound()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
