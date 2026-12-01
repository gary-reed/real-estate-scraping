package com.realestate.compass.phase;

import com.realestate.compass.CompassConstants;
import com.realestate.dialect.model.Basic;
import com.realestate.dialect.model.Basic.SubTypeEnum;
import com.realestate.dialect.model.RealEstateListing;
import com.scraper.commons.core.domain.Work;
import com.scraper.commons.core.domain.WorkResult;
import com.scraper.commons.core.model.GeoPoint;
import com.scraper.commons.core.phase.ScraperBasicDetails;
import com.scraper.flavor.cms.domain.ListingIdUrl;
import com.scraper.flavor.cms.domain.SplitCount;
import com.scraper.flavor.cms.phase.Phase0Validation;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Function;

/**
 * Fixture: Oklahoma City, houses for sale, 150 001 - 200 000 USD, exactly 3 bedrooms: 294 results on
 * 2026-11-15 (so page 1 is a full page of 41). Same grammar as the splits, plus the site's bedroom segment
 * ({@code 3-3-bed}), which the splits do not use.
 */
@Component
public class CompassPhase0 implements Phase0Validation<RealEstateListing> {

    private static final Logger log = LoggerFactory.getLogger(CompassPhase0.class);

    static final String SPECIFIC_SPLIT_URL = CompassConstants.SITE_URL
            + "/homes-for-sale/oklahoma-city-ok/single-family/150001-200000-price/3-3-bed/";

    private static final double MIN_PRICE = 150_001, MAX_PRICE = 200_000;
    private static final int EXPECTED_BEDROOMS = 3;
    /** The Oklahoma City search area (Edmond to Norman, Yukon to Choctaw), generous. */
    private static final double LAT_MIN = 35.0, LAT_MAX = 36.0, LON_MIN = -98.2, LON_MAX = -97.0;
    private static final int MIN_PLAUSIBLE_COUNT = 100;

    private final ScraperBasicDetails scraperDetails;
    private final CompassPhase1 phase1;

    public CompassPhase0(ScraperBasicDetails scraperDetails, CompassPhase1 phase1) {
        this.scraperDetails = scraperDetails;
        this.phase1 = phase1;
    }

    @Override
    public Work sampleSearch() {
        return new Work(SPECIFIC_SPLIT_URL);
    }

    @Override
    public boolean validateListingId(String listingId) {
        if (listingId == null || !listingId.startsWith(scraperDetails.getSiteAlias())) {
            return false;
        }
        return listingId.substring(scraperDetails.getSiteAlias().length()).matches(CompassPage.RAW_ID_REGEX);
    }

    @Override
    public Work getRandomListingToParseFromList(List<ListingIdUrl> listings) {
        if (listings == null || listings.isEmpty()) {
            return null;
        }
        ListingIdUrl chosen = listings.get((int) (Math.random() * listings.size()));
        return Work.builder(chosen.getUrl()).property("listingId", chosen.getListingId()).build();
    }

    @Override
    public boolean validateListingDetailsParsing(RealEstateListing parsed) {
        if (parsed == null || parsed.getBasic() == null) {
            log.warn("Phase 0: listing not parsed");
            return false;
        }
        Basic basic = parsed.getBasic();
        if (basic.getPropertyType() != Basic.TypeEnum.RESIDENTIAL || basic.getPropertySubType() != SubTypeEnum.RES_DETACHEDHOUSE_VILLA) {
            log.warn("Phase 0: expected a residential detached house, got {} / {}", basic.getPropertyType(), basic.getPropertySubType());
            return false;
        }
        if (basic.getOperation() != Basic.OperationEnum.BUY) {
            log.warn("Phase 0: expected BUY, got {}", basic.getOperation());
            return false;
        }
        Double price = basic.getPriceInSiteCurrency();
        if (price == null || price < MIN_PRICE || price > MAX_PRICE || !"USD".equals(basic.getCurrency())) {
            log.warn("Phase 0: price {} {} outside the fixture band", price, basic.getCurrency());
            return false;
        }
        if (parsed.getProperty() == null || !Integer.valueOf(EXPECTED_BEDROOMS).equals(parsed.getProperty().getBedrooms())) {
            log.warn("Phase 0: expected {} bedrooms, got {}", EXPECTED_BEDROOMS,
                    parsed.getProperty() == null ? null : parsed.getProperty().getBedrooms());
            return false;
        }
        GeoPoint point = parsed.getLocation() == null ? null : parsed.getLocation().getGeopoint();
        if (point == null || point.getLatitude() < LAT_MIN || point.getLatitude() > LAT_MAX
                || point.getLongitude() < LON_MIN || point.getLongitude() > LON_MAX) {
            log.warn("Phase 0: coordinates {} missing or outside the Oklahoma City area", point);
            return false;
        }
        if (!"Oklahoma".equals(parsed.getLocation().getProvince())) {
            log.warn("Phase 0: state {} is not Oklahoma", parsed.getLocation().getProvince());
            return false;
        }
        if (parsed.getContactExternal() == null
                || StringUtils.isAllBlank(parsed.getContactExternal().getExtPhone(), parsed.getContactExternal().getExtEmail())) {
            log.warn("Phase 0: neither phone nor email");
            return false;
        }
        if (parsed.getMedia() == null || parsed.getMedia().getImagesArray() == null
                || parsed.getMedia().getImagesArray().isEmpty()) {
            log.warn("Phase 0: no photos");
            return false;
        }
        return true;
    }

    /** The count parser is not exercised by the standard Phase 0: check it on the fixture search. */
    @Override
    public boolean customValidation(Function<Work, WorkResult> workExecutor) {
        SplitCount count = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            WorkResult result = workExecutor.apply(sampleSearch());
            if (result == null || result.isFailure() || result.isBlocked()) {
                log.warn("Phase 0: fixture search not fetched (attempt {}/3)", attempt);
                continue;
            }
            count = phase1.parseSplitCount(result);
            if (count.getResultCount() >= MIN_PLAUSIBLE_COUNT) {
                return true;
            }
            // -1 is a page with no search state (the Oklahoma City search has hundreds of homes).
            if (count.getResultCount() < 0 && attempt < 3) {
                int bytes = result.getContent() != null ? result.getContent().length() : 0;
                log.warn("Phase 0: fixture search had no search state ({} bytes, attempt {}/3) — fetching again",
                        bytes, attempt);
            }
        }
        log.warn("Phase 0: fixture search count {} is not plausible (expected at least {})",
                count == null ? null : count.getResultCount(), MIN_PLAUSIBLE_COUNT);
        return false;
    }
}
