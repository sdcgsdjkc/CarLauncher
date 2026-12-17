package com.vladislav.carlauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Один светильник из Home Assistant. */
data class HaLight(
    val entityId: String,
    val name: String,
    val on: Boolean,
    val available: Boolean = true
)

/** Состояние виджета «Дом». ok=false + error — показать причину. */
data class HaState(
    val lights: List<HaLight> = emptyList(),
    val ok: Boolean = false,
    val error: String? = null,
    val fetchTime: Long = System.currentTimeMillis()
)

/**
 * Клиент REST API Home Assistant (/api/states, /api/services).
 * Авторизация — долгоживущий токен (Профиль → Безопасность в HA).
 */
class HomeAssistantRepository {

    /** Все светильники HA (для выбора в настройках). Скрытые подсветки клавиш отсеиваем по имени. */
    suspend fun fetchAllLights(baseUrl: String, token: String): HaState = withContext(Dispatchers.IO) {
        try {
            val (code, body) = request("GET", "$baseUrl/api/states", token)
            if (code == 401) return@withContext HaState(error = "Неверный токен")
            if (code !in 200..299 || body == null) return@withContext HaState(error = "HA недоступен ($code)")
            val arr = JSONArray(body)
            val lights = (0 until arr.length()).map { arr.getJSONObject(it) }
                .filter { it.optString("entity_id").startsWith("light.") }
                .map { it.toLight() }
                .filterNot { it.entityId.endsWith("_backlight") }
                .sortedBy { it.name }
            HaState(lights = lights, ok = true)
        } catch (e: Exception) {
            DebugLog.e("HA", "fetchAll: ${e.javaClass.simpleName}: ${e.message}")
            HaState(error = "Нет связи с домом")
        }
    }

    /** Состояние выбранных сущностей в заданном порядке. */
    suspend fun fetch(baseUrl: String, token: String, entityIds: List<String>): HaState = withContext(Dispatchers.IO) {
        try {
            val lights = mutableListOf<HaLight>()
            for (id in entityIds) {
                val (code, body) = request("GET", "$baseUrl/api/states/$id", token)
                when {
                    code == 401 -> return@withContext HaState(error = "Неверный токен")
                    code == 404 -> lights += HaLight(id, id.substringAfter('.'), on = false, available = false)
                    code !in 200..299 || body == null -> return@withContext HaState(error = "HA недоступен ($code)")
                    else -> lights += JSONObject(body).toLight()
                }
            }
            HaState(lights = lights, ok = true)
        } catch (e: Exception) {
            DebugLog.e("HA", "fetch: ${e.javaClass.simpleName}: ${e.message}")
            HaState(error = "Нет связи с домом")
        }
    }

    /** Переключить свет. @return true, если HA принял команду. */
    suspend fun toggle(baseUrl: String, token: String, entityId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val domain = entityId.substringBefore('.')
            val (code, _) = request("POST", "$baseUrl/api/services/$domain/toggle", token,
                JSONObject().put("entity_id", entityId).toString())
            code in 200..299
        } catch (e: Exception) {
            DebugLog.e("HA", "toggle $entityId: ${e.message}")
            false
        }
    }

    private fun JSONObject.toLight(): HaLight {
        val id = optString("entity_id")
        val st = optString("state")
        val name = optJSONObject("attributes")?.optString("friendly_name")?.takeIf { it.isNotBlank() }
            ?: id.substringAfter('.')
        return HaLight(id, name, on = st == "on", available = st != "unavailable" && st != "unknown")
    }

    private fun request(method: String, url: String, token: String, body: String? = null): Pair<Int, String?> {
        var c: HttpURLConnection? = null
        return try {
            c = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 8000; readTimeout = 10000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
                if (body != null) doOutput = true
            }
            if (body != null) c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val text = if (code in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
            code to text
        } finally {
            try { c?.disconnect() } catch (_: Exception) {}
        }
    }
}
