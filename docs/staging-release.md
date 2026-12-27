# Rider Milestone 7 — staging release candidate

## Build and environment

- Android SDK 26 minimum, compile/target 36, Kotlin and Gradle versions pinned in the version catalogue. Version 0.7.0-staging, code 7, ID `tz.co.ravu.rider.staging`.
- Local QA build uses the standard debug signing identity. No production flavor, production signing key or store publishing action is included. Production signing ownership and approved distribution credentials remain pending.
- HTTPS staging origin is pinned by EndpointPolicy; redirects are disabled. Sessions use Android Keystore-backed encrypted storage; backups are disabled.
- Permissions: Internet; foreground coarse/fine location requested only on explicit current-location action. Android system photo picker for profile image and document picker for receipt. There is no background location, direct-call or payment-card permission.
- Data handling: account/profile/contact proof, rider booking locations, trip history, support and safety records, offer and referral activity. Credentials and phone codes are not analytics events. Crash reporting provider/retention policy remain pending.

Run from the Rider checkout:

```sh
./gradlew :app:verifyPaparazziStagingDebug :app:testStagingDebugUnitTest :app:lintStagingDebug :app:assembleStagingDebug
```

## Acceptance checklist

| Area | Evidence / status |
| --- | --- |
| Figma visual register | [Screen map](screen-map.md); isolated original Marketplace photos and service illustrations, native visual baselines at 393 × 852 and compact / large-text English and Kiswahili. Physical device and owner sign-off pending. |
| Identity | Existing local OTP, transport, session and account tests; real SMS delivery and physical Keystore acceptance pending. |
| Booking and location | Server product rules and staging OSRM routing verified in earlier milestones. Fresh location acceptance rejects stale, invalid and excessively inaccurate fixes; manual entry is always available. Actual physical GPS/denial test pending. |
| Trip and support | Server state/ownership, WebSocket polling fallback, receipt and rating, support admission and OTP account closure tested locally and in previous synthetic staging checks. Share recipient now has an HTML view, revocation and expiry. |
| Marketplace and services | Live API data, authorized member pass and contact consent; API gates and referral rules tested using synthetic staging records with rollback. Category photos are illustrative. |
| Payments and rewards | Cash settlement from server evidence; unsupported wallet, cards, ride code and digital payment operations unavailable. Programme reward credit comes from approved ledger data. |
| Safety and operations | SOS receipt and responder states separate; staging is isolated. Real responder coverage/support policy, push delivery and release telemetry remain pending. |
| Release blocking verification | No physical Android device or emulator is connected. TalkBack, keyboard, background/restart, real carrier and permission changes need device acceptance. Signed production distribution and legal/policy approval remain pending. |

Rollback: redeploy the previous staging commit/APK when needed. This candidate changes no production variant or data. See [remaining release gates](gap-list.md).

Local release candidate verification: 64 Android unit and snapshot tests passed, staging lint and debug APK assembly passed. API staging commit `a3fd857` passed 716 tests (7 skipped) locally and live HTML/JSON share-link privacy and revocation smoke checks.
