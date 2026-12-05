package com.vladislav.carlauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class WeatherRepository {

    suspend fun fetch(lat: Double, lon: Double): WeatherInfo? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(
                "https://api.open-meteo.com/v1/forecast" +
                "?latitude=${String.format(java.util.Locale.US, "%.4f", lat)}" +
                "&longitude=${String.format(java.util.Locale.US, "%.4f", lon)}" +
                "&current=temperature_2m,weather_code,wind_speed_10m,is_day,apparent_temperature" +
                "&timezone=auto"
            )
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            val text = conn.inputStream.bufferedReader().use { it.readText() }

            val current = JSONObject(text).getJSONObject("current")
            WeatherInfo(
                tempC = current.getDouble("temperature_2m").toFloat(),
                weatherCode = current.getInt("weather_code"),
                windKmh = current.getDouble("wind_speed_10m").toFloat(),
                isDay = if (current.has("is_day")) current.optInt("is_day", 1) == 1 else null,
                feelsC = current.optDouble("apparent_temperature").takeIf { !it.isNaN() }?.toFloat()
            )
        } catch (e: Exception) {
            DebugLog.e("WeatherRepo", "fetch error: ${e.javaClass.simpleName}: ${e.message}")
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }
}
