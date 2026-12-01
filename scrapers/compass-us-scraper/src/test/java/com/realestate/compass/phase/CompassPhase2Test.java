package com.realestate.compass.phase;

import com.scraper.flavor.cms.domain.ListingIdUrl;
import com.scraper.flavor.cms.domain.SplitCount;
import com.scraper.flavor.cms.phase.NewestFirstSort;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompassPhase2Test {

    private static final String SPLIT = "https://www.compass.com/homes-for-sale/oklahoma-city-ok/single-family/150001-200000-price/";
    private final CompassPhase2 phase2 = new CompassPhase2(new CompassScraperDetails());

    private List<ListingIdUrl> ids(String fixture) {
        return phase2.resolveListingIDs(Fixtures.page(SPLIT, Fixtures.read(fixture), 200));
    }

    @Test
    void aFullPageHoldsExactlyTheExpectedOrganicListings() {
        List<ListingIdUrl> listings = ids("search-okc-buy-p1.html");
        assertEquals(new CompassScraperDetails().expectedListingsPerPage(), listings.size());
        assertEquals(41, new HashSet<>(listings.stream().map(ListingIdUrl::getListingId).toList()).size());
        ListingIdUrl first = listings.get(0);
        assertEquals("compass-us2238062985855731817", first.getListingId());
        assertEquals("2238062985855731817", first.getOriginalListingId());
        assertEquals("https://www.compass.com/homedetails/6325-N-Villa-Ave-Unit-136-Oklahoma-City-OK-73112/2238062985855731817_lid/",
                first.getUrl());
        assertEquals("299900", first.getCrawlPrice());
        assertEquals(3, first.getCrawlImageCount(), "one per card media entry (the fixture keeps 3)");
    }

    @Test
    void lastPartialPageAndRentPage() {
        List<ListingIdUrl> condos = ids("search-okc-condos-p3.html");
        assertEquals(39, condos.size(), "121 results = 41 + 41 + 39");
        assertEquals("2500000", condos.get(34).getCrawlPrice());
        List<ListingIdUrl> rent = ids("search-okc-rent-p1.html");
        assertEquals(41, rent.size());
        assertEquals("3950", rent.get(0).getCrawlPrice(), "monthly rent");
        assertEquals(45, rent.get(0).getCrawlImageCount());
    }

    @Test
    void noResultsAndNonSearchPagesGiveNoIds() {
        assertTrue(ids("search-okc-coops-zero.html").isEmpty());
        assertTrue(ids("detail-unknown-404.html").isEmpty());
        assertTrue(ids("detail-buy-house-2237126537944742617.html").isEmpty());
    }

    @Test
    void cardPriceIsOnlyAPlainDollarAmount() {
        assertEquals(1795L, CompassPage.dollars("$1,795"));
        assertEquals(2500000L, CompassPage.dollars("$2,500,000"));
        assertNull(CompassPage.dollars("Price Upon Request"));
        assertNull(CompassPage.dollars("$1.2M"));
    }

    @Test
    void idComesFromListingLinksOnly() {
        assertEquals("2237126537944742617", phase2.resolveIdFromListingUrl(
                "https://www.compass.com/homedetails/1412-Riverwind-Dr-Midwest-City-OK-73130/2237126537944742617_lid/"));
        assertEquals("2215393069935964601", phase2.resolveIdFromListingUrl(
                "/homedetails/Undisclosed-Address-Oklahoma-City-OK-73120/2215393069935964601_lid/?x=1"));
        assertNull(phase2.resolveIdFromListingUrl("https://www.compass.com/homedetails/1412-Riverwind-Dr-Midwest-City-OK-73130/237S72_pid/"));
        assertNull(phase2.resolveIdFromListingUrl(SPLIT));
    }

    @Test
    void paginationAppendsThePageSegmentUpToPageNine() {
        SplitCount split = new SplitCount(SPLIT, "split", 400, List.of());
        assertEquals(SPLIT, phase2.resolvePagination(split, 0).getUrl());
        assertEquals(SPLIT + "p-2/", phase2.resolvePagination(split, 1).getUrl());
        assertEquals(SPLIT + "p-9/", phase2.resolvePagination(split, 8).getUrl());
        assertEquals(SPLIT + "p-9/", phase2.resolvePagination(split, 9).getUrl(), "page 10 would redirect to page 1");
    }

    @Test
    void newestFirstAddsTheDaysOnMarketSortBeforeThePage() {
        SplitCount split = new SplitCount(SPLIT, "split", 120, List.of());
        assertEquals(SPLIT + "sort=asc-dom/", phase2.resolveNewestFirstPagination(split, 0).getUrl());
        assertEquals(SPLIT + "sort=asc-dom/p-3/", phase2.resolveNewestFirstPagination(split, 2).getUrl());
        assertEquals(NewestFirstSort.PUBLICATION_DATE, phase2.effectiveNewestFirstSort());
        assertTrue(phase2.supportsCrawlEnrichment());
    }

    @Test
    void phaseBaseUrlIsTheUnfilteredSearch() {
        assertEquals("https://www.compass.com/homes-for-sale/oklahoma-city-ok/", phase2.getPhaseBaseUrl(SPLIT + "p-2/"));
        assertEquals("https://www.compass.com/for-rent/oklahoma-county-ok/",
                phase2.getPhaseBaseUrl("https://www.compass.com/for-rent/oklahoma-county-ok/1001-1500-price/"));
    }
}
