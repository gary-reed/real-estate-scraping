package com.realestate.compass.phase;

import com.fasterxml.jackson.databind.JsonNode;
import com.realestate.compass.CompassConstants;
import com.scraper.commons.core.domain.Work;
import com.scraper.commons.core.domain.WorkResult;
import com.scraper.commons.core.filter.FilterValue;
import com.scraper.commons.core.filter.SplitFilter;
import com.scraper.flavor.cms.domain.SplitCount;
import com.scraper.flavor.cms.phase.Phase1Splitting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Splits are search page URLs (page 1 of each), written in the site's own path grammar:
 * <pre>
 * https://www.compass.com/{homes-for-sale|for-rent}/{location seoId}/[{type}/...]/[{min}-{max}-price/]
 * https://www.compass.com/homes-for-sale/oklahoma-city-ok/single-family/condos/townhomes/co-ops/multi-family/
 * https://www.compass.com/homes-for-sale/oklahoma-city-ok/single-family/150001-200000-price/
 * https://www.compass.com/for-rent/oklahoma-city-ok/1001-1500-price/
 * </pre>
 * The count is {@code lolResults.totalItems} of the page state (exact). Subdivision: price (any integer
 * works, both bounds inclusive), then, for sale, the property type. A search reads at most 369 results
 * (9 pages), so the price lists go down to 5 000 USD steps.
 */
@Component
public class CompassPhase1 implements Phase1Splitting {

    private static final Logger log = LoggerFactory.getLogger(CompassPhase1.class);

    public CompassPhase1() {
    }

    @Override
    public List<Work> getBasicSplits() {
        List<Work> splits = new ArrayList<>();
        for (String region : CompassConstants.REGIONS.getValues()) {
            for (String operation : CompassConstants.OPERATIONS.getValues()) {
                List<FilterValue> filters = List.of(
                        FilterValue.of(CompassConstants.REGIONS, region),
                        FilterValue.of(CompassConstants.OPERATIONS, operation));
                String url = buildUrlFromFilters(filters);
                splits.add(Work.builder(url).filters(filters).property("splitBaseUrl", url).build());
            }
        }
        log.info("Built {} initial search splits ({} locations x {} operations)", splits.size(),
                CompassConstants.REGIONS.size(), CompassConstants.OPERATIONS.size());
        return splits;
    }

    @Override
    public List<SplitFilter> getBasicFilters() {
        return List.of(CompassConstants.REGIONS, CompassConstants.OPERATIONS);
    }

    /**
     * {@code lolResults.totalItems} of the search state. -1 when the page holds no search state (an error
     * page, a challenge, an empty body) and when the site dropped one of the filters the URL asked for: an
     * unknown or invalid path segment is removed by a redirect to the remaining search, whose count would
     * be wrong for this split. 0 only when the site says so.
     */
    @Override
    public SplitCount parseSplitCount(WorkResult result) {
        Work work = result.getWork();
        JsonNode results = CompassPage.initialResults(CompassPage.searchState(result.getContent()));
        JsonNode total = results.path("lolResults").get("totalItems");
        int count;
        if (total == null || !total.canConvertToInt() || !results.path("lolResults").path("data").isArray()) {
            int bytes = result.getContent() != null ? result.getContent().length() : 0;
            log.warn("[PARSING_SPECIFIC] No search state in the page (status {}, {} bytes): {}",
                    result.getHttpStatusCode(), bytes, work.getUrl());
            count = -1;
        } else if (!filtersApplied(work.getFilters(), results.path("rawLolSearchQuery"), work.getUrl())) {
            count = -1;
        } else {
            count = total.asInt();
        }
        return new SplitCount(work.getUrl(), "split", count, work.getFilters());
    }

    /**
     * The search the site actually ran ({@code rawLolSearchQuery}) has the operation, the price bounds and
     * (sale) the type filter of the split, and starts at the first result.
     */
    static boolean filtersApplied(List<FilterValue> filters, JsonNode query, String url) {
        if (query == null || !query.isObject()) {
            log.warn("[PARSING_SPECIFIC] No rawLolSearchQuery in the search state: {}", url);
            return false;
        }
        if (query.path("start").asInt(0) != 0) {
            log.warn("[PARSING_SPECIFIC] Search answered start={} instead of 0: {}", query.path("start").asInt(), url);
            return false;
        }
        Optional<String> operation = value(filters, CompassConstants.OPERATIONS);
        if (operation.isEmpty()) {
            return true;   // a URL without split filters (Phase 0's fixture search): nothing to compare
        }
        boolean buy = CompassConstants.OP_BUY.equals(operation.get());
        int listingType = query.path("listingTypes").path(0).asInt(-1);
        if (listingType != (buy ? CompassPhase3.LISTING_TYPE_SALE : CompassPhase3.LISTING_TYPE_RENTAL)) {
            log.warn("[PARSING_SPECIFIC] Search ran listing type {} for a {} split: {}", listingType, buy ? "sale" : "rent", url);
            return false;
        }
        Optional<long[]> price = priceBounds(filters);
        if (price.isPresent()) {
            long[] bounds = price.get();
            JsonNode min = query.get(buy ? "minPrice" : "minRent");
            JsonNode max = query.get(buy ? "maxPrice" : "maxRent");
            if (min == null || max == null || min.asLong() != bounds[0] || max.asLong() != bounds[1]) {
                log.warn("[PARSING_SPECIFIC] The site dropped or changed the price filter {}-{} (ran {} - {}): {}",
                        bounds[0], bounds[1], min, max, url);
                return false;
            }
        }
        if (buy && !query.path("propertyTypesGlobal").isArray()) {
            log.warn("[PARSING_SPECIFIC] The site dropped the property-type filter: {}", url);
            return false;
        }
        return true;
    }

    /**
     * Location and operation are the basic filters; then the price of the operation; then, for sale, the
     * property type (one segment per type; the basic sale search lists every in-scope type at once).
     */
    @Override
    public List<SplitFilter> getFilterPriority(SplitCount splitCount) {
        if (isBuy(splitCount.getFilters())) {
            return List.of(CompassConstants.REGIONS, CompassConstants.OPERATIONS,
                    CompassConstants.PRICES_BUY, CompassConstants.PROPERTY_TYPES);
        }
        return List.of(CompassConstants.REGIONS, CompassConstants.OPERATIONS, CompassConstants.PRICES_RENT);
    }

    /** Operation, location, the sale types (all in-scope types when not split by type), then the price. */
    @Override
    public String buildUrlFromFilters(List<FilterValue> filters) {
        String operation = value(filters, CompassConstants.OPERATIONS)
                .orElseThrow(() -> new IllegalArgumentException("operation filter missing: " + filters));
        String location = value(filters, CompassConstants.REGIONS)
                .orElseThrow(() -> new IllegalArgumentException("location filter missing: " + filters));
        StringBuilder url = new StringBuilder(CompassConstants.SITE_URL)
                .append('/').append(operation).append('/').append(location).append('/');
        if (CompassConstants.OP_BUY.equals(operation)) {
            url.append(value(filters, CompassConstants.PROPERTY_TYPES).orElse(CompassConstants.SALE_TYPES_PATH)).append('/');
        }
        priceBounds(filters).ifPresent(bounds -> url.append(bounds[0]).append('-').append(bounds[1]).append("-price/"));
        return url.toString();
    }

    @Override
    public boolean shouldSkipSplit(SplitCount split) {
        return false;
    }

    /**
     * The URL bounds of the split's price range: {@code (from, to]} written as {@code from + 1} to
     * {@code to}, because the site's bounds are both inclusive and the engine's sibling ranges share their
     * boundary. No lower bound is 0; no upper bound is {@link CompassConstants#OPEN_MAX_PRICE}.
     */
    static Optional<long[]> priceBounds(List<FilterValue> filters) {
        if (filters == null) {
            return Optional.empty();
        }
        return filters.stream()
                .filter(f -> "Price".equals(f.getShortName()) && f.isRange())
                .findFirst()
                .map(f -> {
                    Long from = bound(f.getValue());
                    Long to = bound(f.getToValue());
                    return from == null && to == null ? null
                            : new long[]{from == null ? 0 : from + 1, to == null ? CompassConstants.OPEN_MAX_PRICE : to};
                });
    }

    /** Null, blank and "0" are "no bound". */
    private static Long bound(String value) {
        if (value == null || value.isBlank() || "0".equals(value.trim())) {
            return null;
        }
        return Long.parseLong(value.trim());
    }

    static boolean isBuy(List<FilterValue> filters) {
        return value(filters, CompassConstants.OPERATIONS).map(CompassConstants.OP_BUY::equals).orElse(false);
    }

    private static Optional<String> value(List<FilterValue> filters, SplitFilter target) {
        if (filters == null) {
            return Optional.empty();
        }
        return filters.stream()
                .filter(f -> f.getFilter().getShortName().equals(target.getShortName()))
                .map(FilterValue::getValue)
                .findFirst();
    }
}
