package com.realestate.compass.phase;

import com.realestate.compass.CompassConstants;
import com.scraper.commons.core.domain.Work;
import com.scraper.commons.core.domain.WorkResult;
import com.scraper.commons.core.filter.FilterValue;
import com.scraper.commons.core.filter.SplitFilter;
import com.scraper.flavor.cms.domain.SplitCount;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompassPhase1Test {

    private static final String SALE_BASE = "https://www.compass.com/homes-for-sale/oklahoma-city-ok/";
    private final CompassPhase1 phase1 = new CompassPhase1();

    private static List<FilterValue> basic(String operation) {
        return List.of(FilterValue.of(CompassConstants.REGIONS, "oklahoma-city-ok"),
                FilterValue.of(CompassConstants.OPERATIONS, operation));
    }

    private static List<FilterValue> with(List<FilterValue> base, FilterValue... more) {
        List<FilterValue> all = new java.util.ArrayList<>(base);
        all.addAll(List.of(more));
        return all;
    }

    // ==================== URL grammar (URLs verified on the site) ====================

    @Test
    void basicSaleSearchListsEveryInScopeType() {
        assertEquals(SALE_BASE + "single-family/condos/townhomes/co-ops/multi-family/",
                phase1.buildUrlFromFilters(basic(CompassConstants.OP_BUY)));
    }

    @Test
    void basicRentSearchHasNoTypeSegment() {
        assertEquals("https://www.compass.com/for-rent/oklahoma-city-ok/", phase1.buildUrlFromFilters(basic(CompassConstants.OP_RENT)));
    }

    @Test
    void priceRangeIsWrittenAsFromPlusOneToTo() {
        List<FilterValue> filters = with(basic(CompassConstants.OP_BUY),
                FilterValue.range(CompassConstants.PRICES_BUY, "150000", "200000"));
        assertEquals(SALE_BASE + "single-family/condos/townhomes/co-ops/multi-family/150001-200000-price/",
                phase1.buildUrlFromFilters(filters));
    }

    @Test
    void openBoundsBecomeZeroAndTheOpenMaximum() {
        assertEquals(SALE_BASE + "single-family/condos/townhomes/co-ops/multi-family/0-50000-price/",
                phase1.buildUrlFromFilters(with(basic(CompassConstants.OP_BUY),
                        FilterValue.range(CompassConstants.PRICES_BUY, null, "50000"))));
        assertEquals("https://www.compass.com/for-rent/oklahoma-city-ok/3001-999999999-price/",
                phase1.buildUrlFromFilters(with(basic(CompassConstants.OP_RENT),
                        FilterValue.range(CompassConstants.PRICES_RENT, "3000", null))));
    }

    @Test
    void typeSplitReplacesTheTypeList() {
        List<FilterValue> filters = with(basic(CompassConstants.OP_BUY),
                FilterValue.of(CompassConstants.PROPERTY_TYPES, "condos"),
                FilterValue.range(CompassConstants.PRICES_BUY, "100000", "200000"));
        assertEquals(SALE_BASE + "condos/100001-200000-price/", phase1.buildUrlFromFilters(filters));
    }

    @Test
    void basicSplitsAreLocationTimesOperation() {
        List<Work> splits = phase1.getBasicSplits();
        assertEquals(CompassConstants.REGIONS.size() * 2, splits.size());
        assertTrue(splits.stream().anyMatch(w -> w.getUrl().equals("https://www.compass.com/for-rent/oklahoma-city-ok/")));
    }

    @Test
    void priorityIsPriceThenTypeForSaleAndPriceForRent() {
        List<SplitFilter> sale = phase1.getFilterPriority(new SplitCount("u", "split", 4174, basic(CompassConstants.OP_BUY)));
        assertEquals(List.of(CompassConstants.REGIONS, CompassConstants.OPERATIONS, CompassConstants.PRICES_BUY,
                CompassConstants.PROPERTY_TYPES), sale);
        List<SplitFilter> rent = phase1.getFilterPriority(new SplitCount("u", "split", 485, basic(CompassConstants.OP_RENT)));
        assertEquals(List.of(CompassConstants.REGIONS, CompassConstants.OPERATIONS, CompassConstants.PRICES_RENT), rent);
    }

    @Test
    void rangeListsNeverHoldZeroAndAreAscending() {
        for (var filter : List.of(CompassConstants.PRICES_BUY, CompassConstants.PRICES_RENT)) {
            assertFalse(filter.getValues().contains("0"));
            long previous = 0;
            for (String value : filter.getValues()) {
                assertTrue(Long.parseLong(value) > previous, value);
                previous = Long.parseLong(value);
            }
        }
    }

    // ==================== Counts ====================

    private SplitCount count(String fixture, String url, List<FilterValue> filters) {
        Work work = Work.builder(url).filters(filters).build();
        WorkResult result = WorkResult.success(work, Fixtures.read(fixture), 200, Duration.ZERO, "test");
        return phase1.parseSplitCount(result);
    }

    @Test
    void countIsTotalItemsOfTheSearchState() {
        assertEquals(4601, count("search-okc-buy-p1.html", SALE_BASE, List.of()).getResultCount());
        assertEquals(485, count("search-okc-rent-p1.html", "https://www.compass.com/for-rent/oklahoma-city-ok/",
                basic(CompassConstants.OP_RENT)).getResultCount());
    }

    @Test
    void zeroOnlyWhenTheSiteSaysSo() {
        assertEquals(0, count("search-okc-coops-zero.html", SALE_BASE + "co-ops/",
                with(basic(CompassConstants.OP_BUY), FilterValue.of(CompassConstants.PROPERTY_TYPES, "co-ops"))).getResultCount());
    }

    @Test
    void unreadablePagesCountMinusOne() {
        assertEquals(-1, count("detail-unknown-404.html", SALE_BASE, List.of()).getResultCount());
        assertEquals(-1, count("detail-buy-house-2237126537944742617.html", SALE_BASE, List.of()).getResultCount());
    }

    @Test
    void aDroppedFilterOrAnotherPageCountsMinusOne() {
        // the sale p1 page ran no price filter: the site dropped the one asked for
        assertEquals(-1, count("search-okc-buy-p1.html", SALE_BASE + "100001-200000-price/",
                with(basic(CompassConstants.OP_BUY), FilterValue.range(CompassConstants.PRICES_BUY, "100000", "200000"))).getResultCount());
        // a rent page answering a sale split
        assertEquals(-1, count("search-okc-rent-p1.html", SALE_BASE, basic(CompassConstants.OP_BUY)).getResultCount());
        // page 3 (start=82) answering a first page
        assertEquals(-1, count("search-okc-condos-p3.html", SALE_BASE + "condos/",
                with(basic(CompassConstants.OP_BUY), FilterValue.of(CompassConstants.PROPERTY_TYPES, "condos"))).getResultCount());
    }
}
