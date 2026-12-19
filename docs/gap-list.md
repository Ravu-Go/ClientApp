# Rider foundation gaps

- Staging and dev variants with HTTPS staging origin allowlist, redirects disabled, backups disabled and no bearer credential storage or sensitive logging.
- GET /api/v1/health is the only current network request; malformed or non-JSON results and failed connections do not imply a healthy API.
- Milestone 2: real phone OTP, session management, secure storage and profile. Verify against the API staging contract and authorized fixtures.
- Milestone 3: operating areas, saved places and products, maps, manual pickup, configured capacities and detours, quotes and idempotent bookings.
- Milestone 4: trip lifecycle, tracking, pickup proof, participant messages, expiring share links and SOS with receipt and response separated.
- Milestone 5: history, receipts, ratings, notifications, support and account settings.
- Milestone 6: approved marketplace, services and referrals. Wallet/top-ups/transfers and digital fares require provider and ledger contracts; digital fares must pay verified driver mobile-money accounts.
- Home sign-off, approved artwork, device accessibility, native visual comparison and operational integrations are release gates.

## Staging transport evidence

On 19 December 2026, a plain HTTPS request with Accept: application/json to the documented staging health path returned HTTP 403 and a Cloudflare managed challenge. The Rider health check treats HTML/challenges as unavailable. Before Milestone 2, verify a mobile-compatible staging API access policy with the security owner and retain authentication and throttling.
