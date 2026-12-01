package com.realestate.compass.phase;

import com.realestate.compass.CompassConstants;
import com.scraper.commons.core.ScraperLanguage;
import com.scraper.commons.core.phase.ScraperBasicDetails;
import org.springframework.stereotype.Component;

/** compass.com, United States. Prices in USD, pages in American English. */
@Component
public class CompassScraperDetails implements ScraperBasicDetails {

    @Override
    public String getSiteAlias() {
        return "compass-us";
    }

    @Override
    public String getBaseDomain() {
        return CompassConstants.SITE_URL;
    }

    /** {@code itemsPerPage} of every search page; nearby and promoted blocks are outside the 41 cards. */
    @Override
    public int expectedListingsPerPage() {
        return CompassConstants.LISTINGS_PER_PAGE;
    }

    /** 9 pages x 41: page 10 redirects to page 1. */
    @Override
    public int getMaxCountPerSearch() {
        return CompassConstants.MAX_RESULTS_PER_SEARCH;
    }

    @Override
    public ScraperLanguage getLanguage() {
        return ScraperLanguage.ENGLISH_US;
    }

    @Override
    public String getCountryCode() {
        return "us";
    }

    @Override
    public String getCurrency() {
        return "USD";
    }
}
