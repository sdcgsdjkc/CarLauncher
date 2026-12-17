<div align="center">

# CarLauncher

**Лаунчер для автомагнитолы на Android: виджеты, музыка и управление машиной на одном экране**

Kotlin · Jetpack Compose · Material 3 · 1280×720 · Android 8+

<img src="docs/renders/home1_dark.png" width="860" alt="Главный экран">

</div>

---

## Что это

Замена стокового лаунчера на китайской магнитоле (платформа FYT / SYU, Unisoc UIS8581A, PowerVR GE8322).
Главный экран собирается из виджетов в сетке 4×2 на нескольких страницах. Нижняя панель всегда под рукой: музыка, навигатор, громкость и время.

Интерфейс рассчитан на слабую графику магнитолы: никакой постоянной анимации на Canvas, статичные свечения вместо живых обоев и облегчённый режим для самых медленных устройств.

## Возможности

| | |
|---|---|
| 🎵 **Музыка** | Трек, обложка и управление для Bluetooth и любого плеера. BT-метаданные приходят напрямую от MCU магнитолы, обложки ищутся через Deezer и iTunes с кэшем на диске |
| 🚗 **Скорость и двигатель** | Спидометр по GPS, данные OBD-II через ELM327 (обороты, температура, нагрузка, напряжение) |
| 🌡 **Салон** | Температура с Bluetooth-термометров и из StarLine |
| 🔑 **StarLine** | Состояние машины и температура, бережный опрос в пределах суточного лимита API |
| 🏠 **Дом** | Свет из Home Assistant одной кнопкой |
| ☁️ **Погода** | Текущая погода и эффекты на экране |
| 🧭 **Навигация** | Компас и быстрый запуск 2ГИС |
| 📱 **Приложения** | Свои ярлыки в виджете и на панели |
| 🎚 **Эквалайзер** | Пресеты, полосы и эффекты |
| 🎨 **Оформление** | Тёмная и светлая темы, 12 вариантов обоев или своё фото, масштаб интерфейса |

## Главный экран

<table>
<tr>
<td><img src="docs/renders/home2_dark.png" alt="Страница 2"></td>
<td><img src="docs/renders/home3_dark.png" alt="Страница 3"></td>
</tr>
<tr>
<td><img src="docs/renders/home1_light.png" alt="Светлая тема"></td>
<td><img src="docs/renders/home2_light.png" alt="Светлая тема, страница 2"></td>
</tr>
<tr>
<td><img src="docs/renders/ha_large.png" alt="Виджет «Дом»"></td>
<td><img src="docs/renders/home3_light.png" alt="Климат, погода, часы"></td>
</tr>
</table>

## Музыка и звук

<table>
<tr>
<td><img src="docs/renders/player.png" alt="Плеер на весь экран"></td>
<td><img src="docs/renders/eq.png" alt="Эквалайзер"></td>
</tr>
<tr>
<td><img src="docs/renders/volume_dark.png" alt="Громкость"></td>
<td><img src="docs/renders/quick.png" alt="Быстрые настройки"></td>
</tr>
</table>

## Ещё раскладки

<table>
<tr>
<td><img src="docs/renders/media_tall_wide.png" alt="Большой плеер"></td>
<td><img src="docs/renders/apps_full_4x2.png" alt="Приложения на весь экран"></td>
</tr>
<tr>
<td><img src="docs/renders/ha_light_theme.png" alt="Дом, светлая тема"></td>
<td><img src="docs/renders/home1_lite1.png" alt="Облегчённый режим"></td>
</tr>
</table>

## Редактор и настройки

<table>
<tr>
<td><img src="docs/renders/audit_edit_mode.png" alt="Редактирование экрана"></td>
<td><img src="docs/renders/settings_2_open.png" alt="Схема страниц и размеры виджетов"></td>
</tr>
<tr>
<td><img src="docs/renders/drawer.png" alt="Все приложения"></td>
<td><img src="docs/renders/a2_theme_light.png" alt="Тема оформления"></td>
</tr>
<tr>
<td><img src="docs/renders/a2_launcher_light.png" alt="Настройки приложений"></td>
<td><img src="docs/renders/a2_ha_settings.png" alt="Home Assistant"></td>
</tr>
</table>

Остальные скриншоты лежат в [`docs/renders`](docs/renders). Их рисуют тесты (Robolectric + Roborazzi) на демо-данных.

## Сборка

Нужны JDK 17 и Android SDK 34.

```bash
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" assembleRelease
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" testDebugUnitTest   # тесты + рендеры в app/build/render
```

Ключи и пароли в репозиторий не входят. Положите их в `local.properties`:

```properties
sdk.dir=/путь/к/Android/sdk

# StarLine (developer.starline.ru)
starline.appId=
starline.secret=
starline.login=
starline.pass=

# Home Assistant
ha.url=
ha.token=
```

Без них приложение работает, просто виджеты StarLine и «Дом» покажут, что не настроены.
Для релизной подписи нужен свой `keystore/keystore.properties` с файлом ключа.

## Особенности магнитол FYT

Заметки о протоколе MCU (Bluetooth-метаданные, подсветка кнопок, коды модулей) собраны в [`docs/fyt-mcu-notes.md`](docs/fyt-mcu-notes.md).
