package com.vladislav.carlauncher.ui

/**
 * Тексты для водителя поверх служебных значений (аудит 2). Логика данных не меняется:
 * ViewModel/репозитории по-прежнему отдают свои строки-маркеры, здесь — только то, что видно на экране.
 */

/** Маркеры «ничего не играет» из ViewModel (по ним работает логика — сами строки не трогаем). */
private const val MEDIA_NO_TITLE = "Воспроизведение"
private const val MEDIA_NO_ARTIST = "Нет медиа"

fun hasMediaTrack(title: String): Boolean = title.isNotBlank() && title != MEDIA_NO_TITLE

/** Название трека для экрана: заглушка «Воспроизведение» → «Ничего не играет» (аудит 2, #12). */
fun mediaTitleText(title: String): String = if (hasMediaTrack(title)) title else "Ничего не играет"

/** Исполнитель для экрана: заглушка «Нет медиа» → подсказка, что делать. */
fun mediaArtistText(title: String, artist: String): String = when {
    !hasMediaTrack(title) && (artist.isBlank() || artist == MEDIA_NO_ARTIST) -> "Включите музыку на телефоне"
    artist == MEDIA_NO_ARTIST -> ""
    else -> artist
}

/**
 * Ошибки StarLine / Home Assistant понятными словами (аудит 2, #11).
 * Неизвестные строки показываются как есть.
 */
fun friendlyError(error: String?): String? {
    if (error.isNullOrBlank()) return error
    val e = error.lowercase()
    return when {
        // StarLine
        "slnet" in e || "user_id" in e || "токена приложения" in e || "ошибка сессии" in e || "ошибка входа" in e ->
            "Не удалось войти в StarLine. Повторим сами"
        "appid" in e || "secret" in e -> "StarLine отклонил ключ приложения"
        "смс" in e || "2fa" in e -> "StarLine просит код из СМС — отключите двухфакторный вход"
        "логин" in e && "пароль" in e -> "StarLine: неверный логин или пароль"
        "нет устройства" in e -> "Машина не найдена в аккаунте StarLine"
        "ошибка сети" in e -> "Нет связи"
        // Home Assistant
        "ha недоступен" in e -> "Дом не отвечает. Повторим сами"
        "неверный токен" in e -> "Дом отклонил доступ — нужен новый токен"
        "local.properties" in e || "не заданы адрес" in e -> "Дом не подключён: адрес задаётся при сборке"
        else -> error
    }
}

/** Названия встроенных пресетов эквалайзера Android по-русски (аудит 2, #17). */
fun eqPresetRu(name: String): String = when (name.trim().lowercase()) {
    "normal" -> "Обычный"
    "classical" -> "Классика"
    "dance" -> "Танцевальный"
    "flat" -> "Ровный"
    "folk" -> "Фолк"
    "heavy metal" -> "Метал"
    "hip hop" -> "Хип-хоп"
    "jazz" -> "Джаз"
    "pop" -> "Поп"
    "rock" -> "Рок"
    "latin" -> "Латино"
    "bass", "bass boost" -> "Больше баса"
    "vocal", "voice" -> "Голос"
    else -> name
}
