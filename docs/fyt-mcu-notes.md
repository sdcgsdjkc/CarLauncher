# FYT MCU: что делает стоковый лаунчер (com.android.launcher47, декомпиляция 2026-12-02)

Связь: bindService(action `com.syu.ms.toolkit`, pkg `com.syu.ms`) → IRemoteToolkit.getRemoteModule(id)
→ IRemoteModule: transact 1 = cmd(code, ints, floats, strs) [oneway], 2 = get, 3 = register(cb, code, 1), 4 = unregister.
Это тот же протокол, что в нашем FytMcuBridge. Есть ещё ContentProvider `content://com.syu.ms.provider` (не разобран).

## Подписки стокового лаунчера (модуль: коды)
- 0 MAIN: 0 (источник звука/режим: 1, 3, 8 = радио/плеер…), 4 (фары/ILL), 50 и 60 (ACC on/off), 101, 34, 31
- 1 RADIO: 0, 1 (частота: >5000 = FM ×0.01 МГц, 500..5000 = AM кГц)
- 2 BT: 0 title, 1 artist, 6, 7, 9 (состояние телефона: 0 нет, 2 подключён), 13 play, 15, 29
- 4 SOUND: 0, 2 (громкость), 3 (mute: 0 = звук есть)
- 7 CANBUS: 1000, 1033

## Команды cmd(модуль, код, значение) — НЕ проверены на нашей магнитоле
- (0, 10, -3)  кнопка «Light» — яркость/подсветка по кругу
- (0, 16, 1)   выключить экран
- (0, 20, 1|2) / (0, 20, 10|11) — кнопки виджета (вероятно радио: play/pause, prev/next)
- (0, 24, 0)   открыть навигацию (приложение из persist.sys.navi.packagename)
- (4, 0, -6)   звук: открыть панель/громкость; (4, 0, -5) — mute

## Прочее
- `persist.sys.navi.packagename` — какое приложение MCU считает навигатором (у нас пусто).
- Стоковые лаунчеры держали окна SYSTEM_OVERLAY и окно Google Maps [175,72–885,467] — источник «карты поверх экрана».
  Удалены 2026-12-02 (17,22,27,29 — `pm uninstall --user 0`, вернуть: `cmd package install-existing <pkg>`;
  25,42,44,47,52 — полностью, APK в ~/Downloads/FYT-launchers/).

## Плашка громкости (com.syu.ms 26.0507, декомпиляция 2026-12-02)
- Рисует сам com.syu.ms (uid system): PopupWindow (`ui.a`) поверх своего окна SYSTEM_OVERLAY 1280×720.
- Картинки — в assets APK (`ui/vol/syu_htop/1280/*.png`), с диска не подменяются. APK подписан платформенным ключом,
  root на магнитоле нет → перерисовать стоковую плашку нельзя. Запретить окна через appops тоже нельзя (uid 1000).
- Модуль 4 (SOUND), cmd код 0, значение (`x0.h.x0`): -1 громкость +, -2 громкость −, -5 mute вкл/выкл,
  **-6 показать плашку, -7 скрыть плашку**. Подписка: код 2 = громкость, код 3 = mute (из стокового лаунчера).
- План своего оверлея: слушать 4:2 / 4:3 → сразу cmd(4,0,-7) (скрыть стоковую) → показать свою (TYPE_APPLICATION_OVERLAY).
  Не проверено вживую: успевает ли -7 скрыть стоковую без мигания.
- Подсветка кнопок: в строках com.syu.settings с ходу не нашлась (есть «Ambient Light» как serial-устройство) — искать дальше.

## Подсветка кнопок (RGB) — РЕШЕНО для UIS8581A (8541), 2026-12-02
- На чипе 8541/7731 цвет кнопок задаётся НЕ IPC-командой MCU (код 123 не работает), а нативной
  библиотекой **libsyu_jni.so** (публичная, /system/lib64, есть в public.libraries.txt).
- Класс для JNI: ДОЛЖЕН называться `com.syu.jni.SyuJniNative`, метод `syu_jni_command(int cmd, Object in, Object out)`
  (RegisterNatives привязывает по имени класса). У нас: app/.../com/syu/jni/SyuJniNative.kt + data/ButtonLight.kt.
- Вызов: cmd **16** (SET_LED_COLORS), Bundle{ param0=color, param1=save }. cmd 17 = GET.
- ВАЖНО по дизассемблеру libsyu_jni.so (jni_exe_cmd_set_led_colors):
  - железо берёт из color только МЛАДШИЙ БАЙТ (color & 0xFF) как КОД палитры 0..255, НЕ RGB.
  - применяется только при save != 0 (param1=1). save=0 → ничего не пишет.
  - байт 0 и 255 = выкл; некоторые байты = режим перелива (напр. ~176 замечен).
- Заводские коды (младший байт заводских цветов из com.syu.settings defaultColors):
  red=0x13, orange=0x18, green=0x15, blue=0x3F?/0xFC, white=0xFD, purple=0xC6 — используем как пресеты.
- В лаунчере: Настройки→Дисплей→Подсветка кнопок. 6 пресетов + ползунок кода 0..255 с живым превью (save=1).
- Истинного RGB хардвер не умеет — только фиксированная палитра.
