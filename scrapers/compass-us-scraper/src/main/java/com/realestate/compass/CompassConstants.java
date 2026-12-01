package com.realestate.compass;

import com.scraper.commons.core.filter.EnumFilter;
import com.scraper.commons.core.filter.RangeFilter;

import java.util.ArrayList;
import java.util.List;

import static com.scraper.commons.core.filter.EnumFilter.entry;

/**
 * Site constants and split filters of compass.com (United States). Measured on 2026-11-15, see RECON.md.
 *
 * <p>Every page carries its data as JSON in an inline script, so the scraper reads JSON, never the
 * rendered DOM:
 * <pre>
 * Search:  https://www.compass.com/homes-for-sale/oklahoma-city-ok/single-family/condos/townhomes/co-ops/multi-family/
 *              150001-200000-price/p-2/
 *          → &lt;script&gt;(function (global) {global.uc={..."sharedReactAppProps":{"initialResults":{
 *              "lolResults":{"data":[41 cards],"totalItems":4174},"rawLolSearchQuery":{...}}}};})(this);
 * Detail:  https://www.compass.com/homedetails/1412-Riverwind-Dr-Midwest-City-OK-73130/2237126537944742617_lid/
 *          → &lt;script&gt;window.__INITIAL_DATA__ = {"props":{"listingRelation":{"listing":{...}}}};
 * </pre>
 * The search API itself ({@code POST /api/v3/search/listTranslation}) is not used: a POST is gated by
 * reCAPTCHA (score 0.8, per the page's own {@code consumer_search_bot_verification_enforcement} flag),
 * while GET pages bypass it. Every request, page or API, needs the AWS WAF token cookie: a request without
 * it gets {@code 202 x-amzn-waf-action: challenge} with an empty body, hence {@code scraper.mode: DELEGATED}.
 */
public final class CompassConstants {

    private CompassConstants() {}

    public static final String SITE_URL = "https://www.compass.com";

    /** Detail pages: {@code /homedetails/<address-slug>/<listingIdSHA>_lid/}. */
    public static final String DETAIL_PATH = "/homedetails/";

    // ==================== Paging ====================

    /** Cards per search page: always 41 ({@code itemsPerPage}), nearby/featured blocks are separate. */
    public static final int LISTINGS_PER_PAGE = 41;

    /**
     * The site serves pages {@code p-2} to {@code p-9} only: {@code p-10} and beyond (and {@code start=369})
     * redirect to page 1. A search is complete only below 9 x 41 = 369 results.
     */
    public static final int MAX_PAGES = 9;
    public static final int MAX_RESULTS_PER_SEARCH = MAX_PAGES * LISTINGS_PER_PAGE;

    /**
     * Newest first: days on market ascending ({@code sortOrder} 46; listings badged "New" come first). The
     * other names that look like a date sort ({@code desc-listed_date}, {@code desc-updated}) are not
     * recognised: they fall back to the generic order 114.
     */
    public static final String SORT_NEWEST = "sort=asc-dom";

    /** Upper bound written for an open price range (the URL grammar has no "min only" form). */
    public static final long OPEN_MAX_PRICE = 999_999_999L;

    // ==================== Operations (BASIC) ====================

    /**
     * The first path segment. Out of scope: sold / rented / under-contract searches (status filters of the
     * same paths) and the short-term-rental searches of a few beach markets.
     */
    public static final EnumFilter OPERATIONS = EnumFilter.withAliases("Op", "operation",
            entry("homes-for-sale", "BUY"),
            entry("for-rent", "RENT"));

    public static final String OP_BUY = "homes-for-sale";
    public static final String OP_RENT = "for-rent";

    // ==================== Property types (sale only) ====================

    /**
     * Sale property-type path segments in scope; several can follow each other in one URL, and the basic
     * sale search asks for all of them at once. Out of scope: {@code land} (424 in Oklahoma City, no
     * subtype in our model) and {@code other} (6: "Residential Income / Other", mixed use, non-residential,
     * mobile homes). Rent searches ignore these segments (the site has no rental type filter in the URL):
     * a rental's type is read on its detail page.
     */
    public static final EnumFilter PROPERTY_TYPES = EnumFilter.withAliases("Type", "property-type",
            entry("single-family", "House"),
            entry("condos", "Condo"),
            entry("townhomes", "Townhouse"),
            entry("co-ops", "Co-op"),
            entry("multi-family", "Multi-family"));

    /** All in-scope sale types, in the order the site writes them. */
    public static final String SALE_TYPES_PATH = String.join("/", PROPERTY_TYPES.getValues());

    // ==================== Locations (BASIC) ====================

    /**
     * The location {@code seoId} (second path segment). Oklahoma City ("oklahoma-city-ok", location 538470)
     * is the site's city search: it also returns its suburbs (Edmond, Yukon, Moore, Midwest City...).
     * Counts on 2026-11-15, in-scope sale types / all rentals: 4 174 / 485.
     *
     * <p>The 77 Oklahoma counties below are the state's complete partition (sum of the counties = 26 572 of
     * the state's 26 620 sale listings; the rest have no county). Enable them instead of the city for a
     * state run; a county search overlaps the city search, so never enable both. Counts: sale / rent.
     * Other states follow the same pattern ({@code <name>-county-<state>}, e.g. {@code travis-county-tx}).
     */
    public static final EnumFilter REGIONS = EnumFilter.withAliases("Loc", "location",
            entry("southwest-oklahoma-city-mustang-ok", "Southwest Oklahoma City / Mustang, OK")
            // , entry("oklahoma-city-ok", "Oklahoma City, OK")
            // , entry("adair-county-ok", "Adair County, OK")                //   166 /   0
            // , entry("alfalfa-county-ok", "Alfalfa County, OK")            //     8 /   0
            // , entry("atoka-county-ok", "Atoka County, OK")                //    80 /   0
            // , entry("beaver-county-ok", "Beaver County, OK")              //    16 /   0
            // , entry("beckham-county-ok", "Beckham County, OK")            //   146 /   7
            // , entry("blaine-county-ok", "Blaine County, OK")              //    95 /   0
            // , entry("bryan-county-ok", "Bryan County, OK")                //   449 /  10
            // , entry("caddo-county-ok", "Caddo County, OK")                //   103 /   1
            // , entry("canadian-county-ok", "Canadian County, OK")          // 1 556 / 158
            // , entry("carter-county-ok", "Carter County, OK")              //   423 /   2
            // , entry("cherokee-county-ok", "Cherokee County, OK")          //   572 /   5
            // , entry("choctaw-county-ok", "Choctaw County, OK")            //    65 /   0
            // , entry("cimarron-county-ok", "Cimarron County, OK")          //     1 /   0
            // , entry("cleveland-county-ok", "Cleveland County, OK")        // 1 472 / 151
            // , entry("coal-county-ok", "Coal County, OK")                  //    19 /   0
            // , entry("comanche-county-ok", "Comanche County, OK")          //   658 /   3
            // , entry("cotton-county-ok", "Cotton County, OK")              //    18 /   0
            // , entry("craig-county-ok", "Craig County, OK")                //   134 /   0
            // , entry("creek-county-ok", "Creek County, OK")                //   360 /   4
            // , entry("custer-county-ok", "Custer County, OK")              //   225 /  21
            // , entry("delaware-county-ok", "Delaware County, OK")          //   838 /   1
            // , entry("dewey-county-ok", "Dewey County, OK")                //    18 /   0
            // , entry("ellis-county-ok", "Ellis County, OK")                //    25 /   0
            // , entry("garfield-county-ok", "Garfield County, OK")          //   261 /   4
            // , entry("garvin-county-ok", "Garvin County, OK")              //   170 /   1
            // , entry("grady-county-ok", "Grady County, OK")                //   524 /   6
            // , entry("grant-county-ok", "Grant County, OK")                //    15 /   0
            // , entry("greer-county-ok", "Greer County, OK")                //    37 /   0
            // , entry("harmon-county-ok", "Harmon County, OK")              //     6 /   0
            // , entry("harper-county-ok", "Harper County, OK")              //    11 /   0
            // , entry("haskell-county-ok", "Haskell County, OK")            //   151 /   0
            // , entry("hughes-county-ok", "Hughes County, OK")              //    64 /   0
            // , entry("jackson-county-ok", "Jackson County, OK")            //   109 /   1
            // , entry("jefferson-county-ok", "Jefferson County, OK")        //     7 /   0
            // , entry("johnston-county-ok", "Johnston County, OK")          //    38 /   2
            // , entry("kay-county-ok", "Kay County, OK")                    //    44 /   0
            // , entry("kingfisher-county-ok", "Kingfisher County, OK")      //   143 /   4
            // , entry("kiowa-county-ok", "Kiowa County, OK")                //    59 /   0
            // , entry("latimer-county-ok", "Latimer County, OK")            //    95 /   0
            // , entry("le-flore-county-ok", "Le Flore County, OK")          //   386 /   5
            // , entry("lincoln-county-ok", "Lincoln County, OK")            //   287 /   1
            // , entry("logan-county-ok", "Logan County, OK")                //   809 /   7
            // , entry("love-county-ok", "Love County, OK")                  //   132 /   7
            // , entry("mcclain-county-ok", "McClain County, OK")            //   484 /  14
            // , entry("mccurtain-county-ok", "McCurtain County, OK")        //   863 /   0
            // , entry("mcintosh-county-ok", "McIntosh County, OK")          //   513 /   1
            // , entry("major-county-ok", "Major County, OK")                //    21 /   0
            // , entry("marshall-county-ok", "Marshall County, OK")          //   432 /   1
            // , entry("mayes-county-ok", "Mayes County, OK")                //   345 /   5
            // , entry("murray-county-ok", "Murray County, OK")              //   145 /   7
            // , entry("muskogee-county-ok", "Muskogee County, OK")          //   463 /   0
            // , entry("noble-county-ok", "Noble County, OK")                //    57 /   0
            // , entry("nowata-county-ok", "Nowata County, OK")              //    40 /   0
            // , entry("okfuskee-county-ok", "Okfuskee County, OK")          //    80 /   0
            // , entry("oklahoma-county-ok", "Oklahoma County, OK")          // 4 119 / 416
            // , entry("okmulgee-county-ok", "Okmulgee County, OK")          //   252 /   1
            // , entry("osage-county-ok", "Osage County, OK")                //   301 /   1
            // , entry("ottawa-county-ok", "Ottawa County, OK")              //   157 /   0
            // , entry("pawnee-county-ok", "Pawnee County, OK")              //   146 /   1
            // , entry("payne-county-ok", "Payne County, OK")                //   504 /  17
            // , entry("pittsburg-county-ok", "Pittsburg County, OK")        //   647 /   7
            // , entry("pontotoc-county-ok", "Pontotoc County, OK")          //   252 /  10
            // , entry("pottawatomie-county-ok", "Pottawatomie County, OK")  //   554 /  10
            // , entry("pushmataha-county-ok", "Pushmataha County, OK")      //   109 /   0
            // , entry("roger-mills-county-ok", "Roger Mills County, OK")    //    13 /   0
            // , entry("rogers-county-ok", "Rogers County, OK")              //   519 /   9
            // , entry("seminole-county-ok", "Seminole County, OK")          //   168 /   1
            // , entry("sequoyah-county-ok", "Sequoyah County, OK")          //   395 /   2
            // , entry("stephens-county-ok", "Stephens County, OK")          //    81 /   0
            // , entry("texas-county-ok", "Texas County, OK")                //    15 /   1
            // , entry("tillman-county-ok", "Tillman County, OK")            //    25 /   0
            // , entry("tulsa-county-ok", "Tulsa County, OK")                // 2 909 / 181
            // , entry("wagoner-county-ok", "Wagoner County, OK")            //   684 /  12
            // , entry("washington-county-ok", "Washington County, OK")      //   299 /  16
            // , entry("washita-county-ok", "Washita County, OK")            //    65 /   0
            // , entry("woods-county-ok", "Woods County, OK")                //    30 /   0
            // , entry("woodward-county-ok", "Woodward County, OK")          //    90 /   0
    );

    // ==================== Price (subdivision) ====================
    //
    // Segment "<min>-<max>-price/" (USD; sale price, or monthly rent on /for-rent/). Both bounds are
    // inclusive (100000-150000 + 150000-200000 = 853, 100000-150000 + 150001-200000 = 825 = 100000-200000),
    // so the URL is written with min = from + 1 and the engine's shared boundaries never count a listing
    // twice. A single number ("200000-price/") means "up to"; there is no "from" form, an open top is
    // written as OPEN_MAX_PRICE. The price filter takes any integer, so the lists below only decide how
    // fine a split can get: 5 000 USD where Oklahoma City sale prices are densest.

    /** USD. shortName "Price", as {@link #PRICES_RENT}. */
    public static final RangeFilter PRICES_BUY = RangeFilter.of("Price", concat(
            steps(10_000, 100_000, 10_000),
            steps(105_000, 600_000, 5_000),
            steps(610_000, 1_000_000, 10_000),
            steps(1_025_000, 2_000_000, 25_000),
            steps(2_100_000, 5_000_000, 100_000),
            List.of("5500000", "6000000", "7000000", "8000000", "10000000", "12500000", "15000000",
                    "20000000", "30000000", "50000000")));

    /** USD per month. shortName "Price", as {@link #PRICES_BUY}. */
    public static final RangeFilter PRICES_RENT = RangeFilter.of("Price", concat(
            steps(300, 3_000, 25),
            steps(3_100, 6_000, 100),
            steps(6_500, 10_000, 500),
            List.of("12500", "15000", "20000", "30000", "50000")));

    private static List<String> steps(long from, long to, long step) {
        List<String> values = new ArrayList<>();
        for (long value = from; value <= to; value += step) {
            values.add(Long.toString(value));
        }
        return values;
    }

    @SafeVarargs
    private static List<String> concat(List<String>... parts) {
        List<String> all = new ArrayList<>();
        for (List<String> part : parts) {
            all.addAll(part);
        }
        return List.copyOf(all);
    }
}
