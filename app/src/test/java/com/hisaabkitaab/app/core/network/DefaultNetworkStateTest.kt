package com.hisaabkitaab.app.core.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultNetworkStateTest {
    private val state = DefaultNetworkState<String>()
    private val online get() = state.isOnline.value

    @Test
    fun lossIsImmediateAndLateCapabilitiesCannotReconnect() {
        state.available("wifi")
        state.capabilities("wifi", true)
        assertTrue(online)
        state.lost("wifi")
        assertFalse(online)
        state.capabilities("wifi", true)
        assertFalse(online)
    }

    @Test
    fun reconnectWaitsForUsableInternetAndRecoversWithoutRestart() {
        state.available("wifi")
        state.capabilities("wifi", false)
        assertFalse(online)
        state.capabilities("wifi", true)
        assertTrue(online)
        state.capabilities("wifi", false)
        assertFalse(online)
        state.capabilities("wifi", true)
        assertTrue(online)
        state.lost("wifi")
        state.available("mobile")
        assertFalse(online)
        state.capabilities("mobile", true)
        assertTrue(online)
    }

    @Test
    fun wifiToMobileHandoffIgnoresEventsFromOldNetwork() {
        state.available("wifi")
        state.capabilities("wifi", true)
        state.available("mobile")
        assertTrue(online)
        state.capabilities("mobile", true)
        state.blocked("wifi", true)
        state.capabilities("wifi", false)
        state.lost("wifi")
        assertTrue(online)
        state.lost("mobile")
        assertFalse(online)
    }

    @Test
    fun blockedAndUnvalidatedNetworksAreIndependentlyOffline() {
        state.available("wifi")
        state.capabilities("wifi", true)
        state.blocked("wifi", true)
        assertFalse(online)
        state.capabilities("wifi", true)
        assertFalse(online)
        state.blocked("wifi", false)
        assertTrue(online)
        state.capabilities("wifi", false)
        state.blocked("wifi", false)
        assertFalse(online)
    }
}
