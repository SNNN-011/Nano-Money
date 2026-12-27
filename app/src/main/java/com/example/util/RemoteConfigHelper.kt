package com.example.util

import com.example.util.SecureLog
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object RemoteConfigHelper {
    private const val TAG = "RemoteConfigHelper"

    private val _welcomeMessage = MutableStateFlow("Selamat Datang!")
    val welcomeMessage: StateFlow<String> = _welcomeMessage.asStateFlow()

    private val _welcomeMessageColor = MutableStateFlow("#4682B4") // SteelBlue default
    val welcomeMessageColor: StateFlow<String> = _welcomeMessageColor.asStateFlow()

    private val _showNewFeature = MutableStateFlow(false)
    val showNewFeature: StateFlow<Boolean> = _showNewFeature.asStateFlow()

    private val _enableTelemetry = MutableStateFlow(false) // M15: default OFF (opt-in lokal)
    val enableTelemetry: StateFlow<Boolean> = _enableTelemetry.asStateFlow()

    private val _preventScreenshot = MutableStateFlow(true)
    val preventScreenshot: StateFlow<Boolean> = _preventScreenshot.asStateFlow()

    private var initialized = false

    @Synchronized
    fun initAndFetchConfig() {
        if (initialized) return
        val remoteConfig = FirebaseRemoteConfig.getInstance()
        
        val cacheExpiration = if (com.example.BuildConfig.DEBUG) 0L else 3600L
        val configSettings = FirebaseRemoteConfigSettings.Builder()
            .setMinimumFetchIntervalInSeconds(cacheExpiration)
            .build()
        remoteConfig.setConfigSettingsAsync(configSettings)

        val defaultValues = mapOf(
            "welcome_message" to "Selamat Datang!",
            "welcome_message_color" to "#4682B4",
            "show_new_feature" to false,
            "enable_telemetry" to false, // M15: remote tidak boleh menyalakan telemetri
            "prevent_screenshot" to true
        )
        remoteConfig.setDefaultsAsync(defaultValues)

        fetchConfig(remoteConfig)

        remoteConfig.addOnConfigUpdateListener(object : ConfigUpdateListener {
            override fun onUpdate(configUpdate : ConfigUpdate) {
                SecureLog.d(TAG, "Konfigurasi diperbarui: ${configUpdate.updatedKeys}")
                if (configUpdate.updatedKeys.contains("welcome_message") || 
                    configUpdate.updatedKeys.contains("welcome_message_color") || 
                    configUpdate.updatedKeys.contains("show_new_feature") ||
                    configUpdate.updatedKeys.contains("enable_telemetry") ||
                    configUpdate.updatedKeys.contains("prevent_screenshot")) {
                    remoteConfig.activate().addOnCompleteListener { 
                        updateValues(remoteConfig)
                    }
                }
            }

            override fun onError(error: FirebaseRemoteConfigException) {
                SecureLog.w(TAG, "Gagal mendengarkan update konfigurasi.", error)
            }
        })
        initialized = true
    }

    private fun fetchConfig(remoteConfig: FirebaseRemoteConfig) {
        remoteConfig.fetchAndActivate()
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val updated = task.result
                    SecureLog.d(TAG, "Konfigurasi berhasil diambil. Updated: $updated")
                    updateValues(remoteConfig)
                } else {
                    SecureLog.d(TAG, "Gagal mengambil konfigurasi")
                }
            }
    }

    private fun updateValues(remoteConfig: FirebaseRemoteConfig) {
        _welcomeMessage.value = remoteConfig.getString("welcome_message")
        
        val colorParam = remoteConfig.getString("welcome_message_color")
        if (colorParam.matches(Regex("^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$"))) {
            _welcomeMessageColor.value = colorParam
        }
        
        _showNewFeature.value = remoteConfig.getBoolean("show_new_feature")

        // M15: telemetri murni opt-in lokal user (default OFF) — Remote Config tidak bisa
        // menyalakan maupun mematikan. Flow ini hanya mencerminkan status lokal yang nyata.
        _enableTelemetry.value = TelemetryHelper.isOptedInLocally()

        // M16: remote hanya boleh memperkuat proteksi screenshot; penggabungan dengan
        // pref lokal user dilakukan di MainActivity (efektif = lokal OR remote).
        _preventScreenshot.value = remoteConfig.getBoolean("prevent_screenshot")
    }
}
