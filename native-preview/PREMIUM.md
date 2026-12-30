# Premium 3.1.1 preview

This branch is separate from main. Debug has package suffix .premiumpreview, a clear demo label and a simulated purchase. No real payment SDK is included in debug. Existing released APK and signing workflow remain unchanged.

All previously free features, all 12 transitions and the existing theme backgrounds remain free. Live wallpapers: Aurora is free; Neon City, Orbit, Sakura, Moon Maiden, Abyss, Dunes and Enchanted Forest are locked until Premium. Moon Maiden uses original generated illustration assets composited from a separate background, transparent character and near particles. Other scenes use original layered native art. A user can preview all wallpapers and choose to return to the original theme gradient. Gyroscope-independent tilt uses gravity/accelerometer, recalibrates on focus, respects reduced motion, and stops when the activity isn't visible. The scenes are original native vector compositions rendered into three cached layers. Wallpaper preference persists independently of the existing workspace JSON.

## RuStore release (not yet enabled)
1. In RuStore Console select existing app and obtain numeric application ID.
2. Create and publish a **non-consumable** product with ID `premium_lifetime`, price **149 RUB**, one-time purchase. No subscription.
3. Build release with `-PRUSTORE_CONSOLE_APP_ID=<actual ID>`. Use `-PRUSTORE_SANDBOX=true` only for a separately controlled RuStore sandbox test. Never publish a sandbox build.
4. Sign with the existing store signing key for package `com.example.flip3dlauncher`. Real payments must be tested through RuStore's sandbox with the matching package/signature and test account. Debug is deliberately not a real payment test.
5. For production, use the actual price from SDK; grant only a confirmed non-consumable purchase of the exact SKU. If offline, retain previously verified ownership in non-backed-up storage. Restore refreshes ownership, including after reinstall. Consider server-side verification of invoice IDs and refunds before exposing higher-value server-backed content. Never ship a demo grant or persist real purchase tokens in logs.
6. Verify purchase, cancel/failure, restore following reinstall, loss of eligibility and offline startup on a real device before publishing. See https://www.rustore.ru/help/sdk/pay/kotlin-java/11-3-0 and https://www.rustore.ru/help/developers/monetization/sandbox/testing-sdk-pay.

CI on native-premium independently builds a demo APK and compiles the unsigned production variant. It does not publish/sign any APK or charge money.
