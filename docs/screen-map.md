# Rider Android screen register

Design source: Ravu Client Share Ride App in the authorized Figma workspace. The proposed ride-first Home (525:7), part of board 525:2, was inspected manually in both languages on 19 December 2026.

| Screen | Design node(s) | Milestone | Status |
| --- | --- | --- | --- |
| Home English/Swahili | 525:2, 525:7, 525:117 | 1 | Ride-first layout, original passenger card artwork and offline recovery |
| My Trips | 14:697 | 5 | Server-owned history, past/upcoming and receipts |
| Wallet | 14:190 | 6 | Figma wallet shell, cash default; unavailable balances and transfers |
| Account | 14:272, 71:437, 71:603 | 2 | Account menu, separate profile editor and persisted save confirmation; additional preferences and contact verification |
| Welcome / sign-in / OTP | 14:506, 14:1107, 14:1155, 14:10, 71:2, 71:221 | 2 | Three original onboarding layouts and artwork, Figma-styled phone sign-in, registration extension and six-digit OTP states |
| Destination / ride choice / confirmation / schedule | 14:53, 14:904, 14:637, 14:364 | 3 | Native journey planning, live route map, configured product rules and acknowledged booking |
| Driver arriving / live trip / safety | 14:767, 14:836, 14:416 | 4 | Server lifecycle, private updates, polling fallback and SOS |
| Completion / receipt | 14:134, 71:324 | 5 | Server cash settlement, rating and PDF |
| Notifications and support | 71:375, 71:533, 71:575 | 5 | Read state, preferences, case acknowledgement and replies |
| Marketplace / pass / offline | 314:11901 | 6–7 | Original isolated category images, live directory, pass and redemptions |
| Services / requests | 309:11498 | 6–7 | Original illustrations, confirmed-contact consent, quote review |
| Partner ordering: branch, menu, checkout, order and delivery code | none, uses the existing design tokens | Driver deliveries 1 | Server-priced basket, map pin, live status, code shown only while the order is on its way |
| Refer & Earn / Account entry | 325:2 | 6–7 | Native sharing, code attribution, server reward status |

Ride-first Home is provisionally adopted. Earlier marketplace-first navigation and Services-first Home remain alternatives pending owner sign-off. Native status and navigation bars are platform-owned. Location is unknown until the rider explicitly obtains or selects a point. The brand pattern uses the exported passenger graphic, while launcher uses the existing white Ravu brand artwork against navy. Local native snapshots in English, Kiswahili and at 200% font size were rendered and inspected against the Home layout. At large font sizes, navigation uses two columns and Explore cards stack. Owner visual sign-off and physical-device acceptance remain pending.

## Original artwork and live-state differences

The onboard mountain (14:1113), vehicle (14:526), ride sharing photo (14:1131), safety portrait (14:1180), safety map (14:1187) and shared Ravu passenger card pattern were exported as isolated design layers through Figma. The white wordmark is the existing Ravu brand asset. The onboarding map is illustrative artwork only. Compose owns every interactive control. Sample wallet balances, trip entries, fare amounts, mock account identity and prototype-only success messages are excluded. Android renders system bars, accessibility scaling and keyboard insets. Registration, live OTP expiry, secure contact proof and preferences use matching design tokens to cover states beyond the prototype. Google/Apple and legal destinations remain unavailable until configured.

### Milestone 4 — active trips and safety

- `14:767` driver arriving and `14:836` live trip: `trip/RidePanel`, server-authoritative driver, pickup code, ETA, route and participant controls.
- `14:416` safety, `14:1018` SOS confirmation and `14:981` SOS demo: `trip/TripFlow` safety/SOS/incident pages. Prototype completion/call buttons are replaced with actual server receipt and responder states.
- Active rides and open incidents are recoverable from Trips; messages, cancellation, sharing and support use authenticated endpoints.
- Dynamic imagery uses live server route, current assigned driver photo and other passenger count when supplied.
- Private channel updates use Reverb with foreground polling recovery; recipient links include an expiring browser-readable tracking page.

Milestone 4 private trip streams subscribe to the current bearer session user and ride epoch channels. Messages are invalidation signals; the app reloads authorized state. Foreground polling remains available on network failure. Driver avatars use the existing participant-only endpoint, and the server returns the assigned other passenger count.

## Milestone 7 artwork and responsive QA

Marketplace board [314:11901](https://www.figma.com/design/vZnjOHaDOOTbkfZ4XmPYrD/Ravu-Client-Share-Ride-App?node-id=314-11901) was manually inspected. Four isolated photo layers were copied from Figma (restaurant discovery 312 × 128, restaurant detail 345 × 172, store 312 × 128 and pharmacy 312 × 128), saved at 2×, placed on their matching category and detail surfaces, and identified as category illustrations. The sample business names, ratings, opening hours and distances are omitted; only server-provided listings and current terms appear. Service illustration vectors originate in the authorized Figma source. Native layout comparison includes compact and large-text cases, platform insets and buttons that grow with content. Actual device comparison is still required.

## Apple-inspired staging refinement

The Home destination card is now the first action, with balanced pickup and scheduling shortcuts followed by saved places and discovery. Ravu's palette, illustrations and localized labels remain in use. The selected ride and tab use animated color feedback; interactive Home, trip, notification and service cards use a restrained spring on press. Tab and planner/page movement affects only the current content so network operations are never duplicated. Android's animation-duration scale controls Compose motion. The updated English, Kiswahili and 200% text snapshots represent the approved staging layout direction. Physical-device gesture, screen-reader and reduced-motion acceptance remain pending.
