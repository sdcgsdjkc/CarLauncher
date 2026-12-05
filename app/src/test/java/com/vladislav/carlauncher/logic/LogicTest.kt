package com.vladislav.carlauncher.logic

import com.vladislav.carlauncher.data.*
import com.vladislav.carlauncher.ui.placeWidgetsPages
import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    private fun w(t: WidgetType, c: Int, r: Int) = HomeWidgetConfig(t, c, r)

    /** Все виджеты размещены ровно один раз, без пересечений, в пределах сетки 4×2. */
    private fun checkLayout(widgets: List<HomeWidgetConfig>) {
        val pages = placeWidgetsPages(widgets)
        val idxs = pages.flatten().map { it.idx }.sorted()
        assertEquals("каждый виджет размещён ровно один раз", widgets.indices.toList(), idxs)
        pages.forEachIndexed { pi, page ->
            val grid = Array(2) { BooleanArray(4) }
            page.forEach { p ->
                assertSame(widgets[p.idx], p.config)
                val cs = p.config.colSpan.coerceIn(1, 4); val rs = p.config.rowSpan.coerceIn(1, 2)
                assertTrue("в пределах ширины", p.col + cs <= 4)
                assertTrue("в пределах высоты", p.row + rs <= 2)
                for (r in p.row until p.row + rs) for (c in p.col until p.col + cs) {
                    assertFalse("пересечение на странице $pi в ($r,$c)", grid[r][c]); grid[r][c] = true
                }
            }
            assertTrue("пустых страниц нет (кроме случая без виджетов)", page.isNotEmpty() || widgets.isEmpty())
        }
    }

    @Test fun layoutDefault() = checkLayout(HomeWidgetConfig.DEFAULT)
    @Test fun layoutEmpty() { assertEquals(1, placeWidgetsPages(emptyList()).size) }
    @Test fun layoutFullScreenWidgets() = checkLayout(listOf(w(WidgetType.MEDIA, 4, 2), w(WidgetType.OBD, 4, 2), w(WidgetType.CLOCK, 1, 1)))
    @Test fun layoutDuplicatesKeepIndices() {
        // Два одинаковых виджета-приложения: индексы должны различаться (раньше indexOf путал их)
        val list = listOf(w(WidgetType.APP, 1, 1), w(WidgetType.APP, 1, 1), w(WidgetType.APP, 1, 1))
        checkLayout(list)
        assertEquals(listOf(0, 1, 2), placeWidgetsPages(list).flatten().map { it.idx })
    }
    @Test fun layoutRandomized() {
        val rnd = java.util.Random(42)
        val types = WidgetType.entries
        repeat(500) {
            val n = rnd.nextInt(12)
            checkLayout(List(n) { w(types[rnd.nextInt(types.size)], 1 + rnd.nextInt(4), 1 + rnd.nextInt(2)) })
        }
    }
    @Test fun layoutOutOfRangeSpansAreClamped() = checkLayout(listOf(w(WidgetType.CLOCK, 9, 5), w(WidgetType.NAV, 0, 0)))

    // ── Сохранение конфигурации ──
    @Test fun serializeRoundTrip() {
        val list = listOf(w(WidgetType.SPEED, 1, 2), HomeWidgetConfig(WidgetType.APP, 2, 1, "ru.dublgis.dgismobile"),
            HomeWidgetConfig(WidgetType.APP, 1, 1, "com.a:b:c"))
        list.forEach { assertEquals(it, HomeWidgetConfig.deserialize(it.serialize())) }
    }
    @Test fun deserializeLegacyAndRemoved() {
        assertEquals(HomeWidgetConfig(WidgetType.MEDIA, 2, 2), HomeWidgetConfig.deserialize("MEDIA:L"))
        assertEquals(HomeWidgetConfig(WidgetType.CLOCK, 1, 1), HomeWidgetConfig.deserialize("CLOCK:S"))
        assertEquals(HomeWidgetConfig(WidgetType.APP, 1, 2, "pkg.x"), HomeWidgetConfig.deserialize("APP:M:pkg.x"))
        assertNull("удалённый тип камер просто отбрасывается", HomeWidgetConfig.deserialize("CAMERAS:2:2"))
        assertNull(HomeWidgetConfig.deserialize("DASHCAM:1:1"))
        assertNull(HomeWidgetConfig.deserialize("garbage"))
        assertEquals(4, HomeWidgetConfig.deserialize("OBD:7:9")!!.colSpan)
    }

    // ── OBD ──
    private val obd = Obd2Repository()
    @Test fun obdParse() {
        assertEquals(listOf(0x1A, 0xF8), obd.parseResponse("41 0C 1A F8\r\r", "0C", 2))
        assertEquals(listOf(0x5A), obd.parseResponse("SEARCHING...\r41 05 5A", "05", 1))
        assertNull(obd.parseResponse("NO DATA", "0C", 2))
        assertNull(obd.parseResponse("41 0C 1A", "0C", 2))   // обрезанный ответ
        assertNull(obd.parseResponse("CAN ERROR", "0C", 2))
    }
    @Test fun obdDtc() {
        assertEquals(listOf("P0301", "P0420"), obd.parseDtcResponse("43 03 01 04 20 00 00"))
        assertEquals(listOf("C0123", "B1234", "U0100"), obd.parseDtcResponse("43 41 23 92 34 C1 00"))
        assertEquals(emptyList<String>(), obd.parseDtcResponse("NO DATA"))
    }
}

class GridMoveTest {
    private fun c(t: WidgetType = WidgetType.CLOCK, cs: Int = 1, rs: Int = 1) = HomeWidgetConfig(t, cs, rs)
    private fun pos(w: List<HomeWidgetConfig>, i: Int): Triple<Int, Int, Int> {
        val pages = com.vladislav.carlauncher.ui.placeWidgetsPages(w)
        pages.forEachIndexed { pi, pl -> pl.firstOrNull { it.idx == i }?.let { return Triple(pi, it.col, it.row) } }
        error("not placed")
    }
    @Test fun moveDownIntoEmptyCell() {
        // как на скриншоте: спидометр 1×1, медиа 1×1, приложения 1×2 → под медиа пусто
        val w = listOf(c(WidgetType.SPEED), c(WidgetType.MEDIA), c(WidgetType.APPS, 1, 2))
        val moved = com.vladislav.carlauncher.ui.moveWidgetOnGrid(w, 1, 0, 1)!!
        org.junit.Assert.assertEquals(Triple(0, 1, 1), pos(moved, 1))
        // остальные не сдвинулись
        org.junit.Assert.assertEquals(Triple(0, 0, 0), pos(moved, 0))
        org.junit.Assert.assertEquals(Triple(0, 2, 0), pos(moved, 2))
        // и обратно наверх
        val back = com.vladislav.carlauncher.ui.moveWidgetOnGrid(moved, 1, 0, -1)!!
        org.junit.Assert.assertEquals(Triple(0, 1, 0), pos(back, 1))
    }
    @Test fun swapSameSizeNeighbour() {
        val w = listOf(c(), c(), c())
        val moved = com.vladislav.carlauncher.ui.moveWidgetOnGrid(w, 0, 1, 0)!!
        org.junit.Assert.assertEquals(Triple(0, 1, 0), pos(moved, 0))
        org.junit.Assert.assertEquals(Triple(0, 0, 0), pos(moved, 1))
    }
    @Test fun noRoomToTheRightGoesToNextPage() {
        val w = listOf(c(), c(WidgetType.MEDIA, 3, 2))   // справа от маленького — медиа 3×2, места на странице нет
        val r = com.vladislav.carlauncher.ui.moveWidgetOnGrid(w, 0, 1, 0)!!
        org.junit.Assert.assertEquals(8, r[0].pos)       // первая клетка второй страницы
        org.junit.Assert.assertNull(com.vladislav.carlauncher.ui.moveWidgetOnGrid(w, 0, -1, 0))   // левее первой страницы некуда
    }
    @Test fun screenshotCase_mediaFromPage3ToPage1() {
        // стр.1: спидометр (0,0), приложения (0,1); стр.2: погода 3×1; стр.3: медиа 2×2
        val w = listOf(
            HomeWidgetConfig(WidgetType.SPEED, 1, 1, pos = 0), HomeWidgetConfig(WidgetType.MEDIA, 2, 2, pos = 16),
            HomeWidgetConfig(WidgetType.APPS, 1, 1, pos = 4), HomeWidgetConfig(WidgetType.WEATHER, 3, 1, pos = 8))
        // ← с левого края стр.3: на стр.2 медиа 2×2 не влезает (погода) → едет на стр.1 вправо
        val left = com.vladislav.carlauncher.ui.moveWidgetOnGrid(w, 1, -1, 0)!!
        val pl = com.vladislav.carlauncher.ui.placeWidgetsPages(left)
        org.junit.Assert.assertEquals(2, pl.size)                               // стр.3 исчезла
        val media = pl[0].first { it.idx == 1 }
        org.junit.Assert.assertEquals(2, media.col)                              // ближе к правому краю стр.1
        // и тап по клетке стр.1 тоже работает
        val tap = com.vladislav.carlauncher.ui.moveWidgetTo(w, 1, 0, 1, 0)!!
        org.junit.Assert.assertEquals(0, com.vladislav.carlauncher.ui.placeWidgetsPages(tap).indexOfFirst { p -> p.any { it.idx == 1 } })
    }
    @Test fun rightFromLastPageCreatesNewPage() {
        val w = listOf(HomeWidgetConfig(WidgetType.CLOCK, 1, 1, pos = 3))      // правый край стр.1
        val r = com.vladislav.carlauncher.ui.moveWidgetOnGrid(w, 0, 1, 0)!!
        // единственный виджет на новой странице → пустая стр.1 схлопывается, но pos указывает на 2-ю
        org.junit.Assert.assertEquals(8, r[0].pos)
    }
    @Test fun upDownStayOnPage() {
        val w = listOf(HomeWidgetConfig(WidgetType.CLOCK, 1, 1, pos = 0))
        org.junit.Assert.assertNull(com.vladislav.carlauncher.ui.moveWidgetOnGrid(w, 0, 0, -1))
        org.junit.Assert.assertEquals(4, com.vladislav.carlauncher.ui.moveWidgetOnGrid(w, 0, 0, 1)!![0].pos)
        org.junit.Assert.assertNull(com.vladislav.carlauncher.ui.moveWidgetOnGrid(listOf(HomeWidgetConfig(WidgetType.CLOCK, 1, 1, pos = 4)), 0, 0, 1))
    }
    @Test fun posSurvivesSerialization() {
        val w = HomeWidgetConfig(WidgetType.APP, 1, 1, "ru.dublgis.dgismobile", pos = 13)
        org.junit.Assert.assertEquals(w, HomeWidgetConfig.deserialize(w.serialize()))
        org.junit.Assert.assertEquals(HomeWidgetConfig(WidgetType.CLOCK, 2, 1, null, 5), HomeWidgetConfig.deserialize("CLOCK:2:1:@5"))
    }
}
