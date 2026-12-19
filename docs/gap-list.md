# Rider milestone gaps

- Staging and dev variants enforce the HTTPS origin policy, disable redirects and backups, and store the staged token pair in Android Keystore-encrypted application storage.
- Health and identity requests use the documented API contracts; malformed or non-JSON results and failed connections do not imply a healthy API or authenticated session.
- Milestone 2: implemented phone registration/sign-in, OTP, session refresh/logout, profile and verified contact changes. Real carrier OTP and physical-device Keystore acceptance remain pending. Social login requires configured providers and legal links require approved destinations.
- Milestone 3: operating areas, saved places and products, maps, manual pickup, configured capacities and detours, quotes and idempotent bookings.
- Milestone 4: trip lifecycle, tracking, pickup proof, participant messages, expiring share links and SOS with receipt and response separated.
- Milestone 5: history, receipts, ratings, notifications, support and account settings.
- Milestone 6: approved marketplace, services and referrals. Wallet/top-ups/transfers and digital fares require provider and ledger contracts; digital fares must pay verified driver mobile-money accounts.
- Home sign-off, approved artwork, device accessibility, native visual comparison and operational integrations are release gates.

## Staging transport evidence

On 19 December 2026, staging health initially returned HTTP 403 and a Cloudflare managed challenge. The active staging-only custom rule skips Security Level on the documented health and identity methods/paths. Other WAF and rate-limit rules continue evaluating requests. Subsequent mobile requests returned JSON: health 200, unauthenticated account 401 and invalid phone challenge 422. No live OTP was requested.
