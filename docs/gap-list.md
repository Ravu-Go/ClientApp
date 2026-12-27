# Rider milestone gaps

- Staging and dev variants enforce the HTTPS origin policy, disable redirects and backups, and store the staged token pair in Android Keystore-encrypted application storage.
- Health and identity requests use the documented API contracts; malformed or non-JSON results and failed connections do not imply a healthy API or authenticated session.
- Milestone 2: implemented phone registration/sign-in, OTP, session refresh/logout, profile and verified contact changes. Real carrier OTP and physical-device Keystore acceptance remain pending. Social login requires configured providers and legal links require approved destinations.
- Milestone 3: authenticated operating areas, product-bound fares, Share pooling, server booking, saved places, manual selection, live maps and EAT scheduling. Foreground GPS was added in Milestone 7; device permission and accuracy verification remain.
- Milestone 4: trip lifecycle, tracking, pickup proof, participant messages, expiring share links and SOS with receipt and response separated.
- Milestone 5: history, receipts, ratings, notifications, support and account settings.
- Milestone 6: approved marketplace, services and referrals. Wallet/top-ups/transfers and digital fares require provider and ledger contracts; digital fares must pay verified driver mobile-money accounts.
- Marketplace artwork was recovered in Milestone 7. Owner visual sign-off, physical-device accessibility and operational integrations remain release gates.

## Staging transport evidence

On 19 December 2026, staging health initially returned HTTP 403 and a Cloudflare managed challenge. The active staging-only custom rule skips Security Level on the documented health and identity methods/paths. Other WAF and rate-limit rules continue evaluating requests. Subsequent mobile requests returned JSON: health 200, unauthenticated account 401 and invalid phone challenge 422. No live OTP was requested.

Journey-planning staging transport: Cloudflare custom rule skips only Security Level for the staging hostname and authenticated catalogue/place/quote methods. Unauthenticated requests to operating areas, ride products, saved places, fare quotes and saved-place deletion return 401 JSON. No real rides or saved-place changes were submitted during staging probes.

## Remaining release gates

- Connect a physical Android device and verify real OTP, Keystore rotation, permissions including approximate/denied location, keyboard, TalkBack, network loss, app restart and low-memory/background transitions.
- Push provider/device registration and ownership-checked notification deep linking need a backend contract and configured push provider. In-app notifications are active.
- Production signing ownership, release AAB, approved app-store privacy disclosures, crash reporting policy/provider, legal links and final Home sign-off require owner configuration.
- Digital fare payout, stored wallet/card methods, ride promotions and reward programme/payout approval require verified provider and governance contracts. No live transactions are enabled through placeholder controls.
- Verify support escalation and SOS responder arrangements before release; public shared links only reveal the scoped current trip snapshot and can expire or be revoked.
