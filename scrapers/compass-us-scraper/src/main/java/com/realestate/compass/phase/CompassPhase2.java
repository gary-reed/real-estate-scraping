package com.realestate.compass.phase;

import com.fasterxml.jackson.databind.JsonNode;
import com.realestate.compass.CompassConstants;
import com.scraper.commons.core.domain.Work;
import com.scraper.commons.core.domain.WorkResult;
import com.scraper.commons.core.phase.ScraperBasicDetails;
import com.scraper.flavor.cms.domain.ListingIdUrl;
import com.scraper.flavor.cms.domain.SplitCount;
import com.scraper.flavor.cms.phase.NewestFirstSort;
import com.scraper.flavor.cms.phase.Phase2Crawling;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Page N (N &ge; 2) of a split is the same path with {@code p-N/} appended; pages 2 to 9 exist, page 10 and
 * beyond redirect to page 1. The cards are {@code lolResults.data} of the page state: always the organic
 * results of the search (41 on a full page, 39 on the last page of a 121-result search). Nearby results
 * ({@code nearbyResults}), the ad card ({@code adCardContent}) and building clusters are separate keys, never
 * in that array. The stored URL is the card's {@code pageLink} ({@code /homedetails/<slug>/<id>_lid/}).
 */
@Component
public class CompassPhase2 implements Phase2Crawling {

    private static final Logger log = LoggerFactory.getLogger(CompassPhase2.class);

    private static final Pattern PAGE_SEGMENT = Pattern.compile("p-\\d+/$");
    private static final Pattern SORT_SEGMENT = Pattern.compile("sort=[^/]+/");
    private static final Pattern BASE = Pattern.compile("^(https?://[^/]+/[^/]+/[^/]+/)");

    private final ScraperBasicDetails scraperDetails;

    public CompassPhase2(ScraperBasicDetails scraperDetails) {
        this.scraperDetails = scraperDetails;
    }

    @Override
    public String getSiteAlias() {
        return scraperDetails.getSiteAlias();
    }

    @Override
    public String resolveIdFromListingUrl(String url) {
        return CompassPage.idOfDetailUrl(url);
    }

    /**
     * {@code <split>/p-N/} for the page index N-1. A split above 369 results (a single price that cannot be
     * cut further) still asks for its later pages: they are clamped to page 9, because the site would answer
     * page 1 again.
     */
    @Override
    public Work resolvePagination(SplitCount split, int pageNumber) {
        return new Work(pageUrl(firstPage(split.getSplitUrl()), pageNumber));
    }

    /** Same page with the newest-first sort ({@code sort=asc-dom/}) before the page segment. */
    @Override
    public Work resolveNewestFirstPagination(SplitCount split, int pageNumber) {
        return new Work(pageUrl(firstPage(split.getSplitUrl()) + CompassConstants.SORT_NEWEST + "/", pageNumber));
    }

    /**
     * Days on market ascending: a new listing goes to the top and stays in publication order; a price
     * change does not move it (DOM keeps counting).
     */
    @Override
    public NewestFirstSort newestFirstSort() {
        return NewestFirstSort.PUBLICATION_DATE;
    }

    /**
     * The card title is the current price as the detail shows it ({@code price.lastKnown}: "$299,900",
     * rentals "$1,265" a month) and the card {@code media} array has one entry per photo of the detail page
     * (50 = 50 on the samples compared).
     */
    @Override
    public boolean supportsCrawlEnrichment() {
        return true;
    }

    @Override
    public List<ListingIdUrl> resolveListingIDs(WorkResult result) {
        JsonNode data = CompassPage.initialResults(CompassPage.searchState(result.getContent()))
                .path("lolResults").path("data");
        if (!data.isArray()) {
            int bytes = result.getContent() != null ? result.getContent().length() : 0;
            log.warn("[PARSING_SPECIFIC] No search state in the page (status {}, {} bytes): {}",
                    result.getHttpStatusCode(), bytes,
                    result.getWork() != null ? result.getWork().getUrl() : null);
            return List.of();
        }
        Set<String> seen = new HashSet<>();
        List<ListingIdUrl> listings = new ArrayList<>();
        for (JsonNode item : data) {
            JsonNode card = item.path("listing");
            String link = CompassPage.text(card, "pageLink");
            String id = CompassPage.idOfDetailUrl(link);
            if (id == null) {
                log.debug("[PARSING_PENDING] Card without a listing link skipped: {}", link);
                continue;
            }
            if (!seen.add(id)) {
                continue;
            }
            JsonNode media = card.get("media");
            Long price = CompassPage.dollars(CompassPage.text(card, "title"));
            ListingIdUrl listing = createListingIdUrl(CompassPage.absolute(link),
                    price == null ? null : price.toString(),
                    media != null && media.isArray() ? media.size() : null);
            if (listing != null) {
                listing.setReferrer(CompassConstants.SITE_URL + "/");
                listings.add(listing);
            }
        }
        log.debug("Extracted {} listing IDs from page", listings.size());
        return listings;
    }

    /** The unfiltered search of the split's operation and location ({@code /homes-for-sale/oklahoma-city-ok/}). */
    @Override
    public String getPhaseBaseUrl(String splitUrl) {
        if (splitUrl == null) {
            return null;
        }
        Matcher matcher = BASE.matcher(splitUrl);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** The split URL without a page or sort segment, ending with "/". */
    private static String firstPage(String splitUrl) {
        String url = splitUrl.endsWith("/") ? splitUrl : splitUrl + "/";
        url = PAGE_SEGMENT.matcher(url).replaceFirst("");
        return SORT_SEGMENT.matcher(url).replaceAll("");
    }

    private static String pageUrl(String base, int pageIndex) {
        if (pageIndex <= 0) {
            return base;
        }
        int page = pageIndex + 1;
        if (page > CompassConstants.MAX_PAGES) {
            log.warn("Page {} requested for {}: the site stops at page {}, asking page {} again",
                    page, base, CompassConstants.MAX_PAGES, CompassConstants.MAX_PAGES);
            page = CompassConstants.MAX_PAGES;
        }
        return base + "p-" + page + "/";
    }
}
