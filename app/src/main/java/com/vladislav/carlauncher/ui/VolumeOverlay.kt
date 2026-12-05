package com.vladislav.carlauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.vladislav.carlauncher.data.DebugLog

/**
 * Своя плашка громкости поверх любых приложений (вместо стоковой FYT).
 * Обычный View + WindowManager: окно создаётся один раз, показ/скрытие — сменой visibility.
 * Тап по левой части (значок) — без звука; тап по «−» / «+» — громкость.
 */
class VolumeOverlay(private val context: Context) {
    var onMuteToggle: () -> Unit = {}
    var onVolumeStep: (up: Boolean) -> Unit = {}
    var onVolumeSet: (level: Int) -> Unit = {}

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val hide = Runnable { view?.visibility = View.GONE }
    private var view: BarView? = null
    private var isDark = true

    fun canShow(): Boolean = Settings.canDrawOverlays(context)

    fun show(volume: Int, max: Int, muted: Boolean, dark: Boolean) {
        if (!canShow()) return
        isDark = dark
        val v = view ?: createView() ?: return
        v.set(volume, max, muted, dark)
        v.visibility = View.VISIBLE
        handler.removeCallbacks(hide)
        handler.postDelayed(hide, 2500)
    }

    fun destroy() {
        handler.removeCallbacks(hide)
        view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        view = null
    }

    private fun createView(): BarView? {
        val d = context.resources.displayMetrics.density
        val v = BarView(context)
        val m = 16  // поле под тень вокруг карточки
        val lp = WindowManager.LayoutParams(
            ((560 + 2 * m) * d).toInt(), ((84 + 2 * m) * d).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = (56 * d).toInt() }
        return try { wm.addView(v, lp); view = v; v } catch (e: Exception) {
            DebugLog.e("Volume", "overlay addView failed: ${e.message}"); null
        }
    }

    private inner class BarView(ctx: Context) : View(ctx) {
        private var vol = 0; private var max = 36; private var muted = false; private var dark = true
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val d = resources.displayMetrics.density
        private val m = 16 * d  // поле под тень

        init { setLayerType(LAYER_TYPE_SOFTWARE, null) }  // чтобы работала размытая тень

        fun set(v: Int, mx: Int, mu: Boolean, dk: Boolean) { vol = v; max = mx.coerceAtLeast(1); muted = mu; dark = dk; invalidate() }

        private var dragging = false

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val lx = e.x - m; val cw = width - 2 * m
            val x0 = 84 * d; val x1 = cw - 86 * d     // границы полосы (как в onDraw)
            handler.removeCallbacks(hide); handler.postDelayed(hide, 2500)
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (lx >= x0 - 24 * d) {   // по всей полосе вправо — тянем
                        dragging = true
                        setFromBar(lx, x0, x1)
                    }
                }
                MotionEvent.ACTION_MOVE -> if (dragging) setFromBar(lx, x0, x1)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!dragging && lx < 84 * d) onMuteToggle()   // тап по значку — без звука
                    dragging = false
                }
            }
            return true
        }

        /** Выставить громкость по позиции пальца на полосе и показать сразу. */
        private fun setFromBar(lx: Float, x0: Float, x1: Float) {
            val f = ((lx - x0) / (x1 - x0)).coerceIn(0f, 1f)
            val lvl = Math.round(f * max)
            if (lvl != vol || muted) { vol = lvl; muted = false; invalidate(); onVolumeSet(lvl) }
        }

        override fun onDraw(c: Canvas) {
            drawVolumeBar(c, width.toFloat(), height.toFloat(), d, m, vol, max, muted, dark)
        }
    }
}

/** Отрисовка плашки громкости. Вынесено, чтобы можно было рендерить для превью. */
internal fun drawVolumeBar(c: Canvas, totalW: Float, totalH: Float, d: Float, m: Float,
                           vol: Int, max: Int, muted: Boolean, dark: Boolean) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val r = RectF()
    c.save(); c.translate(m, m)
    val w = totalW - 2 * m; val h = totalH - 2 * m
    val accent = 0xFF3D8BFF.toInt()
    val text = if (dark) 0xFFFFFFFF.toInt() else 0xFF14152A.toInt()
    val sub = if (dark) 0xFF8A8DB0.toInt() else 0xFF6B6E8A.toInt()
    // карточка — непрозрачная, с тенью и чёткой рамкой, чтобы не сливалась с приложением под ней
    p.clearShadowLayer()
    p.style = Paint.Style.FILL; p.color = if (dark) 0xFF1A1D34.toInt() else 0xFFFFFFFF.toInt()
    p.setShadowLayer(14 * d, 0f, 4 * d, if (dark) 0xCC000000.toInt() else 0x44000000)
    r.set(0f, 0f, w, h); c.drawRoundRect(r, 22 * d, 22 * d, p)
    p.clearShadowLayer()
    p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = if (dark) 0xFF3B406B.toInt() else 0xFFCDD1E0.toInt()
    r.inset(0.75f * d, 0.75f * d); c.drawRoundRect(r, 22 * d, 22 * d, p)
    // значок динамика (упрощённый) / перечёркнутый при mute
    val cx = 44 * d; val cy = h / 2
    p.style = Paint.Style.FILL; p.color = if (muted) 0xFFFF453A.toInt() else accent
    c.drawRect(cx - 12 * d, cy - 5 * d, cx - 5 * d, cy + 5 * d, p)
    val path = android.graphics.Path().apply {
        moveTo(cx - 5 * d, cy - 5 * d); lineTo(cx + 3 * d, cy - 12 * d); lineTo(cx + 3 * d, cy + 12 * d); lineTo(cx - 5 * d, cy + 5 * d); close()
    }
    c.drawPath(path, p)
    p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.strokeCap = Paint.Cap.ROUND
    if (muted) {
        c.drawLine(cx + 8 * d, cy - 6 * d, cx + 18 * d, cy + 6 * d, p); c.drawLine(cx + 18 * d, cy - 6 * d, cx + 8 * d, cy + 6 * d, p)
    } else {
        r.set(cx - 2 * d, cy - 9 * d, cx + 14 * d, cy + 9 * d); c.drawArc(r, -45f, 90f, false, p)
    }
    // полоса
    val x0 = 84 * d; val x1 = w - 86 * d
    p.style = Paint.Style.STROKE; p.strokeWidth = 6 * d
    p.color = if (dark) 0xFF2A2C4E.toInt() else 0xFFDDDDE8.toInt(); c.drawLine(x0, cy, x1, cy, p)
    val f = if (muted) 0f else (vol.toFloat() / max).coerceIn(0f, 1f)
    if (f > 0f) { p.color = accent; c.drawLine(x0, cy, x0 + (x1 - x0) * f, cy, p) }
    // ручка-кружок, чтобы было видно, что полосу можно тянуть
    val tx = x0 + (x1 - x0) * f
    p.style = Paint.Style.FILL; p.color = 0xFFFFFFFF.toInt()
    p.setShadowLayer(5 * d, 0f, 1.5f * d, 0x80000000.toInt())
    c.drawCircle(tx, cy, 11 * d, p)
    p.clearShadowLayer()
    p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = accent
    c.drawCircle(tx, cy, 11 * d, p)
    // число справа
    p.style = Paint.Style.FILL; p.color = text; p.textSize = 30 * d; p.textAlign = Paint.Align.RIGHT
    p.typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
    c.drawText(if (muted) "0" else vol.toString(), w - 30 * d, cy + 11 * d, p)
    c.restore()
}
