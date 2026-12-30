# 3D Flip Launcher 3.1.4 (free release)

All 12 transitions, eight live wallpapers, theme gradients, folders and existing launcher features are free. The free build has no payment SDK, no test purchases, no locked wallpapers, and no purchase-related network permissions or callback activity. The original release application ID and signing certificate remain unchanged.

The paid 3.1.3 implementation, including the RuStore application ID and isolated sandbox and production purchase checks, is preserved on the `native-paid-3.1.3` branch. It is not ready for publication: real purchases require RuStore monetization eligibility and product setup. Any future paid rollout should be reviewed separately; the existing free wallpapers should not be taken away without an explicit product decision.

Build and sign with the existing native release workflow on main. The old WebView release workflow is unchanged. The user uploads the signed APK to RuStore.
