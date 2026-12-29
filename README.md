# Ravu Rider Android

Native Kotlin and Jetpack Compose foundation. Rider has its own reusable mobile design system and pinned version catalogue. Application ID `tz.co.ravu.rider` is provisional; dev and staging have separate suffixes. SDK min/target/compile = 26/36/36; Java 17 compatible, Gradle 8.14.3, AGP 8.13.2, Kotlin 2.2.21.

## Local checks

```sh
./gradlew :app:testStagingDebugUnitTest :app:lintStagingDebug :app:assembleStagingDebug -Pravu.apiBaseUrl.staging=https://staging-api.ravultd.com/api/v1/
```

Optionally run `:app:assembleDevDebug` for the emulator. Staging only uses the HTTPS staging origin and never follows redirects to production. No production variant or signing credentials are configured. Rider identity supports phone registration and sign-in, six-digit OTP, encrypted rotating sessions, profile editing, verified contact changes and private profile photos. The app validates the Rider account before opening Home. Journey planning, configured ride-product limits, saved locations and vehicle-tariff estimates are now available. Product-bound Share, Go and XL booking, live map and trip states, completion and the approved ecosystem actions are implemented. See the release checklist for integration and device gates. Interface languages are English and Kiswahili.

See [screen map](docs/screen-map.md), [gap list](docs/gap-list.md) and [Milestone 7 release checklist](docs/staging-release.md).

Native visual checks use Paparazzi: `./gradlew :app:verifyPaparazziStagingDebug`. Snapshots contain only the synthetic staging preview.

## Current staging preview

Rider follows the approved Figma frame hierarchy. Onboarding, sign-in, OTP, Home, Account, Edit profile and the Trips and Wallet shells use the original exported brand and onboarding artwork. The native snapshots include English and Kiswahili frames and accessibility text scaling.

<img src="app/src/test/snapshots/images/tz.co.ravu.rider.identity_IdentityScreenshotTest_identity%5Ben_signin%5D_signin_en.png" alt="Rider sign-in" width="260" /> <img src="app/src/test/snapshots/images/tz.co.ravu.rider.identity_IdentityScreenshotTest_identity%5Ben_verify%5D_verify_en.png" alt="Rider OTP" width="260" />

[Registration](app/src/test/snapshots/images/tz.co.ravu.rider.identity_IdentityScreenshotTest_identity%5Ben_register%5D_register_en.png) · [Profile edit](app/src/test/snapshots/images/tz.co.ravu.rider.identity_IdentityScreenshotTest_identity%5Ben_profile%5D_profile_en.png)

<img src="app/src/test/snapshots/images/tz.co.ravu.rider_RiderHomeScreenshotTest_home%5Ben_1%5D_rider_home_en_1.0.png" alt="Rider Home staging preview" width="260" />

[Swahili Home](app/src/test/snapshots/images/tz.co.ravu.rider_RiderHomeScreenshotTest_home%5Bsw_1%5D_rider_home_sw_1.0.png) · [200% text](app/src/test/snapshots/images/tz.co.ravu.rider_RiderHomeScreenshotTest_home%5Ben_2%5D_rider_home_en_2.0.png)

## Local validation

Milestone 2 local gate covers four API boundary tests, eight identity tests and native visual snapshots. The API identity, session and account suite passed 30 tests and 187 assertions on local PostgreSQL/PostGIS with Redis. Staging health returned HTTP 200 JSON, unauthenticated account access returned 401 JSON, and an invalid phone challenge returned 422 JSON. Physical-device Keystore acceptance and real SMS delivery remain pending. Design comparison uses native previews and Figma layer dimensions; final device acceptance remains pending.

## Milestone 3 journey planning

The rider can select locations through the platform address finder, manual coordinates or an authenticated saved location. The operating area, product capacity, co-rider and detour limits are read from the server. Quotes and booking now bind the configured Share, Go or XL product and passenger count using the staging API. Scheduling uses Africa/Dar_es_Salaam and the server acknowledges bookings. Foreground location is requested only on the user’s current-location action; manual entry remains available. Saved-place writes and vehicle fare requests use stable per-attempt idempotency keys.

[Destination](app/src/test/snapshots/images/tz.co.ravu.rider.booking_BookingScreenshotTest_destination_destination.png) · [Ride products](app/src/test/snapshots/images/tz.co.ravu.rider.booking_BookingScreenshotTest_productChoices_products.png) · [Vehicle estimate](app/src/test/snapshots/images/tz.co.ravu.rider.booking_BookingScreenshotTest_estimate_estimate.png) · [Schedule](app/src/test/snapshots/images/tz.co.ravu.rider.booking_BookingScreenshotTest_schedule_schedule.png)

The existing backend booking, catalogue and routing suite passed 29 tests and 232 assertions locally on isolated SQLite. Staging transport returned 401 JSON for all unauthenticated catalogue, saved-place and quote probes after the staging-only Security Level rule was configured.
