package com.vladislav.carlauncher.data

data class Obd2Data(
    val rpm: Int = 0,
    val voltage: Float = 0f,
    val coolantTemp: Int = -40,
    val engineLoad: Int = 0,
    val throttle: Int = 0,
    val intakeTemp: Int = -40,
    val fuelLevel: Int = -1,
    val obdSpeed: Int = -1,
    val shortFuelTrim: Float = 0f,
    val longFuelTrim: Float = 0f,
    val timingAdvance: Float = 0f,
    val runTimeSecs: Int = 0,
    val milOn: Boolean = false,
    val dtcCount: Int = 0,
    val dtcCodes: List<String> = emptyList()
)

enum class Obd2State {
    DISCONNECTED, CONNECTING, CONNECTED, ERROR
}
