package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ThemePreferenceStore {
    private const val PREFS_NAME = "framepilot_prefs"
    private const val KEY_DARK_MODE = "dark_mode_enabled"

    private val _isDarkMode = MutableStateFlow(true)
    val isDarkMode: StateFlow<Boolean> = _isDarkMode.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _isDarkMode.value = prefs.getBoolean(KEY_DARK_MODE, true)
            initialized = true
        }
    }

    fun setDarkMode(context: Context, dark: Boolean) {
        _isDarkMode.value = dark
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DARK_MODE, dark)
            .apply()
    }

    fun toggleDarkMode(context: Context) {
        setDarkMode(context, !_isDarkMode.value)
    }
}
