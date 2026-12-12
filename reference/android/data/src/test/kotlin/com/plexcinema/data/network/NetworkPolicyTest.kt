package com.plexcinema.data.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPolicyTest {
    @Test
    fun `allows private RFC1918 and local hosts for HTTP`() {
        assertTrue(NetworkPolicyInterceptor.isAllowedCleartextHost("192.168.250.20"))
        assertTrue(NetworkPolicyInterceptor.isAllowedCleartextHost("10.0.0.5"))
        assertTrue(NetworkPolicyInterceptor.isAllowedCleartextHost("172.16.1.10"))
        assertTrue(NetworkPolicyInterceptor.isAllowedCleartextHost("127.0.0.1"))
        assertTrue(NetworkPolicyInterceptor.isAllowedCleartextHost("nas.local"))
    }

    @Test
    fun `blocks public domains or public IPs for unconfirmed HTTP`() {
        assertFalse(NetworkPolicyInterceptor.isAllowedCleartextHost("example.com"))
        assertFalse(NetworkPolicyInterceptor.isAllowedCleartextHost("8.8.8.8"))
        assertTrue(NetworkPolicyInterceptor.isAllowedCleartextHost("seerr.example.invalid", setOf("seerr.example.invalid")))
    }
}
