package com.example.flip3dlauncher.nativepreview

/** An entitlement confirmed by one environment must never unlock another. */
internal fun premiumCacheName(consoleId: Long, sandbox: Boolean): String =
    "premium_lifetime_v2_${consoleId}_${if(sandbox) "sandbox" else "production"}"

internal fun matchesPremiumEnvironment(purchaseSandbox: Boolean, buildSandbox: Boolean): Boolean =
    purchaseSandbox == buildSandbox
