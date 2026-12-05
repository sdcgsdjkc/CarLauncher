package com.syu.jni

/**
 * Повтор системного класса com.syu.jni.SyuJniNative.
 * Публичная нативная библиотека libsyu_jni.so (/system/lib64, указана в public.libraries.txt)
 * через RegisterNatives в JNI_OnLoad привязывает метод syu_jni_command именно к классу
 * с таким полным именем. Поэтому класс обязан называться com.syu.jni.SyuJniNative.
 *
 * На чипах 8541/7731 (наш UIS8581A) подсветка кнопок управляется отсюда (cmd 16 SET_LED_COLORS),
 * а НЕ через IPC-команду MCU.
 */
class SyuJniNative private constructor() {
    external fun syu_jni_command(cmd: Int, inparam: Any?, outparam: Any?): Int

    companion object {
        const val CMD_SET_LED_COLORS = 16
        const val CMD_GET_LED_COLORS = 17

        @Volatile private var instance: SyuJniNative? = null

        fun getInstance(): SyuJniNative? {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: try {
                    System.loadLibrary("syu_jni")
                    SyuJniNative().also { instance = it }
                } catch (e: Throwable) { null }
            }
        }
    }
}
