package com.vladislav.carlauncher.data

import androidx.compose.material.icons.rounded.*

enum class WidgetType {
    SPEED, WEATHER, APPS, MEDIA, CLOCK, APP, NAV, SYSTEM, OBD, THERMOMETER, STARLINE, HOME_ASSISTANT, CAR;

    fun label(): String = when (this) {
        SPEED   -> "Скорость"
        WEATHER -> "Погода"
        APPS    -> "Приложения"
        MEDIA   -> "Музыка"
        CLOCK   -> "Часы"
        APP     -> "Приложение"
        NAV     -> "Навигация"
        SYSTEM  -> "Система"
        OBD     -> "Двигатель"
        THERMOMETER -> "Климат"
        STARLINE -> "Салон"
        HOME_ASSISTANT -> "Дом"
        CAR -> "Машина"
    }

    /** Иконка для настроек/превью */
    fun icon(): androidx.compose.ui.graphics.vector.ImageVector = when (this) {
        SPEED -> androidx.compose.material.icons.Icons.Rounded.Speed
        WEATHER -> androidx.compose.material.icons.Icons.Rounded.WbCloudy
        APPS -> androidx.compose.material.icons.Icons.Rounded.Apps
        MEDIA -> androidx.compose.material.icons.Icons.Rounded.MusicNote
        CLOCK -> androidx.compose.material.icons.Icons.Rounded.Schedule
        APP -> androidx.compose.material.icons.Icons.Rounded.Launch
        NAV -> androidx.compose.material.icons.Icons.Rounded.Navigation
        SYSTEM -> androidx.compose.material.icons.Icons.Rounded.Memory
        OBD -> androidx.compose.material.icons.Icons.Rounded.DirectionsCar
        THERMOMETER -> androidx.compose.material.icons.Icons.Rounded.Thermostat
        STARLINE -> androidx.compose.material.icons.Icons.Rounded.Weekend
        HOME_ASSISTANT -> androidx.compose.material.icons.Icons.Rounded.Home
        CAR -> androidx.compose.material.icons.Icons.Rounded.DirectionsCarFilled
    }

    fun description(): String = when (this) {
        SPEED   -> "С адаптера OBD-II или по GPS"
        WEATHER -> "Температура и условия"
        APPS    -> "Избранные приложения"
        MEDIA   -> "Текущий трек и обложка"
        CLOCK   -> "Большие часы"
        APP     -> "Быстрый запуск приложения"
        NAV     -> "Компас и карты"
        SYSTEM  -> "Память, процессор, температура"
        OBD     -> "Обороты, напряжение, температура (OBD-II)"
        THERMOMETER -> "Bluetooth-термометры Xiaomi"
        STARLINE -> "Температура салона (StarLine)"
        HOME_ASSISTANT -> "Свет дома (Home Assistant)"
        CAR -> "Двери, салон, двигатель, АКБ (StarLine)"
    }
}

data class HomeWidgetConfig(
    val type: WidgetType,
    val colSpan: Int = 1,
    val rowSpan: Int = 2,
    val extra: String? = null,
    /** Закреплённое место на сетке: страница*8 + ряд*4 + колонка. null — первое свободное место. */
    val pos: Int? = null
) {
    fun serialize(): String {
        val base = "${type.name}:$colSpan:$rowSpan" + (pos?.let { ":@$it" } ?: "")
        return if (extra != null) "$base:$extra" else base
    }

    companion object {
        fun deserialize(str: String): HomeWidgetConfig? {
            val parts = str.split(":")
            if (parts.isEmpty()) return null
            val type = try { WidgetType.valueOf(parts[0]) } catch (_: Exception) { return null }

            // New format: TYPE:COLSPAN:ROWSPAN[:EXTRA]
            val col = parts.getOrNull(1)?.toIntOrNull()
            if (col != null) {
                val row = parts.getOrNull(2)?.toIntOrNull()
                if (row != null) {
                    // Необязательное место «@N» сразу после размеров
                    val pos = parts.getOrNull(3)?.takeIf { it.startsWith("@") }?.drop(1)?.toIntOrNull()?.takeIf { it >= 0 }
                    val extraFrom = if (parts.getOrNull(3)?.startsWith("@") == true) 4 else 3
                    val extra = if (parts.size > extraFrom) parts.subList(extraFrom, parts.size).joinToString(":") else null
                    return HomeWidgetConfig(type, col.coerceIn(1, 4), row.coerceIn(1, 2), extra, pos)
                }
            }

            // Old format migration: TYPE:S/M/L[:EXTRA]
            val (cs, rs) = when (parts.getOrNull(1)) {
                "S" -> 1 to 1
                "L" -> 2 to 2
                else -> 1 to 2
            }
            val extra = if (parts.size > 2) parts.subList(2, parts.size).joinToString(":") else null
            return HomeWidgetConfig(type, cs, rs, extra)
        }

        val DEFAULT = listOf(
            HomeWidgetConfig(WidgetType.SPEED, 1, 2),
            HomeWidgetConfig(WidgetType.MEDIA, 2, 2),
            HomeWidgetConfig(WidgetType.APPS, 1, 2)
        )
    }
}
