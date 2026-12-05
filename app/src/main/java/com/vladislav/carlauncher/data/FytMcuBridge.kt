package com.vladislav.carlauncher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel

/**
 * IPC bridge to FYT MCU service (com.syu.ms).
 *
 * Supports multiple modules:
 *   - Module 0 (Main): illumination, speed, ACC
 *   - Module 2 (Bluetooth): A2DP metadata (artist, title, play state, etc.)
 *
 * AIDL descriptors (from autolib.jar):
 *   - com.syu.ipc.IRemoteToolkit  (transaction 1 = getRemoteModule)
 *   - com.syu.ipc.IRemoteModule   (transaction 3 = register, 4 = unregister, 2 = get)
 *   - com.syu.ipc.IModuleCallback  (transaction 1 = update)
 */
class FytMcuBridge(private val context: Context) {

    companion object {
        private const val TAG = "FytMCU"
        private const val SYU_PKG = "com.syu.ms"
        private const val SYU_ACTION = "com.syu.ms.toolkit"

        private const val DESC_TOOLKIT = "com.syu.ipc.IRemoteToolkit"
        private const val DESC_MODULE = "com.syu.ipc.IRemoteModule"
        private const val DESC_CALLBACK = "com.syu.ipc.IModuleCallback"

        // Module IDs
        const val MODULE_MAIN = 0
        const val MODULE_BT = 2
        const val MODULE_SOUND = 4

        // Module 4 (Sound) — из декомпиляции стокового лаунчера и com.syu.ms
        const val SOUND_VOLUME = 2     // ints[0] = громкость
        const val SOUND_MUTE = 3       // ints[0] != 0 → звук выключен
        const val SOUND_CMD = 0        // cmd-код; значения ниже
        const val SOUND_VOL_UP = -1
        const val SOUND_VOL_DOWN = -2
        const val SOUND_MUTE_TOGGLE = -5
        const val SOUND_BAR_SHOW = -6  // показать стоковую плашку громкости
        const val SOUND_BAR_HIDE = -7  // скрыть стоковую плашку громкости

        // Module 0 (Main) codes
        const val CODE_ILL = 4       // Illumination: 0=day, 1=night
        const val CODE_SPEED = 60    // Car speed
        const val CODE_ACC = 0       // ACC state
        const val MAIN_SEVEN_LIGHT = 123  // подсветка кнопок: ints=[mode, argb]; mode 0=цвет, 2=авто

        // Module 2 (Bluetooth) codes — confirmed via live testing on Mekede X20 Pro
        const val BT_TITLE = 0         // Track title (strings[0])
        const val BT_ARTIST = 1        // Artist name (strings[0])
        const val BT_DURATION = 2      // Duration in ms (ints[0])
        const val BT_PHONE_MAC = 6     // Phone BT MAC (strings[0])
        const val BT_PHONE_NAME = 7    // Phone name (strings[0])
        const val BT_PHONE_STATE = 9   // Phone call state (ints[0])
        const val BT_CONNECTED = 10    // BT connection state (ints[0])
        const val BT_PLAY_STATE = 13   // Play/pause (ints[0]: 0=pause, 1=play)
        const val BT_HU_MAC = 14       // Head unit BT MAC (strings[0])
        const val BT_HU_NAME = 15      // Head unit BT name (strings[0])
        const val BT_ALBUM = 26        // Album name (strings[0])
        const val BT_POSITION = 28     // Position in ms (ints[0], updates ~1/s)
        const val BT_A2DP_STATE = 29   // A2DP connection (ints[0])
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var toolkit: IBinder? = null
    private var bound = false

    /** Когда последний раз пришло событие BT от MCU (для определения «тихо отвалившейся» подписки). */
    @Volatile var lastBtEventMs = 0L
        private set

    /** Процесс com.syu.ms умер — сбрасываем состояние и переподключаемся. */
    private val deathRecipient = IBinder.DeathRecipient {
        DebugLog.w(TAG, "com.syu.ms died — reconnecting")
        mainHandler.post { reconnect() }
    }
    private var retryDelayMs = 2000L
    private val retryBind = Runnable { if (toolkit == null) reconnect() }

    // Module 0
    private var mainModule: IBinder? = null
    private var mainCallbackBinder: IBinder? = null

    // Module 2
    private var btModule: IBinder? = null
    private var btCallbackBinder: IBinder? = null

    /** Module 0 callback: (code, ints, floats, strings) */
    var onUpdate: ((code: Int, ints: IntArray?, floats: FloatArray?, strings: Array<String>?) -> Unit)? = null

    // Module 4 (Sound)
    private var soundModule: IBinder? = null
    private var soundCallbackBinder: IBinder? = null
    /** Module 4 (Sound) callback: громкость и mute */
    var onSoundUpdate: ((code: Int, ints: IntArray?) -> Unit)? = null

    private fun initSoundModule() {
        soundModule = getRemoteModule(MODULE_SOUND)
        val module = soundModule ?: run { DebugLog.w(TAG, "getRemoteModule(4) returned null"); return }
        val cb = createCallbackBinder("Sound") { code, ints, _, _ -> onSoundUpdate?.invoke(code, ints) }
        soundCallbackBinder = cb
        for (code in intArrayOf(SOUND_VOLUME, SOUND_MUTE)) registerCallback(module, cb, code)
    }

    /** Команда главному модулю (0). */
    fun mainCmd(code: Int, ints: IntArray) {
        val module = mainModule ?: return
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESC_MODULE)
            data.writeInt(code); data.writeIntArray(ints); data.writeFloatArray(null); data.writeStringArray(null)
            module.transact(1, data, null, IBinder.FLAG_ONEWAY)
        } catch (e: Exception) { DebugLog.e(TAG, "mainCmd($code) failed: ${e.message}") } finally { data.recycle() }
    }

    /** Цвет подсветки кнопок. argb — обычный Color.argb; mode 2 = авто (цвет игнорируется). */
    fun setButtonBacklight(argb: Int, auto: Boolean = false) {
        mainCmd(MAIN_SEVEN_LIGHT, if (auto) intArrayOf(2, 0) else intArrayOf(0, argb))
    }

    /** Абсолютная установка громкости: Sound cmd 0 с положительным значением (= штатный setVol). */
    fun setVolumeAbs(level: Int) = soundCmd(level.coerceAtLeast(0))

    /** Команда звуковому модулю (cmd код 0): SOUND_VOL_UP, SOUND_MUTE_TOGGLE, SOUND_BAR_HIDE… */
    fun soundCmd(value: Int) {
        val module = soundModule ?: return
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESC_MODULE)
            data.writeInt(SOUND_CMD)
            data.writeIntArray(intArrayOf(value))
            data.writeFloatArray(null)
            data.writeStringArray(null)
            module.transact(1, data, null, IBinder.FLAG_ONEWAY)
        } catch (e: Exception) {
            DebugLog.e(TAG, "soundCmd($value) failed: ${e.message}")
        } finally {
            data.recycle()
        }
    }

    /** Module 2 (BT) callback: (code, ints, floats, strings) */
    var onBtUpdate: ((code: Int, ints: IntArray?, floats: FloatArray?, strings: Array<String>?) -> Unit)? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            DebugLog.d(TAG, "Service connected: $name")
            toolkit = binder
            retryDelayMs = 2000L
            mainHandler.removeCallbacks(retryBind)
            try { binder?.linkToDeath(deathRecipient, 0) } catch (_: Exception) {}
            try {
                initMainModule()
                initBtModule()
                initSoundModule()
            } catch (e: Exception) {
                DebugLog.e(TAG, "Failed to init modules: ${e.message}")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            DebugLog.w(TAG, "Service disconnected")
            toolkit = null
            mainModule = null
            btModule = null
            mainCallbackBinder = null
            btCallbackBinder = null
            // Обычно Android сам переподключит (BIND_AUTO_CREATE). Если за 5 с не вышло — пересоздаём привязку.
            mainHandler.removeCallbacks(retryBind)
            mainHandler.postDelayed(retryBind, 5000)
        }
    }

    private fun initMainModule() {
        mainModule = getRemoteModule(MODULE_MAIN)
        val module = mainModule ?: run {
            DebugLog.w(TAG, "getRemoteModule(0) returned null")
            return
        }
        DebugLog.d(TAG, "Got main module, registering for ILL")
        val cb = createCallbackBinder("Main") { code, ints, flts, strs ->
            onUpdate?.invoke(code, ints, flts, strs)
        }
        mainCallbackBinder = cb
        registerCallback(module, cb, CODE_ILL)
        readAndDispatch(module, CODE_ILL) { code, ints, flts, strs ->
            onUpdate?.invoke(code, ints, flts, strs)
        }
    }

    private fun initBtModule() {
        btModule = getRemoteModule(MODULE_BT)
        val module = btModule ?: run {
            DebugLog.w(TAG, "getRemoteModule(2) returned null")
            return
        }
        DebugLog.d(TAG, "Got BT module, registering for BT codes")
        val cb = createCallbackBinder("BT") { code, ints, flts, strs ->
            lastBtEventMs = System.currentTimeMillis()
            onBtUpdate?.invoke(code, ints, flts, strs)
        }
        btCallbackBinder = cb

        // Register for all known BT codes
        val btCodes = intArrayOf(
            BT_TITLE, BT_ARTIST, BT_DURATION, BT_PLAY_STATE,
            BT_ALBUM, BT_POSITION, BT_CONNECTED, BT_A2DP_STATE,
            BT_PHONE_NAME, BT_PHONE_STATE
        )
        for (code in btCodes) {
            registerCallback(module, cb, code)
        }

        // Read current BT state (успешное чтение = связь жива → обновляем отметку)
        for (code in btCodes) {
            readAndDispatch(module, code) { c, ints, flts, strs ->
                lastBtEventMs = System.currentTimeMillis()
                onBtUpdate?.invoke(c, ints, flts, strs)
            }
        }
    }

    fun bind() {
        if (bound) return
        try {
            val intent = Intent(SYU_ACTION).setPackage(SYU_PKG)
            bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
            DebugLog.d(TAG, "bindService: $bound")
        } catch (e: Exception) {
            DebugLog.e(TAG, "bindService failed: ${e.message}")
        }
        // При загрузке магнитолы com.syu.ms может ещё не стартовать — повторяем с нарастающей паузой
        if (!bound || toolkit == null) {
            mainHandler.removeCallbacks(retryBind)
            mainHandler.postDelayed(retryBind, retryDelayMs)
            retryDelayMs = (retryDelayMs * 2).coerceAtMost(30_000L)
        }
    }

    /** Полное переподключение: отвязаться и привязаться заново. */
    fun reconnect() {
        try { toolkit?.unlinkToDeath(deathRecipient, 0) } catch (_: Exception) {}
        try { if (bound) context.unbindService(connection) } catch (_: Exception) {}
        bound = false
        toolkit = null; mainModule = null; btModule = null; soundModule = null
        mainCallbackBinder = null; btCallbackBinder = null; soundCallbackBinder = null
        bind()
    }

    /** Связь жива? (процесс com.syu.ms и модуль BT отвечают) */
    fun isAlive(): Boolean =
        toolkit?.isBinderAlive == true && btModule?.isBinderAlive == true

    /**
     * Переподписаться на события BT без разрыва связи. После сна магнитолы (ACC off/on)
     * com.syu.ms иногда «забывает» подписчиков, при этом процесс жив.
     */
    fun resubscribeBt() {
        val m = btModule ?: run { reconnect(); return }
        DebugLog.w(TAG, "Resubscribing BT callbacks")
        btCallbackBinder?.let { cb ->
            for (code in BT_CODES) try { unregisterCallback(m, cb, code) } catch (_: Exception) {}
        }
        try { initBtModule() } catch (e: Exception) { DebugLog.e(TAG, "resubscribe failed: ${e.message}"); reconnect() }
    }

    private val BT_CODES = intArrayOf(
        BT_TITLE, BT_ARTIST, BT_DURATION, BT_PLAY_STATE,
        BT_ALBUM, BT_POSITION, BT_CONNECTED, BT_A2DP_STATE,
        BT_PHONE_NAME, BT_PHONE_STATE
    )

    fun unbind() {
        mainHandler.removeCallbacks(retryBind)
        try { toolkit?.unlinkToDeath(deathRecipient, 0) } catch (_: Exception) {}
        // Unregister Module 0
        try {
            val m = mainModule
            val cb = mainCallbackBinder
            if (m != null && cb != null) unregisterCallback(m, cb, CODE_ILL)
        } catch (_: Exception) {}
        // Unregister Module 2
        try {
            val m = btModule
            val cb = btCallbackBinder
            if (m != null && cb != null) {
                val btCodes = intArrayOf(
                    BT_TITLE, BT_ARTIST, BT_DURATION, BT_PLAY_STATE,
                    BT_ALBUM, BT_POSITION, BT_CONNECTED, BT_A2DP_STATE,
                    BT_PHONE_NAME, BT_PHONE_STATE
                )
                for (code in btCodes) {
                    unregisterCallback(m, cb, code)
                }
            }
        } catch (_: Exception) {}
        try {
            if (bound) {
                context.unbindService(connection)
                bound = false
            }
        } catch (_: Exception) {}
        toolkit = null
        mainModule = null
        btModule = null
        mainCallbackBinder = null
        btCallbackBinder = null
    }

    // ── IRemoteToolkit.getRemoteModule(moduleId) ─────────────────────────

    private fun getRemoteModule(moduleId: Int): IBinder? {
        val remote = toolkit ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESC_TOOLKIT)
            data.writeInt(moduleId)
            remote.transact(1, data, reply, 0)
            reply.readException()
            reply.readStrongBinder()
        } catch (e: Exception) {
            DebugLog.e(TAG, "getRemoteModule($moduleId) failed: ${e.message}")
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    // ── IRemoteModule.register(callback, code, update) ───────────────────

    private fun registerCallback(module: IBinder, callback: IBinder, code: Int) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESC_MODULE)
            data.writeStrongBinder(callback)
            data.writeInt(code)
            data.writeInt(1) // update flag
            module.transact(3, data, reply, IBinder.FLAG_ONEWAY)
        } catch (e: Exception) {
            DebugLog.e(TAG, "register($code) failed: ${e.message}")
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    // ── IRemoteModule.unregister(callback, code) ─────────────────────────

    private fun unregisterCallback(module: IBinder, callback: IBinder, code: Int) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESC_MODULE)
            data.writeStrongBinder(callback)
            data.writeInt(code)
            module.transact(4, data, reply, IBinder.FLAG_ONEWAY)
        } catch (e: Exception) {
            DebugLog.e(TAG, "unregister($code) failed: ${e.message}")
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    // ── IRemoteModule.get(code) → read current state and dispatch ────────

    private fun readAndDispatch(
        module: IBinder,
        code: Int,
        handler: (Int, IntArray?, FloatArray?, Array<String>?) -> Unit
    ) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESC_MODULE)
            data.writeInt(code)
            data.writeIntArray(null)
            data.writeFloatArray(null)
            data.writeStringArray(null)
            module.transact(2, data, reply, 0)
            reply.readException()
            val hasResult = reply.readInt()
            if (hasResult != 0) {
                val ints = reply.createIntArray()
                val flts = reply.createFloatArray()
                val strs = reply.createStringArray()
                if (code != BT_POSITION) {
                    DebugLog.d(TAG, "get($code) ints=${ints?.contentToString()} strs=${strs?.contentToString()}")
                }
                mainHandler.post { handler(code, ints, flts, strs) }
            }
        } catch (e: Exception) {
            DebugLog.e(TAG, "get($code) failed: ${e.message}")
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    // ── IModuleCallback stub ─────────────────────────────────────────────

    private fun createCallbackBinder(
        label: String,
        handler: (Int, IntArray?, FloatArray?, Array<String>?) -> Unit
    ): IBinder {
        return object : Binder() {
            init {
                attachInterface(null, DESC_CALLBACK)
            }

            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                return when (code) {
                    1 -> { // TRANSACTION_update = 1
                        data.enforceInterface(DESC_CALLBACK)
                        val updateCode = data.readInt()
                        val ints = data.createIntArray()
                        val flts = data.createFloatArray()
                        val strs = data.createStringArray()
                        // Skip verbose logging for position updates (code 28, fires ~1/s)
                        if (updateCode != BT_POSITION) {
                            DebugLog.d(TAG, "[$label] cb: code=$updateCode ints=${ints?.contentToString()} strs=${strs?.contentToString()}")
                        }
                        mainHandler.post { handler(updateCode, ints, flts, strs) }
                        true
                    }
                    INTERFACE_TRANSACTION -> {
                        reply?.writeString(DESC_CALLBACK)
                        true
                    }
                    else -> reply?.let { super.onTransact(code, data, it, flags) } ?: false
                }
            }
        }
    }
}
