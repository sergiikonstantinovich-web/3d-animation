# Robokassa prototype — not for publication

This branch is based on the verified free 3.1.4. The separately installable APK has package `com.example.flip3dlauncher.robokassapreview`. Release variants are disabled. The original eight wallpapers and 12 transitions remain free. Crystal Premium is a new demo item for the 149 ₽ lifetime purchase.

The local simulator lets the tester accept, reject, or cancel an order. It does not send requests, charge money, collect card data, register tax receipts, or represent the real Robokassa checkout. Local restoration only survives process restarts and app updates, not uninstall or another device. Reset is a test-only facility.

## Production integration (requires merchant registration and approval)

- Sign up as an existing NPD self-employed person; confirm permitted digital software license sales, fees, automatic NPD receipts, and payout to Alfa account without a threshold. Do not start paid processing until these terms are confirmed.
- Server generates orders, stores amount 14900 kopecks, SKU `premium_lifetime`, account and order ID, produces hosted HTTPS payment link using the merchant's test passwords. Secrets remain on server, not in APK or GitHub.
- Test using `IsTest=1` and separate test passwords. Browser return/deep link does not grant entitlement. Server validates `ResultURL` notification with configured signature algorithm and password 2; validates expected amount and unique order; atomically records successful payment, then responds `OK{InvId}`. Idempotently accept duplicate valid notifications.
- App queries server for entitlement and restores using authenticated account/recovery. Fail closed if status unknown. Handle refunds, receipt correction, and offline behavior. Use real merchant credentials only after sandbox verification and approval.
- RuStore listing remains free; disclose third-party payment and optional premium before purchase, provide moderator test access. Preserve all currently free features. Do not merge this simulator or publish the test APK.

Official docs: https://docs.robokassa.ru/ru/pay-interface ; https://docs.robokassa.ru/ru/notifications-and-redirects ; https://docs.robokassa.ru/ru/testing-mode
