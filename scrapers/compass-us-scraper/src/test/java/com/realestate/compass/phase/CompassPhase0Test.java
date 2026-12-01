package com.realestate.compass.phase;

import com.realestate.dialect.model.RealEstateListing;
import com.scraper.commons.core.domain.Work;
import com.scraper.commons.core.domain.WorkResult;
import com.scraper.flavor.cms.domain.ListingIdUrl;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompassPhase0Test {

    private final CompassScraperDetails details = new CompassScraperDetails();
    private final CompassPhase1 phase1 = new CompassPhase1();
    private final CompassPhase0 phase0 = new CompassPhase0(details, phase1);
    private final CompassPhase2 phase2 = new CompassPhase2(details);
    private final CompassPhase3 phase3 = new CompassPhase3(null, null, details);

    @Test
    void fixtureSearchUsesTheSplitGrammar() {
        assertEquals("https://www.compass.com/homes-for-sale/oklahoma-city-ok/single-family/150001-200000-price/3-3-bed/",
                phase0.sampleSearch().getUrl());
    }

    @Test
    void idsFromAFullPageAreValid() {
        List<ListingIdUrl> ids = phase2.resolveListingIDs(Fixtures.page(phase0.sampleSearch().getUrl(),
                Fixtures.read("search-okc-buy-p1.html"), 200));
        assertEquals(details.expectedListingsPerPage(), ids.size());
        ids.forEach(id -> assertTrue(phase0.validateListingId(id.getListingId()), id.getListingId()));
        assertFalse(phase0.validateListingId("compass-us22MN4Z"));
        assertFalse(phase0.validateListingId("other-us2238062985855731817"));
        Work pick = phase0.getRandomListingToParseFromList(ids);
        assertNotNull(pick.getProperty("listingId"));
    }

    @Test
    void customValidationReadsTheCountOfTheFixtureSearch() {
        WorkResult page = Fixtures.page(phase0.sampleSearch().getUrl(), Fixtures.read("search-okc-buy-p1.html"), 200);
        assertTrue(phase0.customValidation(work -> page));
        WorkResult empty = Fixtures.page(phase0.sampleSearch().getUrl(), Fixtures.read("search-okc-coops-zero.html"), 200);
        assertFalse(phase0.customValidation(work -> empty));
    }

    @Test
    void detailAssertions() {
        RealEstateListing house = phase3.parseListingDetails(Fixtures.detail(CompassPhase3Test.HOUSE));
        assertFalse(phase0.validateListingDetailsParsing(house), "325 000 USD is outside the fixture band");
        house.getBasic().setPrice(175000d);
        assertTrue(phase0.validateListingDetailsParsing(house), "a 3-bedroom house in the band, with contact and photos");
        RealEstateListing condo = phase3.parseListingDetails(Fixtures.detail(CompassPhase3Test.CONDO));
        condo.getBasic().setPrice(175000d);
        assertFalse(phase0.validateListingDetailsParsing(condo), "not a house");
        assertFalse(phase0.validateListingDetailsParsing(null));
    }
}
