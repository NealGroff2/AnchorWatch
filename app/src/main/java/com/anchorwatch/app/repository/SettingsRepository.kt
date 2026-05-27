package com.anchorwatch.app.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "anchorwatch_settings")

class SettingsRepository(private val context: Context) {

    companion object {
        val GPS_REFRESH_INTERVAL = longPreferencesKey("gps_refresh_interval")
        val GPS_ACCURACY_THRESHOLD = floatPreferencesKey("gps_accuracy_threshold")
        val ALARM_RADIUS = floatPreferencesKey("alarm_radius")
        val SMS_NUMBER = stringPreferencesKey("sms_number")
        val SMS_KEYWORD = stringPreferencesKey("sms_keyword")
        val ALARM_SOUND_URI = stringPreferencesKey("alarm_sound_uri")
        val TRACK_MIN_DISTANCE = floatPreferencesKey("track_min_distance")

        const val DEFAULT_GPS_REFRESH_MS = 3000L
        const val DEFAULT_ACCURACY_THRESHOLD_M = 15f
        const val DEFAULT_ALARM_RADIUS_M = 50f
        const val DEFAULT_SMS_NUMBER = ""
        const val DEFAULT_SMS_KEYWORD = "POSITION"
        const val DEFAULT_ALARM_SOUND_URI = ""
        const val DEFAULT_TRACK_MIN_DISTANCE_M = 5f
    }

    val gpsRefreshInterval: Flow<Long> = context.dataStore.data
        .map { it[GPS_REFRESH_INTERVAL] ?: DEFAULT_GPS_REFRESH_MS }

    val gpsAccuracyThreshold: Flow<Float> = context.dataStore.data
        .map { it[GPS_ACCURACY_THRESHOLD] ?: DEFAULT_ACCURACY_THRESHOLD_M }

    val alarmRadius: Flow<Float> = context.dataStore.data
        .map { it[ALARM_RADIUS] ?: DEFAULT_ALARM_RADIUS_M }

    val smsNumber: Flow<String> = context.dataStore.data
        .map { it[SMS_NUMBER] ?: DEFAULT_SMS_NUMBER }

    val smsKeyword: Flow<String> = context.dataStore.data
        .map { it[SMS_KEYWORD] ?: DEFAULT_SMS_KEYWORD }

    val alarmSoundUri: Flow<String> = context.dataStore.data
        .map { it[ALARM_SOUND_URI] ?: DEFAULT_ALARM_SOUND_URI }

    val trackMinDistance: Flow<Float> = context.dataStore.data
        .map { it[TRACK_MIN_DISTANCE] ?: DEFAULT_TRACK_MIN_DISTANCE_M }

    suspend fun setGpsRefreshInterval(value: Long) {
        context.dataStore.edit { it[GPS_REFRESH_INTERVAL] = value }
    }

    suspend fun setGpsAccuracyThreshold(value: Float) {
        context.dataStore.edit { it[GPS_ACCURACY_THRESHOLD] = value }
    }

    suspend fun setAlarmRadius(value: Float) {
        context.dataStore.edit { it[ALARM_RADIUS] = value }
    }

    suspend fun setSmsNumber(value: String) {
        context.dataStore.edit { it[SMS_NUMBER] = value }
    }

    suspend fun setSmsKeyword(value: String) {
        context.dataStore.edit { it[SMS_KEYWORD] = value }
    }

    suspend fun setAlarmSoundUri(value: String) {
        context.dataStore.edit { it[ALARM_SOUND_URI] = value }
    }

    suspend fun setTrackMinDistance(value: Float) {
        context.dataStore.edit { it[TRACK_MIN_DISTANCE] = value }
    }
}
