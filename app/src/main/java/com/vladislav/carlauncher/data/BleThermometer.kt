package com.vladislav.carlauncher.data

data class BleThermometer(
    val mac: String,
    val name: String = "",
    val zone: String = "Салон",
    val temperature: Float = Float.NaN,
    val humidity: Int = -1,
    val battery: Int = -1,
    val connected: Boolean = false
) {
    companion object {
        val ZONES = listOf("Салон", "Багажник", "Улица", "Капот", "Другое")
    }
}
