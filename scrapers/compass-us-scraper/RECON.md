# RECON — www.compass.com (United States)

This AI-generated scraper was produced with the AI prompt `docs/ai-scraper-recon-prompt.md`. An AI agent generated the repository from [multi-scraper-framework](https://github.com/andre-mei/multi-scraper-framework) using that project's `docs/prompts/example-prompt-scraping.md` for real estate. The repository README is the guide for giving that AI prompt to an AI agent to generate another property scraper.

Analysis of 2026-11-15, from a desktop browser (geolocated in Spain by the site; no US proxy), read-only: no
login, no form, no saved search. About 330 page loads, almost all as same-origin `fetch()` of whole pages
from an open compass.com tab, paced at ~2.6 s (the site's own bot rule allows 30 a minute). Target market
for the execution: **Oklahoma City**.

## 1. Summary

- **Scope**: residential sale (`/homes-for-sale/`) and rent (`/for-rent/`): houses, condos/co-ops,
  townhouses, multi-family, rental apartments. Out: land, "Other", commercial, sold/rented/pending searches.
- **Data source**: inline JSON states. Search pages: `(function (global) {global.uc={...};})(this);` with
  `sharedReactAppProps.initialResults.lolResults.{data[41 cards], totalItems}` and the search the server
  ran (`rawLolSearchQuery`). Detail pages: `window.__INITIAL_DATA__ = {"props":{"listingRelation":{"listing":{...}}}}`
  with everything (price, address, coordinates, size, amenities, MLS fields, contacts, media, dates).
- **`scraper.mode: DELEGATED`.** AWS WAF in front of every URL: a request without the `aws-waf-token`
  cookie gets **202, empty body, `x-amzn-waf-action: challenge`** (tested with `credentials: 'omit'` on a
  search page and a detail page). The token comes from a JavaScript challenge
  (`*.edge.sdk.awswaf.com`). The search API (`POST /api/v3/search/listTranslation`) is additionally behind
  reCAPTCHA v3 (`reCaptcha.blockThresholdPost: 0.8`; GETs bypass it: `bypassGet: true`). With a browser the
  first document of each page holds all the data: no scroll, click or AJAX capture.
- **Split strategy**: location × operation → USD price (binary, any integer bound) → sale property type.
  Every search must stay ≤ 369 results (9 pages × 41).
- **Contact verdict: OK.** Listing agent phone + email in the listing state on 32 / 32 Oklahoma City details
  (also printed on the page: "Listed by: Gwyn Self 405.550.5635 gwyn.self@cbokc.com … Coldwell Banker
  Select"). FSBO listings (other markets) give a relay email only.
- **Top risks**: the WAF's tolerance through US proxies (not tested); the site's rate rule (30 requests a
  minute per visitor); leaves above 369 in dense markets (only partly crawled); other MLSs' field names
  (MLS fields are read by name).
- **Coverage**: all key fields structured (operation, type, price, exact address and coordinates, beds,
  baths, sqft, year, lot, parking, HOA, contact, MLS number, photos, dates). Not on the site / not in the
  model: energy rating, orientation, agency fees, price-drop history, property tax, lease length.

## 2. Search mechanics

**Identity**: `https://www.compass.com`, US, USD, American English (UI and descriptions). Alias
`compass-us`. Server-rendered HTML with the JSON state inline (React hydrates it).

**URL grammar** (path segments; verified on the site, the server echoes the parsed search in
`rawLolSearchQuery`):

| Part | Grammar | Example | Server query |
|---|---|---|---|
| Operation | first segment | `/homes-for-sale/`, `/for-rent/` | `listingTypes [2]` / `[0]` |
| Location | location `seoId` | `/oklahoma-city-ok/`, `/oklahoma-county-ok/`, `/oklahoma/` (state), `/oklahoma-city-ok-73112/` (zip) | `locationIds [538470]` |
| Sale types | one segment per type, any number | `/single-family/condos/townhomes/co-ops/multi-family/` | `propertyTypesGlobal [...]` |
| Price | `/{min}-{max}-price/` | `/150001-200000-price/` | `minPrice/maxPrice` (rent: `minRent/maxRent`) |
| Bedrooms | `/{n}-bed/` (n+), `/{min}-{max}-bed/` | `/3-3-bed/` | `minBedrooms/maxBedrooms` |
| Sort | `/sort=asc-dom/` | | `sortOrder 46` (default 115) |
| Page | `/p-{n}/`, n = 2…9 | `/p-2/` | `start 41` |

Canonical order: operation, location, types, price, bed, sort, page. Invalid or unknown segments are dropped
by a redirect (e.g. `/price.min=…/` → only the max kept, `/for-rent/…/condos/` → `/for-rent/oklahoma-city-ok/`,
`/0-0-bed/` dropped). Phase 1 therefore checks `rawLolSearchQuery` against the split's filters and counts −1
when one is missing.

**Locations**: state (`oklahoma`, id 306486) > county (`<name>-county-ok`, type 4, hidden in the UI) > city
(type 1) > neighborhood (type 2) / zip (type 0). The "Oklahoma City" search (538470) returns its whole area
(Edmond, Yukon, Moore, Midwest City, Del City, Luther…). All 77 Oklahoma county slugs answer; sum of counties
= 26 572 / state 26 620 sale listings (99.8%; the rest have no county). Rent: 1 114 by county.

**Count**: `lolResults.totalItems`, exact (4 601 for `/homes-for-sale/oklahoma-city-ok/`; 41 + 41 + 39 = 121
for condos). No-results page: `totalItems 0`, `data []`. `allHomesCount` is a different number (incl. other
statuses), not used. Featured/nearby listings are not in the count.

**Filters**

| Filter | Encoding | Bounds | Notes |
|---|---|---|---|
| Price | `{min}-{max}-price` | both inclusive: 100000-150000 (327) + 150000-200000 (526) = 853 ≠ 825 = 100000-200000; with 150001: 327 + 498 = 825 | any integer; `{n}-price` = up to n; no "from" form → open top written 999999999 (`1500000-99999999-price` works) |
| Sale type | slugs `single-family`, `condos`, `townhomes`, `co-ops`, `multi-family`, `land`, `other` | — | single-family 3 866 + condos 121 + townhomes 56 + multi-family 131 + land 424 = 4 598 + other 6 → 4 601 (3 counted twice: condop) |
| Rent type | none in the URL | — | slugs are dropped on `/for-rent/` |
| Bedrooms | `{min}-{max}-bed` | inclusive | `0-0-bed` dropped (studios cannot be isolated); not used for splitting |

**Filter priority** (Oklahoma City sale, 4 174 in scope): price first — 100 000-200 000 holds 825 (all
types) and 150 001-200 000 holds 498, so the densest 5 000 USD bands are far below 369. Type second
(single-family is 92% of the sale volume, so a type split helps little). Rent (485): one price cut.

**Pagination**: `/p-N/` for N = 2…9. **Page 10 and beyond (and `start=369`) redirect to page 1.** Order
stable: 305 / 305 unique ids over 8 pages, both with the default order and with `sort=asc-dom`.

**Newest first**: `sort=asc-dom` (days on market ascending; `sortOrder` 46). The first results carry the
"New" badge. Names that look like it (`desc-listed_date`, `desc-updated`, `asc-listed_date`) are not
recognised and fall back to orders 114/115. Days on market keep counting through a price change (the
price-reduced townhouse 2215389243220460521 had DOM 80 after its 2026-10-30 reduction) ⇒ **PUBLICATION_DATE**.

**Result-page composition**: `lolResults.data` holds only the organic results: 41 on full pages (pages 1, 2,
3, 5-9 of Oklahoma City checked), 39 on the last page of a 121-result search. The ad card
(`adCardContent`), nearby results (`nearbyResults`, empty on the city search), building clusters
(`clusterFeatures`, `listingIdToClusterIdMap`) are separate keys. No promoted card repeated across pages.
`expectedListingsPerPage` = 41.

**Cards and ids**: card = `{listing:{listingIdSHA, title, media[], pageLink, navigationPageLink,
clusterSummary, badges, status…}}`. Listing link `pageLink` = `/homedetails/<slug>/<listingIdSHA>_lid/`
(`navigationPageLink` = the property page `…/<code>_pid/`, not used). Id regex `(\d{15,22})_lid`: 19 digits
in all samples. No tracking parameters. **Card price** (`title`, "$299,900"; rentals "$1,265", monthly) =
the detail's current price; **photo count** = `media.length` = the detail's photo count (50 = 50). Crawl
enrichment on.

## 3. Listing variants

- **Rent vs buy**: operation = `listingType` (2 sale, 0 rent) on the card search and the detail. Rent prices
  are monthly. Rentals: `masterType.GLOBAL` starts with "Rental"; `rentalInfo.leaseTerm` ("Lease Length:
  Yearly Renewal / Negotiable"); `date.available`; MLS fields "Security Deposit Paid", "Pets Allowed".
  Examples: `/homedetails/832-East-Dr-Unit-C-Oklahoma-City-OK-73105/2235015774550660697_lid/`.
- **Residential vs commercial**: the consumer site lists residential only; land and "Other" are sale types;
  "Mixed Use", "Non-Residential" appear inside "Other". Out of scope (rejected).
- **Type/subtype**: `detailedInfo.propertyType.masterType.GLOBAL` (Compass's normalized type, the same for
  every MLS) plus `LOCAL_2` (the MLS subtype). Table in §7.
- **Floors**: houses have none. Condos/apartments: `location.floor` ("1") on 2 / 32; building floors in
  `buildingInfo.buildingFloors` / "Stories" key detail. No penthouse wording seen (handled: "PH").
- **Bedrooms/bathrooms**: `size.bedrooms`, `fullBathrooms`, `halfBathrooms`, `totalBathrooms` (= full +
  half), `bathrooms` (2.5). Studios: `bedrooms` 0 (none in the samples). `totalRooms` 0 = not given.
- **Surfaces**: `size.squareFeet` (living area, sqft), `size.lotSizeInSquareFeet` (lot; condos 0-1 sqft).
- **New build**: MLS "Property Build Status" (`New Home`, `Under Construction`, `Existing`); search slug
  `new-construction` (Compass listing type 4). Compass "coming soon" listings: status 14.
- **Projects/developments**: new-development units are separate listings (`buildingInfo.buildingIdSHA`
  groups a building's units); no project page with a price range. `prjctId` not set (gap: the building id is
  not a project).
- **Duplicates**: one listing per MLS listing; several MLSs can feed one market (`contributingDatasetList`),
  the site merges them (one `listingIdSHA`).
- **Price variants**: `price.lastKnown` current, `price.listed` first list price (price reduction:
  2215389243220460521 listed 265 000 → 259 000). No "price on request" seen on cards. Always USD.
- **Status**: `status`/`localizedStatus`: 0 Active, 14 Coming Soon, 8 Pending, 10 Sold (a rented listing
  shows "Sold", status 5). Sold and pending pages stay online. Unknown id: **HTTP 404**, title
  "404 Error - Compass".
- **Lazy data**: none needed (all in the first document).
- **FSBO**: Fizber feed (`databaseSource national_fizber`, Compass listing type 5), e.g. Austin
  `/homedetails/3309-Bengston-St-Austin-TX-78702/2115201084781209833_lid/`; none in Oklahoma.

## 4. Coordinates, address and precision

- Sources: `location.latitude/longitude` (detail), the card's `location`, JSON-LD `geo` on the search page,
  MLS fields "Latitude/Longitude" (same point to 4 decimals). Chosen: `location.*`. 32 / 32 details,
  including the undisclosed one. Sanity box: lat 18-72, lon −180…−64.
- Address: `prettyAddress` ("6325 North Villa Avenue, Unit 136"), `streetNumber`, `street`, `unitNumber`,
  `city`, `state` ("OK"), `zipCode`, `county`, `neighborhood`, `locationEntities` (type 5 = the state,
  `{"name":"OK","seoId":"oklahoma"}`; seen for NY, NC, NM, DC too: "new-york", "district-of-columbia").
- State name: not on listing pages (checked OK, NY, NC, NM, DC details: title, breadcrumb and address all
  say "OK"); only the state search page title has it. ⇒ code → name table (`CompassStates`), cross-checked
  with the type-5 `seoId`.
- Precision distribution (32): EXACT 31 (street number + street), "Undisclosed Address" 1 (seller-hidden;
  the JSON still has the number, not used) ⇒ POSTCODE, `hideStNr`, no address.
- `isPrecise`: the site is nearly always exact ⇒ only EXACT/STREET are precise.

## 5. Advertiser and contact details

- **Signals**: `fullContacts[]` = `{contactType, contactName, company, phone, email, officeId, mlsId,
  licenseNum, consumerVisible}`; roles "Listing Agent", "Alternative Listing Agent", and on pending/sold
  listings "Selling Agent" (the buyer's side, ignored). `dealInfo.courtesyOf` = "Listing Courtesy of <brokerage>".
  `databaseSource.externalSourceName` = the feed (`oklahoma_mlsok_grid`, `national_fizber`,
  `listing_editor_manual` for Compass's own).
- **Phone/email**: in the page state and printed on the page; no reveal button, no login. Phones as
  "(405) 637-6611" (MLS) or "5122948468" (Compass agents). Normalized to `+1` + 10 digits; emails lower-cased.
- **Coverage**: Oklahoma City 32 / 32 with phone and email (agency). Compass's own (Austin): phone + email.
  FSBO (Austin, 2 / 2): email only, the relay `fsboinquiries@compass.com` ("For sale by owner, please
  contact", Fizber), no phone — stored, flagged as a relay here.
- **Quality**: direct agent numbers and emails (some brokerages show their office line; Compass agents their
  own).
- **Implementation**: plain parsing of the page state; no AJAX capture.
- **Verdict: OK.**

## 6. Field coverage matrix (32 Oklahoma City details; MLS fields from MLSOK)

| Model field | Source | Example | Coverage | Samples |
|---|---|---|---|---|
| operation | `listingType` | 2 / 0 | ALWAYS | 32 |
| type / subtype | `detailedInfo.propertyType.masterType.GLOBAL` (+ `LOCAL_2`) | "Condo" / "Condominium" | ALWAYS | 32 |
| price | `price.lastKnown` (else `listed`) | 299900 | ALWAYS | 32 |
| currency | site | USD | ALWAYS | — |
| topTerm | — (monthly rent ⇒ pipeline LONG_TERM) | | — | |
| country/province/city/postcode | `location.state/city/zipCode` (state → full name) | Oklahoma / Oklahoma City / 73112 | ALWAYS | 32 |
| address | `location.prettyAddress` | 6325 North Villa Avenue, Unit 136 | 31/32 | 32 |
| coordinates | `location.latitude/longitude` | 35.5356, −97.5571 | ALWAYS | 32 |
| bedrooms | `size.bedrooms` | 3 | 29/32 (not land/one income property) | 32 |
| bathrooms | `size.fullBathrooms` (else total) | 2 | 30/32 | 32 |
| roomsTot | `size.totalRooms` > 0 | 7 | 6/32 | 32 |
| surface | `size.squareFeet` × 0.0929 | 2 040 sqft → 190 m² | 30/32 | 32 |
| floorNr | `location.floor` | 1 | 2/32 | 32 |
| property levels | `size.stories` (houses) | 2 | 3/32 | 32 |
| amenities | `detailedInfo.amenities` | Fireplace, Deck | 31/32 | 32 |
| view | `detailedInfo.view` | "None" on all | 0/32 useful | 32 |
| condition | MLS "Property Build Status" | New Home, Under Construction | 3/32 | 30 |
| energy | — | | NEVER (not used in the US) | |
| orientation | MLS "Property Faces" (lot, not the unit) | North | not used | 9 |
| buildingAge (year) | `buildingInfo.buildingYearOpened` / "Year Built" | 2009 | 30/32 | 32 |
| building height | `buildingInfo.buildingFloors` / "Stories" | 2 | 2/32 | 32 |
| landSz | `size.lotSizeInSquareFeet` × 0.0929 (houses, buildings) | 9 378 sqft → 871 m² | 24/32 | 32 |
| parking | `detailedInfo.totalParkingSpaces` / `garageSpaces` | 3 | 15/32 | 32 |
| facilities | amenities (pool, gated, garage, common space…) | | SOMETIMES | 32 |
| house style | `architecturalStyle` | Ranch, A-Frame, Contemporary | 26/32 (Traditional/Craftsman unmapped) | 32 |
| material / roof | MLS "Construction Materials" / "Roof" | Brick & Frame / Composition | 30/32 | 32 |
| heating / cooling | MLS "Heating" / "Cooling", amenities | Central Gas / Electric | 22/32 | 32 |
| appliances | amenities | Dishwasher, Refrigerator | 15/32 | 32 |
| furnished | key detail "Furnished", amenity | Fully Furnished | 1/32 | 32 |
| commCharges (HOA) | `price.monthlySalesCharges` | 457 | 11/32 | 32 |
| deposit | MLS "Security Deposit Paid" | 1795 | 4/8 rentals | 8 |
| availability | `date.available` | 2026-11-18 | 4/8 rentals | 8 |
| policies (pets) | "Pet Policy", "Pets Allowed", amenity "Pet Friendly" | Allowed | 3/8 rentals | 8 |
| agency fees | — ("Buyer's Agent Compensation 3%" on Compass listings is the seller's offer) | | NEVER | |
| contact phone / email | `fullContacts` | +14055505635 / gwyn.self@cbokc.com | ALWAYS | 32 |
| usrType / agency / contact name | feed + `company` / `contactName` | AGENCY / Coldwell Banker Select / Gwyn Self | ALWAYS | 32 |
| extRefId | `externalId` (MLS #) | 1255598 | ALWAYS on MLS listings | 32 |
| externalId | `listingIdSHA` | 2237126537944742617 | ALWAYS | 32 |
| media | `media[]` + 414x276 thumb | 50 photos | ALWAYS | 32 |
| virtual tour | `visualAssets` cat. 3, MLS "Virtual Tour URL" | my.matterport.com | 4/32 | 32 |
| floor plan / video | — | | NEVER seen | 32 |
| description | `description` (full; the page cuts at "Continue Reading") | | ALWAYS | 32 |
| created / updated | `date.listed` / `date.updated` (epoch ms) | | ALWAYS (Compass coming-soon: no `listed`) | 32 |
| Display | — | | NEVER (residential site) | |
| lngSpkn | — | | NEVER | |
| FlatMate | — | | no share operation | |

## 7. Mapping tables

**Type** (`GLOBAL`, "Rental" removed):

| Site | Ours |
|---|---|
| Single Family, Mobile/Manufactured | RESIDENTIAL / RES_DETACHEDHOUSE_VILLA |
| Condo, Condop, Co-op, Apartment | RES_APARTMENT |
| Townhouse | RES_ATTACH_SEMIHOUSE |
| Multi Family [+ Duplex] with LOCAL_2 "Half Duplex", or a rental | RES_ATTACH_SEMIHOUSE (one unit) |
| Multi Family [+ Duplex], sale of the whole (Duplex, Triplex, Fourplex, FSBO "Multi Family") | RES_BUILDINGCASTLE |
| Land, Other, Mixed Use, Non-Residential, Commercial | out of scope (rejected) |
| anything else | `[PARSING_PENDING]`, rejected |

**Status** (`localizedStatus`): Active, Coming Soon, New, Price Change, Back on Market → live; Sold, Pending,
Rented, Leased, Contingent, Under Contract, Withdrawn, Expired, Off Market, Cancelled, Closed → delisted;
other → stored with a note.

**Amenities** (`detailedInfo.amenities`, 76 labels seen): Fireplace → FIREPLACE; Balcony, Deck, Patio,
Private Patio, Terrace, Roof Deck → BALCONY_TERRACE; Attic, Skylight; Laundry Room → UTILITY_ROOM;
Storage → CELLAR; Security System → ALARM; Elevator; Doorman/Concierge → CONCIERGE; Gym/Fitness Center;
Private Pool → POOL_PRIVATE; Pool (with an association) / Community Pool → POOL_SHARED; Garage, Attached
Garage, Detached Garage, Parking Included/Available, Additional Parking, Driveway, Carport → PARKING; Gated
Community → SECURITY; Common Outdoor Space, Playground, Clubhouse → COMMUNAL_AREAS; Dishwasher,
Refrigerator, Microwave, Range/Stove/Gas Stove, Oven, Washer, Dryer, Washer / Dryer in Unit → appliances;
Air Conditioning → AIR_CONDITIONER; Internet Included → INTERNET; Fully Furnished → FURNISHED; Gas Heat →
GAS; Hardwood/Tile/Carpet/Laminate/Vinyl Floors → floor type (only when one); Soaking Tub → BATHTUB; Open
Kitchen → OPEN_PLAN; Pet Friendly → PETS_ALLOWED. Kept in `othrAmens` without a note: Breakfast Bar/Nook,
Pantry, Walk-in/Custom Closet, Home Office, Formal Dining Room, Wet Bar, Window Treatments, Granite Kitchen
Counter, Stainless Steel Appliances, Kitchen Dining, Ceiling Fan, Laundry, Laundry Area, Laundry in
Building, Cable/Electricity Included, Porch, Basement, Spa, Corner Lot, Private Entrance, Guest House,
Disposal, Trash Compactor, Street Parking, Tennis Court, Pickleball. Style labels (A-Frame, Traditional…)
are skipped. Unknown → `othrAmens` + note.

**Style**: A-Frame, Bungalow, Colonial, Contemporary/Modern, Cottage, Log, Mediterranean, Ranch, Spanish,
Tudor, Victorian → HouseStyleEnum; Traditional, Craftsman, Dallas, Other, Farmhouse… → unset.

**Heating** (MLS): heat pump/geothermal → HEAT_PUMP; radiant/floor → UNDERFLOOR; gas/propane → GAS;
electric → ELECTRIC; oil → OIL; central → CENTRAL. **Cooling**: anything but None / ceiling fans → AC.
**Material**: brick, stone, frame/wood, concrete/block, steel; two ⇒ MIXED; masonry veneer, EFIS, siding,
stucco, vinyl → unset. **Roof**: metal, slate, tile, flat; composition/shingle → unset. **Build status**:
New Home → NEW_BUILD, Under Construction → UNFINISHED, Existing → unset. **Furnished**: Fully Furnished →
FURNISHED, Partially → SEMI, Unfurnished → UNFURNISHED. **View**: City, Park, Garden, Mountain, Ocean/Sea,
Courtyard, Street; "None" → unset.

## 8. Currency, tags and rejection rules

- `basic.price` = USD amount, `currency` USD, `originalPrice` left null. USD is the stored currency, so
  `postProcess` leaves both as set. Test: `postProcessLeavesAUsdPriceUnchanged`.
- Not converted (stay USD): `commCharges` (HOA), `securityDepositValue`.
- Tags: none (no inferred or fixed value).
- Rejected (`[PARSING_PENDING]`, return null): no/unknown `listingType`; no/unknown/out-of-scope type; no
  coordinates; neither phone nor email.
- Stored with a note (documented exceptions): unknown amenity (kept in `othrAmens`), style, view, heating,
  construction material, roof, build status, furnished wording, floor wording, unknown status. All
  descriptive, none mandatory.
- `[PARSING_SPECIFIC]`: no search state, a dropped filter, no listing state, no price, no coordinates.

## 9. Share operation

None on the site.

## 10. Page UI, anti-bot, HTTP vs browser

- **Anti-bot**: AWS WAF (cookie `aws-waf-token`, `*.edge.sdk.awswaf.com`, `x-amzn-waf-action: challenge`
  on a token-less request, 202 + empty body). Site flag `consumer_search_bot_verification_enforcement`:
  `rate_limit {maxRequests 30, suspiciousRequests 2, durationSeconds 60}`, `reCaptcha {blockThresholdGet 0.1,
  blockThresholdPost 0.8}`, `bypassGet true`. Datadog RUM, Segment, Heap, Contentsquare (analytics only).
  No block or CAPTCHA met at ~2.6 s per request from one browser.
- **HTTP mode is not possible**: no token without running the WAF's JavaScript. **DELEGATED** chosen; the
  scraper reads the first document (the DOM keeps `global.uc=` and `window.__INITIAL_DATA__`, checked on a
  live detail page).
- **Cookie consent**: TrustArc (`consent.trustarc.com`, `#consent_blackbar`, `#teconsent`); the banner did not
  open in the recon session (US "implied" notice). Reject selector = TrustArc's standard
  `#truste-consent-required` (RECON-UNVERIFIED).
- **Other pop-ups**: none seen (no login wall, no app banner on desktop).
- **Competitors** (warm-up, off): redfin.com, realtor.com, homes.com (selectors RECON-UNVERIFIED).
- **Canary**: https://www.weather.gov/ (neutral, US).
- **Hints**: host `compass.`, homepage `(?i)https?://(www\.)?compass\.com/?`, content marker "compass",
  pagination `/p-\d+/` (`a[data-testid^='cx-react-pagination-page-']`), logo
  `a[data-tn='ucCorpNav-compassLogotype']`.

## 11. Fixtures index

See `src/test/resources/fixtures/README.md`: 4 search pages (Oklahoma City sale p1, condos p3, rent p1,
co-ops zero), 16 detail pages (house, condo, undisclosed address, half duplex, whole duplex, townhouse,
price reduction, furnished rental house, rental apartment, rental house, FSBO Austin, Compass coming soon
Austin, land, "Other", pending, sold) and the 404 page.

## 12. Open questions, gaps, first live run

**Model/engine gaps**: price-drop history (`price.listed` vs `lastKnown`, `history[]`), property tax
(`price.charges` type 0, `assessorDetails.propertyTax`), lease length, open houses, school ratings,
"Buyer's Agent Compensation", building id of new developments (no project page), Days on Market. The HTTP
mode would need the WAF token (no engine support). Studios cannot be isolated by URL (`0-0-bed` dropped):
irrelevant for splitting by price.

**Uncertain**: FSBO and Compass manual listings outside Oklahoma (format checked on 4 Austin listings only);
MLS field names of other MLSs (heating, material, roof, deposit read by name); floor plans (category never
seen); the 414x276 thumbnail on `/m/0/<uuid>/` photo paths (seen only on `/m/<sha256>/`).

**First live run**:
1. Phase 0 through the delegator with US proxies; the returned HTML must contain the JSON states.
2. Rate: 3 workers, 3-9 s per page; watch 202/403/429 and reCAPTCHA interstitials.
3. Phase 1 tree for Oklahoma City: no "Page 10 requested" warning (a leaf above 369).
4. Grep `[PARSING_PENDING]` for new amenity/style/heating labels and statuses.
5. If the TrustArc banner appears, verify the reject selector.
