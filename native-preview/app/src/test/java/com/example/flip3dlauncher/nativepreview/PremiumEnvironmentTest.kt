package com.example.flip3dlauncher.nativepreview

import org.junit.Assert.*
import org.junit.Test

class PremiumEnvironmentTest {
    @Test fun cacheIsolatedByModeAndApp() {
        val keys = listOf(premiumCacheName(42L,true),premiumCacheName(42L,false),
            premiumCacheName(43L,true),premiumCacheName(43L,false))
        assertEquals(4,keys.toSet().size)
        assertFalse(keys.contains("premium_lifetime_v1"))
        assertEquals(keys[1],premiumCacheName(42L,false))
    }

    @Test fun acceptsOnlyPurchasesFromMatchingEnvironment() {
        assertTrue(matchesPremiumEnvironment(true,true))
        assertTrue(matchesPremiumEnvironment(false,false))
        assertFalse(matchesPremiumEnvironment(true,false))
        assertFalse(matchesPremiumEnvironment(false,true))
    }
}
