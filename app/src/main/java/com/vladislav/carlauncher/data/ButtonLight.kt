package com.vladislav.carlauncher.data

import android.os.Bundle
import com.syu.jni.SyuJniNative

/** Подсветка кнопок через нативную библиотеку syu_jni (чип 8541). */
object ButtonLight {
    /** Доступна ли нативная подсветка на этом железе. */
    fun available(): Boolean = SyuJniNative.getInstance() != null

    /** Цвет кнопок (ARGB). save=true — применить/сохранить, false — живое превью. */
    fun setColor(argb: Int, save: Boolean): Boolean {
        val n = SyuJniNative.getInstance() ?: return false
        return try {
            val inparam = Bundle().apply {
                putInt("param0", argb)
                putInt("param1", if (save) 1 else 0)
            }
            n.syu_jni_command(SyuJniNative.CMD_SET_LED_COLORS, inparam, null)
            true
        } catch (e: Throwable) {
            DebugLog.e("ButtonLight", "syu_jni cmd16 failed: ${e.message}")
            false
        }
    }
}
