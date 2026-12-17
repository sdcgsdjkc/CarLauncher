package com.vladislav.carlauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** Данные StarLine для виджета. ok=false + error — показать причину. */
data class StarlineState(
    val engineTempC: Int? = null,
    val cabinTempC: Int? = null,
    val voltage: Float? = null,
    /** Сработал концевик (на Сандеро 1 все двери на одном проводе) — открыта хотя бы одна дверь или багажник. */
    val doorsOpen: Boolean = false,
    val fetchTime: Long = System.currentTimeMillis(),
    val ok: Boolean = false,
    val error: String? = null
)

/**
 * Клиент StarLine Open API (developer.starline.ru).
 * Поток: getCode → getToken → user/login (SHA-1 пароль) → auth.slid (кука slnet) → user_info.
 * Куку slnet и user_id кэшируем; при 401/ошибке переавторизуемся.
 *
 * Нужны: appId + appSecret (регистрация приложения на developer.starline.ru) и логин/пароль StarLine.
 */
class StarlineRepository {
    /** Вызывается перед каждым HTTP-запросом к StarLine — для учёта суточного лимита. */
    var onRequest: (() -> Unit)? = null
    @Volatile private var slnet: String? = null
    @Volatile private var userId: String? = null
    /** slid_token — позволяет продлить сессию одним запросом, без пароля (и без капчи). */
    @Volatile private var slidToken: String? = null
    @Volatile private var sessionTime = 0L

    /** Сохранение сессии между перезапусками магнитолы (иначе каждый старт — вход по паролю → капча). */
    var persist: ((slnet: String?, userId: String?, slidToken: String?, time: Long) -> Unit)? = null

    fun restore(slnet: String?, userId: String?, slidToken: String?, time: Long) {
        this.slnet = slnet; this.userId = userId; this.slidToken = slidToken; sessionTime = time
    }

    private fun sessionFresh() = slnet != null && userId != null &&
        System.currentTimeMillis() - sessionTime < 23 * 3600_000L      // кука slnet живёт 24 ч

    suspend fun fetch(appId: String, appSecret: String, login: String, password: String): StarlineState =
        withContext(Dispatchers.IO) {
            try {
                if (!sessionFresh()) {
                    val err = authorize(appId, appSecret, login, password)
                    if (err != null) return@withContext StarlineState(ok = false, error = err)
                }
                var dev = loadDevice()
                if (dev == null) {                       // кука протухла — одна переавторизация
                    slnet = null; userId = null
                    val err = authorize(appId, appSecret, login, password)
                    if (err != null) return@withContext StarlineState(ok = false, error = err)
                    dev = loadDevice()
                }
                dev ?: return@withContext StarlineState(ok = false, error = "Нет устройства")
                val cs = dev.optJSONObject("car_state")
                fun flag(k: String) = cs?.opt(k).let { it == true || (it is Number && it.toInt() != 0) || it == "1" || it == "true" }
                val doorsOpen = flag("door") || flag("trunk")
                StarlineState(
                    engineTempC = dev.opt("etemp").asIntOrNull(),
                    cabinTempC = dev.opt("ctemp").asIntOrNull(),
                    voltage = dev.opt("battery").asFloatOrNull(),
                    doorsOpen = doorsOpen,
                    ok = true
                )
            } catch (e: Exception) {
                DebugLog.e("Starline", "fetch: ${e.javaClass.simpleName}: ${e.message}")
                StarlineState(ok = false, error = "Ошибка сети")
            }
        }

    /** @return null при успехе, иначе текст ошибки (для виджета). */
    private fun authorize(appId: String, appSecret: String, login: String, password: String): String? {
        // 0) продление по сохранённому slid_token — 1 запрос вместо 4, капчи не бывает
        slidToken?.let { if (slid(it) == null) return null }
        // 1) код приложения
        val code = httpGet("https://id.starline.ru/apiV3/application/getCode?appId=$appId&secret=${md5(appSecret)}")
            ?.let { JSONObject(it) }?.optJSONObject("desc")?.optString("code")
            ?: return "Нет доступа (appId/secret)"
        // 2) токен приложения
        val appToken = httpGet("https://id.starline.ru/apiV3/application/getToken?appId=$appId&secret=${md5(appSecret + code)}")
            ?.let { JSONObject(it) }?.optJSONObject("desc")?.optString("token")
            ?: return "Нет токена приложения"
        // 3) логин пользователя
        val loginResp = httpPost(
            "https://id.starline.ru/apiV3/user/login",
            "login=${enc(login)}&pass=${sha1(password)}",
            mapOf("Token" to appToken)
        ) ?: return "Ошибка входа"
        val lj = JSONObject(loginResp)
        val userToken = lj.optJSONObject("desc")?.optString("user_token")
        if (userToken.isNullOrBlank()) {
            // state 2 = нужен 2FA/СМС, 0 = неверный логин/пароль, иначе captcha
            val st = lj.opt("state")
            return when (st) {
                2 -> "Нужен код из СМС (включите у StarLine вход без 2FA или добавим позже)"
                0 -> if (lj.optJSONObject("desc")?.has("captchaSid") == true) "StarLine просит капчу — подождите час" else "Неверный логин/пароль"
                else -> "Неверный логин/пароль"
            }
        }
        slidToken = userToken
        // 4) веб-сессия (кука slnet)
        return slid(userToken)
    }

    /** auth.slid → кука slnet + user_id. @return null при успехе. Этот запрос ждёт JSON, не form. */
    private fun slid(token: String): String? {
        val (body, cookies) = httpPostWithCookies(
            "https://developer.starline.ru/json/v2/auth.slid",
            JSONObject().put("slid_token", token).toString(),
            contentType = "application/json"
        ) ?: return "Ошибка сессии"
        slnet = cookies["slnet"] ?: return "Нет сессии slnet"
        userId = JSONObject(body).optString("user_id").ifBlank { return "Нет user_id" }
        sessionTime = System.currentTimeMillis()
        persist?.invoke(slnet, userId, token, sessionTime)
        return null
    }

    /** Первое устройство из user_info, либо null если сессия невалидна. */
    private fun loadDevice(): JSONObject? {
        val uid = userId ?: return null
        val cookie = slnet ?: return null
        val resp = httpGet(
            "https://developer.starline.ru/json/v1/user/$uid/user_info",
            mapOf("Cookie" to "slnet=$cookie")
        ) ?: return null
        val devices = JSONObject(resp).optJSONArray("devices") ?: return null
        return if (devices.length() > 0) devices.getJSONObject(0) else null
    }

    // ── HTTP ──
    private fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String? {
        onRequest?.invoke()
        var c: HttpURLConnection? = null
        return try {
            c = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 10000
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
        } catch (e: Exception) { DebugLog.e("Starline", "GET $url: ${e.message}"); null }
        finally { try { c?.disconnect() } catch (_: Exception) {} }
    }

    private fun httpPost(url: String, form: String, headers: Map<String, String> = emptyMap()): String? =
        httpPostWithCookies(url, form, headers)?.first

    /** POST body; возвращает тело + разобранные Set-Cookie (имя→значение). */
    private fun httpPostWithCookies(url: String, body: String, headers: Map<String, String> = emptyMap(),
                                    contentType: String = "application/x-www-form-urlencoded"): Pair<String, Map<String, String>>? {
        onRequest?.invoke()
        var c: HttpURLConnection? = null
        return try {
            c = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true
                connectTimeout = 8000; readTimeout = 10000
                setRequestProperty("Content-Type", contentType)
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val ok = c.responseCode in 200..299
            val body = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            val cookies = mutableMapOf<String, String>()
            c.headerFields["Set-Cookie"]?.forEach { sc ->
                val kv = sc.substringBefore(';').split('=', limit = 2)
                if (kv.size == 2) cookies[kv[0].trim()] = kv[1].trim()
            }
            if (ok) body to cookies else null
        } catch (e: Exception) { DebugLog.e("Starline", "POST $url: ${e.message}"); null }
        finally { try { c?.disconnect() } catch (_: Exception) {} }
    }

    private fun md5(s: String) = hashHex(s, "MD5")
    private fun sha1(s: String) = hashHex(s, "SHA-1")
    private fun hashHex(s: String, algo: String) =
        MessageDigest.getInstance(algo).digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}

private fun Any?.asIntOrNull(): Int? = when (this) {
    is Number -> toInt()
    is String -> toDoubleOrNull()?.toInt()
    else -> null
}
private fun Any?.asFloatOrNull(): Float? = when (this) {
    is Number -> toFloat()
    is String -> toFloatOrNull()
    else -> null
}
