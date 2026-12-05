package com.vladislav.carlauncher.data

data class WeatherInfo(
    val tempC: Float,
    val weatherCode: Int,
    val windKmh: Float,
    val fetchTime: Long = System.currentTimeMillis(),
    /** День/ночь для этих координат от Open-Meteo (точнее, чем по часам: зимой темнеет в 17:00). null — нет данных */
    val isDay: Boolean? = null,
    /** «Ощущается как», °C. null — нет данных */
    val feelsC: Float? = null
)

fun WeatherInfo.emoji(): String = when (weatherCode) {
    0            -> "☀"
    1, 2         -> "⛅"
    3            -> "☁"
    in 45..48    -> "🌫"
    in 51..67    -> "🌧"
    in 71..77    -> "❄"
    in 80..82    -> "🌦"
    in 95..99    -> "⛈"
    else         -> "🌡"
}

fun WeatherInfo.condition(): String = when (weatherCode) {
    0            -> "Ясно"
    1, 2         -> "Облачно"
    3            -> "Пасмурно"
    in 45..48    -> "Туман"
    in 51..55    -> "Морось"
    in 61..65    -> "Дождь"
    in 66..67    -> "Ледяной дождь"
    in 71..77    -> "Снег"
    in 80..82    -> "Ливень"
    in 95..99    -> "Гроза"
    else         -> "—"
}
