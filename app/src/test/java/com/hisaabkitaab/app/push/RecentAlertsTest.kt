package com.hisaabkitaab.app.push

import org.junit.Assert.*
import org.junit.Test

class RecentAlertsTest {
    @Test
    fun fcmAndSocketDeliveryShareOneAlert() {
        val alerts = RecentAlerts()
        assertTrue(alerts.claim("first"))
        assertTrue(alerts.claim("second"))
        assertFalse(alerts.claim("first"))
        assertFalse(alerts.claim("second"))
        repeat(128) { assertTrue(alerts.claim("next-$it")) }
        assertTrue(alerts.claim("first"))
    }
}
