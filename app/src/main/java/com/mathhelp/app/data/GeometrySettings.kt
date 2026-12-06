package com.mathhelp.app.data

import android.content.Context
import com.mathhelp.app.BuildConfig

data class GeometrySettings(val baseUrl: String, val model: String, val apiKey: String)

class GeometrySettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("geometry_settings", Context.MODE_PRIVATE)
    fun load() = GeometrySettings(
        preferences.getString("baseUrl", BuildConfig.GEOMETRY_BASE_URL).orEmpty(),
        preferences.getString("model", BuildConfig.GEOMETRY_MODEL).orEmpty(),
        preferences.getString("apiKey", BuildConfig.GEOMETRY_API_KEY).orEmpty()
    )
    fun save(settings: GeometrySettings) {
        preferences.edit().putString("baseUrl", settings.baseUrl.trim())
            .putString("model", settings.model.trim()).putString("apiKey", settings.apiKey.trim()).apply()
    }
}
