# Ravu Rider Android

Native Kotlin and Jetpack Compose foundation. Rider has its own reusable mobile design system and pinned version catalogue. Application ID `tz.co.ravu.rider` is provisional; dev and staging have separate suffixes. SDK min/target/compile = 26/36/36; Java 17 compatible, Gradle 8.14.3, AGP 8.13.2, Kotlin 2.2.21.

## Local checks

```sh
./gradlew :app:testStagingDebugUnitTest :app:lintStagingDebug :app:assembleStagingDebug -Pravu.apiBaseUrl.staging=https://staging-api.ravultd.com/api/v1/
```

Optionally run `:app:assembleDevDebug` for the emulator. Staging only uses the HTTPS staging origin and never follows redirects to production. No production variant or signing credentials are configured. The only network operation is the read-only health check. The ride-first Home supports English/Kiswahili, scrollable layout, navigation and an explicit foundation notice. Phone identity, booking, payments, and supported ecosystem features are upcoming.

See [screen map](docs/screen-map.md) and [gap list](docs/gap-list.md).

Native visual checks use Paparazzi: `./gradlew :app:verifyPaparazziStagingDebug`. Snapshots contain only the synthetic staging preview.

## Current staging preview

<img src="app/src/test/snapshots/images/tz.co.ravu.rider_RiderHomeScreenshotTest_home%5Ben_1%5D_rider_home_en_1.0.png" alt="Rider Home staging preview" width="260" />

[Swahili Home](app/src/test/snapshots/images/tz.co.ravu.rider_RiderHomeScreenshotTest_home%5Bsw_1%5D_rider_home_sw_1.0.png) · [200% text](app/src/test/snapshots/images/tz.co.ravu.rider_RiderHomeScreenshotTest_home%5Ben_2%5D_rider_home_en_2.0.png)

## Local validation

Staging foundation: 7 tests passed (4 API boundary tests, 3 native snapshot comparisons), Android lint 0 errors, and staging debug APK built. The secret scan found no leaks. Physical-device acceptance and mobile staging access remain pending.
