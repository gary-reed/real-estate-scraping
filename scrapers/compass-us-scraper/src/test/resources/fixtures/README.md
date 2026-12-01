# Fixtures

Saved pages for the Compass unit tests. This AI-generated real-estate scraper was produced with the AI prompt `docs/ai-scraper-recon-prompt.md`. An AI agent generated the repository from [multi-scraper-framework](https://github.com/andre-mei/multi-scraper-framework) (`docs/prompts/example-prompt-scraping.md`, real estate).

Real compass.com pages captured during the recon on 2026-11-15 from the analyst's browser (same-origin
`fetch()` of whole pages from an open compass.com tab; no login, no form). Each file keeps only the inline
JSON state the scraper reads, in the same `<script>` wrapper as the live page:

- search pages: `<script type="text/javascript">(function (global) {global.uc={...};})(this);</script>`
- detail pages: `<script>window.__INITIAL_DATA__ = {...};</script>`

Trimming (the scraper does not read what was removed):
- **Searches**: `global.uc` keeps `appName`, `constructedUrl`, `itemsPerPage` and
  `sharedReactAppProps.initialResults` (`allHomesCount`, `lolResults`, `nearbyResults`, `rawLolSearchQuery`).
  Cards keep `listingIdSHA`, `title`, `media`, `status`, `pageLink` (and `clusterSummary`, `badges` in the p1
  page). `search-okc-buy-p1.html`: each card's `media` cut to its first 3 items (the first with its URL);
  the other pages: `media` items reduced to `{"category":0}`, with the real count.
- **Details**: `props.listingRelation.listing` with the fields Phase 3 reads; `media` cut to 1-2 photos;
  `description` cut to 100-400 characters; `listingDetails` reduced to the MLS fields the parser reads (plus
  "Fencing" and "Other Rooms", which it ignores); schools, assessor data, price history, disclaimers and
  `props` other than `shouldHideContacts` removed. Contact fields reduced to role, name, company, phone,
  email, `consumerVisible`.

| File | Page |
|---|---|
| `search-okc-buy-p1.html` | `/homes-for-sale/oklahoma-city-ok/`: 41 cards, `totalItems` 4 601 |
| `search-okc-condos-p3.html` | `/homes-for-sale/oklahoma-city-ok/condos/p-3/`: last page, 39 cards, `start` 82, total 121 |
| `search-okc-rent-p1.html` | `/for-rent/oklahoma-city-ok/`: 41 cards, total 485, `listingTypes [0]` |
| `search-okc-coops-zero.html` | `/homes-for-sale/oklahoma-city-ok/co-ops/`: no results |
| `detail-buy-house-2237126537944742617.html` | House, Midwest City: half bath, 7 rooms, lot, HOA $400/yr, open house, matterport tour, 2 agents |
| `detail-buy-condo-2238062985855731817.html` | Condo, floor 1, unit 136, HOA $457/month, community pool |
| `detail-buy-undisclosed-2215393069935964601.html` | Condo with "Undisclosed Address" (number in the JSON), A-Frame style, upper-case email |
| `detail-buy-half-duplex-2238079694058762329.html` | Multi Family / Duplex, LOCAL_2 "Half Duplex"; HOA typo $132,000/yr |
| `detail-buy-duplex-building-2225620095017562849.html` | Whole duplex (Residential Income), under construction, 2 floors, 8 parking spaces |
| `detail-buy-townhouse-2236617171499468609.html` | Townhouse (in a fourplex), 85 000 USD, no parking |
| `detail-buy-price-reduced-townhouse-2215389243220460521.html` | Price reduced: `listed` 265 000, `lastKnown` 259 000 |
| `detail-rent-furnished-house-2237322905083294993.html` | Rental house, fully furnished, pets allowed, 1907 |
| `detail-rent-apartment-2235015774550660697.html` | Rental apartment: deposit 1 795, available date, no pets, new home |
| `detail-rent-house-2237278785887162361.html` | Rental house from a large landlord (out-of-state phone) |
| `detail-buy-fsbo-austin-2115201084781209833.html` | Austin TX, FSBO (Fizber): relay email only, Multi Family sold whole |
| `detail-buy-coming-soon-compass-austin-2184922358551059729.html` | Austin TX, Compass's own "Coming Soon" (status 14): digit-only phones, no MLS #, `/m/0/<uuid>/` photo |
| `detail-buy-land-2217558820064601937.html` | Land (out of scope) |
| `detail-buy-other-2225706737002613129.html` | "Other" / Residential Income (out of scope) |
| `detail-pending-2236470987010386929.html` | Pending (status 8) |
| `detail-sold-2216127513639140169.html` | Sold (status 10) |
| `detail-unknown-404.html` | The site's 404 page (HTTP 404, "404 Error - Compass"), shortened |
