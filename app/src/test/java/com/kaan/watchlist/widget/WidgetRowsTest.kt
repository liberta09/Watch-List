package com.kaan.watchlist.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetRowsTest {
    @Test
    fun `uc satir doluyken 3x2 boyutunda alt yazi icin yer kalir`() = assertEquals(2 to 1, widgetRows(220f, 1f, 3, 2))

    @Test
    fun `uzun boyda butun satirlar sigar`() = assertEquals(3 to 2, widgetRows(290f, 1f, 3, 2))

    @Test
    fun `bu hafta bossa kaldigin yer iki satir alir`() {
        assertEquals(0 to 2, widgetRows(220f, 1f, 0, 2))
        assertEquals(1 to 2, widgetRows(220f, 1f, 1, 2))
    }

    @Test
    fun `buyuk yazida satir azalir ama iki bolum de gorunur`() {
        assertEquals(1 to 1, widgetRows(220f, 1.3f, 3, 2))
        assertEquals(1 to 1, widgetRows(220f, 2f, 3, 2))
    }
}
