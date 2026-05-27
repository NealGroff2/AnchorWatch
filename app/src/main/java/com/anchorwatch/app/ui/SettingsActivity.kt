package com.anchorwatch.app.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.anchorwatch.app.R
import com.anchorwatch.app.repository.SettingsRepository
import com.anchorwatch.app.service.AnchorAlarmService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var repo: SettingsRepository
    private val RINGTONE_PICKER = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        supportActionBar?.title = "Settings"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        repo = SettingsRepository(this)

        val etGpsRefresh = findViewById<EditText>(R.id.etGpsRefresh)
        val etAccuracy = findViewById<EditText>(R.id.etAccuracy)
        val etAlarmRadius = findViewById<EditText>(R.id.etAlarmRadius)
        val etTrackMinDistance = findViewById<EditText>(R.id.etTrackMinDistance)
        val etSmsNumber = findViewById<EditText>(R.id.etSmsNumber)
        val etSmsKeyword = findViewById<EditText>(R.id.etSmsKeyword)
        val btnAlarmSound = findViewById<Button>(R.id.btnAlarmSound)
        val tvAlarmSound = findViewById<TextView>(R.id.tvAlarmSound)
        val btnTestAudio = findViewById<Button>(R.id.btnTestAudio)
        val btnTestSms = findViewById<Button>(R.id.btnTestSms)
        val btnSave = findViewById<Button>(R.id.btnSave)

        lifecycleScope.launch {
            etGpsRefresh.setText((repo.gpsRefreshInterval.first() / 1000).toString())
            etAccuracy.setText(repo.gpsAccuracyThreshold.first().toInt().toString())
            etAlarmRadius.setText(repo.alarmRadius.first().toInt().toString())
            etTrackMinDistance.setText(repo.trackMinDistance.first().toInt().toString())
            etSmsNumber.setText(repo.smsNumber.first())
            etSmsKeyword.setText(repo.smsKeyword.first())

            val soundUri = repo.alarmSoundUri.first()
            if (soundUri.isNotEmpty()) {
                val ringtone = RingtoneManager.getRingtone(
                    this@SettingsActivity, Uri.parse(soundUri))
                tvAlarmSound.text = ringtone?.getTitle(this@SettingsActivity)
                    ?: "Custom sound selected"
            } else {
                tvAlarmSound.text = "No sound selected"
            }
        }

        btnAlarmSound.setOnClickListener {
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Select Alarm Sound")
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            }
            startActivityForResult(intent, RINGTONE_PICKER)
        }

        btnTestAudio.setOnClickListener {
            startService(Intent(this, AnchorAlarmService::class.java)
                .apply { action = AnchorAlarmService.ACTION_TEST_AUDIO })
        }

        btnTestSms.setOnClickListener {
            startService(Intent(this, AnchorAlarmService::class.java)
                .apply { action = AnchorAlarmService.ACTION_TEST_SMS })
        }

        btnSave.setOnClickListener {
            lifecycleScope.launch {
                val refreshSecs = etGpsRefresh.text.toString().toLongOrNull() ?: 3L
                repo.setGpsRefreshInterval(refreshSecs * 1000L)
                repo.setGpsAccuracyThreshold(
                    etAccuracy.text.toString().toFloatOrNull() ?: 15f)
                repo.setAlarmRadius(
                    etAlarmRadius.text.toString().toFloatOrNull() ?: 50f)
                repo.setTrackMinDistance(
                    etTrackMinDistance.text.toString().toFloatOrNull() ?: 5f)
                repo.setSmsNumber(etSmsNumber.text.toString().trim())
                repo.setSmsKeyword(
                    etSmsKeyword.text.toString().trim().uppercase())
                Toast.makeText(
                    this@SettingsActivity,
                    "Settings saved",
                    Toast.LENGTH_SHORT
                ).show()
                finish()
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == RINGTONE_PICKER && resultCode == Activity.RESULT_OK) {
            val uri: Uri? = data?.getParcelableExtra(
                RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            lifecycleScope.launch {
                repo.setAlarmSoundUri(uri?.toString() ?: "")
                val ringtone = if (uri != null)
                    RingtoneManager.getRingtone(this@SettingsActivity, uri)
                else null
                findViewById<TextView>(R.id.tvAlarmSound).text =
                    ringtone?.getTitle(this@SettingsActivity) ?: "No sound selected"
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
