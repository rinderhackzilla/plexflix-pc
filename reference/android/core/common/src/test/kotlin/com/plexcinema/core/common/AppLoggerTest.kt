package com.plexcinema.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppLoggerTest {
    @Test
    fun `ring buffer keeps latest entries and redacts secrets`() {
        val logger = AppLogger(capacity = 3)
        logger.i("NET", "msg1")
        logger.i("NET", "msg2")
        logger.i("NET", "msg3")
        logger.w("NET", "GET http://192.168.1.5:32400/?X-Plex-Token=topsecret")

        val items = logger.snapshot()
        assertEquals(3, items.size)
        assertEquals("msg2", items[0].message)
        assertFalse(items[2].message.contains("topsecret"))
    }
}
