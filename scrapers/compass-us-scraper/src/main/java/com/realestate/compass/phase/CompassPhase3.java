package com.realestate.compass.phase;

import com.fasterxml.jackson.databind.JsonNode;
import com.realestate.compass.CompassConstants;
import com.realestate.compass.CompassDelisting;
import com.realestate.dialect.RealEstateParser;
import com.realestate.dialect.RealEstateSettings;
import com.realestate.dialect.model.Basic;
import com.realestate.dialect.model.Basic.OperationEnum;
import com.realestate.dialect.model.Basic.SubTypeEnum;
import com.realestate.dialect.model.Basic.TypeEnum;
import com.realestate.dialect.model.Building;
import com.realestate.dialect.model.Building.BuildingFacilitiesEnum;
import com.realestate.dialect.model.ContactExternal;
import com.realestate.dialect.model.ContactExternal.UserTypeEnum;
import com.realestate.dialect.model.Display;
import com.realestate.dialect.model.Furnish;
import com.realestate.dialect.model.Interior;
import com.realestate.dialect.model.Property;
import com.realestate.dialect.model.Property.FloorNumberEnum;
import com.realestate.dialect.model.RealEstateListing;
import com.realestate.dialect.model.Transaction;
import com.realestate.dialect.model.Transaction.AvailableChoiceEnum;
import com.realestate.dialect.model.Transaction.PoliciesEnum;
import com.realestate.dialect.model.Transaction.SecurityDepositEnum;
import com.realestate.dialect.parsing.language.ParserLanguage;
import com.realestate.dialect.parsing.validation.AnomalyBounds;
import com.scraper.commons.core.domain.AjaxCapture;
import com.scraper.commons.core.domain.WorkResult;
import com.scraper.commons.core.phase.ScraperBasicDetails;
import com.scraper.flavor.cms.config.ScraperConfig;
import com.scraper.flavor.cms.db.ScraperDatabaseService;
import com.scraper.flavor.cms.domain.ListingIdUrl;
import com.scraper.flavor.cms.model.Location;
import com.scraper.flavor.cms.model.Location.PrecisionLevelEnum;
import com.scraper.flavor.cms.model.ScrapingDetails;
import com.scraper.flavor.cms.model.ScrapingDetails.ScrapingActionStatusEnum;
import com.scraper.flavor.cms.model._ListingDetails.AnnounceStatusEnum;
import com.realestate.dialect.model.RealEstateListing.AnnounceTypeEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Detail parser. The detail page ({@code /homedetails/<slug>/<id>_lid/}) carries the whole listing in
 * {@code window.__INITIAL_DATA__}: operation ({@code listingType}), status, the site's normalized property
 * type ({@code detailedInfo.propertyType.masterType}), price and HOA charges, exact address and coordinates,
 * key figures ({@code size}), amenities, the MLS's own fields, the listing agent's phone and email
 * ({@code fullContacts}), the MLS number, the dates, the full description and the gallery. Nothing is
 * loaded later, so there are no AJAX captures.
 *
 * <p>Stored as {@code ignored} (a successful fetch, not a failure): an out-of-scope type (land, "Other",
 * mixed use, non-residential, commercial) and an empty record (no type, no price, no coordinates, such as
 * a "Released" shell). The row stays in the warehouse, so the next delta does not fetch it again. A later
 * change of the search-card price fetches it once more.
 *
 * <p>Rejected (not stored, back next run, counted as failed): an unknown operation or property type, a page
 * with no listing JSON, a listing without coordinates and (the contact rule) a listing with neither phone
 * nor email. Stored with a {@code [PARSING_PENDING]} note: an unknown amenity (kept in {@code othrAmens}),
 * style, view, heating, material, roof, build status, furnished wording or floor wording.
 */
@Component
public class CompassPhase3 extends RealEstateParser {

    private static final Logger log = LoggerFactory.getLogger(CompassPhase3.class);

    /** {@code listingType}: 2 = for sale, 0 = for rent (also {@code rawLolSearchQuery.listingTypes}). */
    static final int LISTING_TYPE_SALE = 2;
    static final int LISTING_TYPE_RENTAL = 0;

    /** The US with Alaska and Hawaii: a generous box, only to catch garbage, zeros and swaps. */
    private static final double LAT_MIN = 18.0, LAT_MAX = 72.0, LON_MIN = -180.0, LON_MAX = -64.0;

    private static final double SQFT_TO_SQM = 0.09290304;
    private static final String UNDISCLOSED = "undisclosed address";

    /**
     * {@code localizedStatus} values of a listing that is no longer available. Seen: "Sold" (status 10, and
     * 5 on a rented listing), "Pending" (8). Active (0) and "Coming Soon" (14) are live.
     */
    private static final Set<String> DELISTED_STATUSES = Set.of("sold", "pending", "rented", "leased", "withdrawn",
            "expired", "off market", "temporarily off market", "cancelled", "canceled", "closed", "contingent",
            "under contract", "active under contract", "contract signed", "in contract");
    private static final Set<String> LIVE_STATUSES = Set.of("active", "coming soon", "new", "price change",
            "back on market");

    private static final long CARD_PRICE_CACHE_MS = 60_000L;

    private final ScraperConfig scraperConfig;
    private final RealEstateSettings realEstateSettings;
    private final ScraperBasicDetails scraperDetails;
    private final ScraperDatabaseService database;

    /** Test double for the search-card price. Production reads {@code temp_listing_ids.crawl_price}. */
    private Map<String, String> cardPriceOverride;
    private volatile Map<String, String> cardPrices = Map.of();
    private volatile long cardPricesLoadedAt;

    @Autowired
    public CompassPhase3(ScraperConfig scraperConfig, RealEstateSettings realEstateSettings,
                         ScraperBasicDetails scraperDetails, ScraperDatabaseService database) {
        this.scraperConfig = scraperConfig;
        this.realEstateSettings = realEstateSettings;
        this.scraperDetails = scraperDetails;
        this.database = database;
    }

    /** Unit tests construct the parser without the warehouse. */
    public CompassPhase3(ScraperConfig scraperConfig, RealEstateSettings realEstateSettings,
                         ScraperBasicDetails scraperDetails) {
        this(scraperConfig, realEstateSettings, scraperDetails, null);
    }

    /** Tests supply the search-card price the detail page itself does not have. */
    void useCardPrices(Map<String, String> prices) {
        this.cardPriceOverride = prices;
    }

    /** Descriptions are American English. */
    @Override
    public ParserLanguage getLanguage() {
        return ParserLanguage.ENGLISH;
    }

    /** Prices are already USD, so the USD-sized default bounds apply unchanged. */
    @Override
    public AnomalyBounds getAnomalyBounds() {
        return realEstateSettings != null ? realEstateSettings.getAnomalyBounds() : new AnomalyBounds();
    }

    /** USD per 1 unit of the site currency. Compass is already USD, so the stored rate stays 1.0. */
    @Override
    protected double getExchangeRate() {
        return scraperConfig != null ? scraperConfig.getExchangeRate() : 1.0;
    }

    /** Everything is in the first document: no lazy request to capture. */
    @Override
    public List<AjaxCapture> getPhase3AjaxCaptures(String pageUrl) {
        return List.of();
    }

    /**
     * Removed: HTTP 404 / 410 (an unknown id answers 404 "404 Error - Compass"), the site's 404 page
     * served with another status, a redirect that left the requested listing (still on compass.com, not a
     * challenge), and a listing whose status is sold, pending, rented... (the page stays online after the
     * sale). A page without any listing state that is none of these (a block, an error) is not a delisting.
     */
    @Override
    public boolean wasDelisted(String html, int httpStatus, String pageUrl, String requestedUrl) {
        if (super.wasDelisted(html, httpStatus, pageUrl, requestedUrl)) {
            return true;
        }
        if (html != null && html.toLowerCase(Locale.ROOT).contains(CompassDelisting.NOT_FOUND_TITLE)) {
            return true;
        }
        if (CompassDelisting.leftTheListing(pageUrl, requestedUrl)) {
            return true;
        }
        JsonNode listing = CompassPage.listing(html);
        return listing != null && isDelistedStatus(CompassPage.text(listing, "localizedStatus"));
    }

    /** A status that is neither live nor delisted is stored, with a note (the page was served as a listing). */
    private static void noteUnknownStatus(String status, CompassPending pending) {
        if (status != null && !LIVE_STATUSES.contains(CompassFeatures.fold(status)) && !isDelistedStatus(status)) {
            pending.note("unknown listing status '" + status + "'");
        }
    }

    static boolean isDelistedStatus(String status) {
        return status != null && DELISTED_STATUSES.contains(CompassFeatures.fold(status));
    }

    @Override
    public boolean enableSplitGrouping() {
        return false;
    }

    /**
     * {@link #read}, then either store an out-of-scope page as ignored or apply the mandatory-field gate
     * (operation, type, subtype, coordinates, contact). Null only when the page held no listing, or an
     * in-scope listing is missing a required field: that null is what Phase 3 counts as a failure.
     */
    @Override
    public RealEstateListing parseListingDetails(WorkResult result) {
        String url = result.getWork() != null ? result.getWork().getUrl() : null;
        String id = listingId(result, CompassPage.idOfDetailUrl(url));
        CompassPending pending = new CompassPending(id != null ? id : url);
        RealEstateListing listing = read(result, pending);
        if (listing == null) {
            return null;
        }
        if (!pending.failed() && shouldStoreIgnored(listing, pending)) {
            List<String> reasons = new ArrayList<>(pending.ignored());
            if (pending.missingType() != null) {
                reasons.add(pending.missingType());
            }
            useCardPriceWhenThePageHasNone(listing);
            storeIgnored(listing, reasons, url);
            return listing;
        }
        List<String> gaps = mandatoryGaps(listing);
        if (!gaps.isEmpty() || pending.failed() || pending.missingType() != null) {
            List<String> all = new ArrayList<>(gaps);
            all.addAll(pending.reasons());
            if (pending.missingType() != null) {
                all.add(pending.missingType());
            }
            log.warn("[PARSING_PENDING] Listing rejected, not stored (it comes back next run): {} missing/unresolved {} - {}",
                    listing.getListingId(), all, url);
            return null;
        }
        return listing;
    }

    /**
     * Out of scope (land, other, mixed use, non-residential, commercial), or a shell with no type, no
     * price and no coordinates. A page that has a price or a point but no type is still a failure: the
     * type may be a parse miss on a real house.
     */
    private static boolean shouldStoreIgnored(RealEstateListing listing, CompassPending pending) {
        boolean outOfScope = pending.ignored().stream().anyMatch(reason -> reason.contains("(out of scope)"));
        boolean emptyRecord = pending.missingType() != null
                && listing.getBasic().getPrice() == null
                && (listing.getLocation() == null || listing.getLocation().getGeopoint() == null);
        return outOfScope || emptyRecord;
    }

    private static void storeIgnored(RealEstateListing listing, List<String> reasons, String url) {
        listing.setStatus(AnnounceStatusEnum.IGNORED);
        ScrapingDetails scraping = listing.getScrapingDetails();
        if (scraping != null) {
            scraping.setActionStatus(ScrapingActionStatusEnum.ACTION_IGNORED);
            for (String reason : reasons) {
                scraping.addTag(reason);
            }
        }
        log.info("[PARSING_IGNORED] Stored as ignored, not a failure: {} {} - {}",
                listing.getListingId(), reasons, url);
    }

    /** The search card's price, so an empty page still matches delta until that card price changes. */
    private void useCardPriceWhenThePageHasNone(RealEstateListing listing) {
        if (listing.getBasic().getPrice() != null) {
            return;
        }
        String raw = cardPrice(listing.getListingId());
        if (raw == null || raw.isBlank()) {
            return;
        }
        try {
            double amount = Double.parseDouble(raw.trim());
            if (amount > 0) {
                listing.getBasic().setPrice((double) Math.round(amount));
            }
        } catch (NumberFormatException e) {
            log.debug("Search-card price {} is not a number for {}", raw, listing.getListingId());
        }
    }

    private String cardPrice(String listingId) {
        if (cardPriceOverride != null) {
            return cardPriceOverride.get(listingId);
        }
        if (database == null || scraperDetails == null || listingId == null) {
            return null;
        }
        Map<String, String> prices = cardPrices;
        long now = System.currentTimeMillis();
        if (now - cardPricesLoadedAt > CARD_PRICE_CACHE_MS || !prices.containsKey(listingId)) {
            synchronized (this) {
                prices = cardPrices;
                now = System.currentTimeMillis();
                if (now - cardPricesLoadedAt > CARD_PRICE_CACHE_MS || !prices.containsKey(listingId)) {
                    Map<String, String> loaded = new HashMap<>();
                    for (ListingIdUrl row : database.getTempListingIds(scraperDetails.getSiteAlias())) {
                        loaded.put(row.getListingId(), row.getCrawlPrice());
                    }
                    cardPrices = loaded;
                    cardPricesLoadedAt = now;
                    prices = loaded;
                }
            }
        }
        return prices.get(listingId);
    }

    /**
     * Everything the page gives, before the mandatory-field gate. Null only when the page holds no listing.
     * Package-private: the tests check the fields of rejected variants here.
     */
    RealEstateListing read(WorkResult result, CompassPending pending) {
        String url = result.getWork() != null ? result.getWork().getUrl() : null;
        JsonNode data = CompassPage.listing(result.getContent());
        String externalId = data == null ? null : CompassPage.text(data, "listingIdSHA");
        if (externalId == null) {
            log.error("[PARSING_SPECIFIC] No listing state (window.__INITIAL_DATA__) in the page (status {}): {}",
                    result.getHttpStatusCode(), url);
            return null;
        }
        String listingId = listingId(result, externalId);

        RealEstateListing listing = new RealEstateListing(listingId);
        listing.setAnnType(AnnounceTypeEnum.EXTERNAL);
        ScrapingDetails scraping = new ScrapingDetails();
        scraping.setSiteId(scraperDetails.getSiteAlias());
        scraping.setExternalId(externalId);
        String finalUrl = result.getFinalUrl();
        scraping.setExtListingUrl(CompassPage.idOfDetailUrl(finalUrl) != null ? finalUrl
                : url != null ? url : CompassPage.absolute(CompassPage.text(data, "navigationPageLink")));
        listing.setScrapingDetails(scraping);

        Basic basic = new Basic();
        basic.setCurrency(scraperDetails.getCurrency());
        listing.setBasic(basic);
        listing.setProperty(new Property());
        listing.setBuilding(new Building());
        listing.setInterior(new Interior());
        listing.setFurnish(new Furnish());
        listing.setTransaction(new Transaction());
        listing.setDisplay(new Display());

        JsonNode info = data.path("detailedInfo");
        Map<String, List<String>> mls = CompassFeatures.mlsFields(info);
        Map<String, String> keyDetails = CompassFeatures.keyValues(info.path("keyDetails"));

        applyOperation(basic, data, pending);
        noteUnknownStatus(CompassPage.text(data, "localizedStatus"), pending);
        applyType(basic, info, pending);
        applyPrice(listing, data);
        applyLocation(listing, data, pending);
        applyFigures(listing, data, mls, pending);
        CompassFeatures.applyAmenities(listing, info, basic.getPropertySubType(), pending);
        applyBuilding(listing, data, info, mls, keyDetails, pending);
        applyComfort(listing, info, mls, keyDetails, pending);
        applyRental(listing, data, mls, keyDetails);
        applyContact(listing, data);

        listing.setMedia(CompassMediaParser.parse(data, CompassFeatures.first(mls, "Virtual Tour URL Unbranded",
                "Virtual Tour URL Branded"), listingId));
        listing.setDescription(description(data));
        listing.setCreated(CompassPage.instant(data.path("date"), "listed"));
        listing.setUpdated(CompassPage.instant(data.path("date"), "updated"));
        return listing;
    }

    private String listingId(WorkResult result, String externalId) {
        Object id = result.getWork() != null ? result.getWork().getProperty("listingId") : null;
        if (id != null) {
            return id.toString();
        }
        return externalId != null ? scraperDetails.getSiteAlias() + externalId : null;
    }

    /** Operation, type, subtype, coordinates and a contact are always required. */
    private static List<String> mandatoryGaps(RealEstateListing listing) {
        List<String> gaps = new ArrayList<>();
        Basic basic = listing.getBasic();
        if (basic.getOperation() == null) gaps.add("operation");
        if (basic.getPropertyType() == null) gaps.add("type");
        if (basic.getPropertySubType() == null) gaps.add("subtype");
        if (listing.getLocation() == null || listing.getLocation().getGeopoint() == null) gaps.add("coordinates");
        ContactExternal contact = listing.getContactExternal();
        boolean phone = contact != null && contact.getExtPhone() != null && !contact.getExtPhone().isBlank();
        boolean email = contact != null && contact.getExtEmail() != null && !contact.getExtEmail().isBlank();
        if (!phone && !email) gaps.add("contact (neither phone nor email in the listing)");
        return gaps;
    }

    // ==========================================================================================
    // Operation, type, price
    // ==========================================================================================

    /** {@code listingType}: 2 for sale, 0 for rent. Anything else is unknown. */
    private static void applyOperation(Basic basic, JsonNode data, CompassPending pending) {
        Integer type = CompassPage.integer(data, "listingType");
        if (type == null) {
            pending.reject("no listingType");
        } else if (type == LISTING_TYPE_SALE) {
            basic.setOperation(OperationEnum.BUY);
        } else if (type == LISTING_TYPE_RENTAL) {
            basic.setOperation(OperationEnum.RENT);
        } else {
            pending.reject("listingType " + type);
        }
    }

    /**
     * {@code detailedInfo.propertyType.masterType.GLOBAL}: the site's own type, the same for every MLS. A
     * rental starts with "Rental" ({@code ["Rental", "Single Family"]}). The MLS subtype ({@code LOCAL_2})
     * separates one side of a duplex from the whole building.
     * <pre>
     * Single Family, Mobile/Manufactured        → detached house
     * Condo, Condop, Co-op, Apartment           → apartment
     * Townhouse                                 → attached house
     * Multi Family / Duplex, LOCAL_2 "Half Duplex", or any rental → attached house (one unit)
     * Multi Family / Duplex, sold whole (Duplex, Triplex, Fourplex...) → whole building
     * stored as ignored: Land, Other, Mixed Use, Non-Residential, Commercial
     * </pre>
     */
    private static void applyType(Basic basic, JsonNode info, CompassPending pending) {
        JsonNode masterType = info.path("propertyType").path("masterType");
        List<String> global = new ArrayList<>(CompassPage.texts(masterType, "GLOBAL"));
        boolean rental = global.removeIf(t -> "rental".equals(CompassFeatures.fold(t)));
        List<String> local = CompassPage.texts(masterType, "LOCAL_2");
        boolean halfDuplex = local.stream().anyMatch(t -> CompassFeatures.fold(t).contains("half duplex"));
        if (global.isEmpty()) {
            pending.missingType("no property type (masterType " + masterType + ")");
            return;
        }
        String main = global.get(0);
        SubTypeEnum subType = switch (CompassFeatures.fold(main)) {
            case "single family", "mobile/manufactured" -> SubTypeEnum.RES_DETACHEDHOUSE_VILLA;
            case "condo", "condop", "co-op", "apartment" -> SubTypeEnum.RES_APARTMENT;
            case "townhouse" -> SubTypeEnum.RES_ATTACH_SEMIHOUSE;
            case "multi family", "duplex" -> rental || halfDuplex ? SubTypeEnum.RES_ATTACH_SEMIHOUSE : SubTypeEnum.RES_BUILDINGCASTLE;
            case "land", "other", "mixed use", "non-residential", "commercial" -> {
                pending.ignore("type '" + main + "' (out of scope)");
                yield null;
            }
            default -> {
                pending.reject("unknown property type " + global + " / " + local);
                yield null;
            }
        };
        if (subType == null) {
            return;
        }
        basic.setPropertySubType(subType);
        basic.setPropertyType(subType.isCommercial() ? TypeEnum.COMMERCIAL : TypeEnum.RESIDENTIAL);
    }

    /**
     * {@code price.lastKnown}: the current asking price in USD (the page's "$259,000" after a price change;
     * {@code price.listed} keeps the first one, 265 000, and has no field in our model). Rentals: the
     * monthly rent. HOA dues: {@code price.monthlySalesCharges} (the site's monthly figure for the
     * association charges, taxes excluded), stored in USD as the community charges; an amount above 1% of
     * the price per month is an MLS typo ("$132,000 / year" on a 235 000 USD half duplex) and is dropped.
     */
    private static void applyPrice(RealEstateListing listing, JsonNode data) {
        JsonNode price = data.path("price");
        Double amount = CompassPage.decimal(price, "lastKnown");
        if (amount == null || amount <= 0) {
            amount = CompassPage.decimal(price, "listed");
        }
        if (amount == null || amount <= 0) {
            log.warn("[PARSING_SPECIFIC] No price on listing {} (price {})", listing.getListingId(), price);
            return;
        }
        listing.getBasic().setPrice((double) Math.round(amount));
        Double hoa = CompassPage.decimal(price, "monthlySalesCharges");
        if (hoa != null && hoa > 0 && listing.getBasic().isBuy()) {
            if (hoa <= amount * 0.01) {
                listing.getTransaction().setCommCharges(Math.round(hoa * 100) / 100.0);
            } else {
                log.debug("HOA {} a month dropped on listing {}: above 1% of the price {}", hoa, listing.getListingId(), amount);
            }
        }
    }

    // ==========================================================================================
    // Location
    // ==========================================================================================

    /**
     * Country "United States"; province = the state's full name ("Oklahoma", from the code
     * {@code location.state} "OK", see {@link CompassStates}); city =
     * {@code location.city} ("Oklahoma City", "Midwest City"); postcode = {@code zipCode}; address =
     * {@code prettyAddress} ("6325 North Villa Avenue, Unit 136").
     *
     * <p>Precision (32 Oklahoma City details): street number and street on 31, an "Undisclosed Address"
     * (the seller hid it on the MLS; the JSON still has the number, which is not stored) on 1. Rule: number
     * + street → EXACT; street only → STREET + {@code hideStNr}; undisclosed → POSTCODE + {@code hideStNr},
     * no address. The site is nearly always exact, so only EXACT and STREET are precise. Coordinates
     * ({@code latitude}/{@code longitude}) on 32 / 32, including the undisclosed one: mandatory.
     */
    private static void applyLocation(RealEstateListing listing, JsonNode data, CompassPending pending) {
        JsonNode node = data.path("location");
        Location location = new Location();
        location.setCountry("United States");
        location.setProvince(CompassStates.fullName(CompassPage.text(node, "state"), stateSeoId(node), pending));
        location.setCity(CompassPage.text(node, "city"));
        location.setPostcode(CompassPage.text(node, "zipCode"));
        String address = CompassPage.text(node, "prettyAddress");
        String street = CompassPage.text(node, "street");
        String number = CompassPage.text(node, "streetNumber");
        if (address == null || UNDISCLOSED.equals(CompassFeatures.fold(address))) {
            location.setHideStNr(true);
            location.setPrecisionLvl(location.getPostcode() != null ? PrecisionLevelEnum.POSTCODE_PRECISE : PrecisionLevelEnum.CITY_PRECISE);
            location.setIsPrecise(false);
        } else if (street != null && number != null && number.matches("\\d+[A-Za-z]?(-\\d+)?") && !"0".equals(number)) {
            location.setAddress(address);
            location.setHideStNr(false);
            location.setPrecisionLvl(PrecisionLevelEnum.EXACT_PRECISE);
            location.setIsPrecise(true);
        } else {
            location.setAddress(address);
            location.setHideStNr(true);
            location.setPrecisionLvl(PrecisionLevelEnum.STREET_PRECISE);
            location.setIsPrecise(true);
        }
        Double latitude = CompassPage.decimal(node, "latitude");
        Double longitude = CompassPage.decimal(node, "longitude");
        if (latitude == null || longitude == null) {
            log.error("[PARSING_SPECIFIC] No coordinates on listing {}", listing.getListingId());
        } else if (latitude < LAT_MIN || latitude > LAT_MAX || longitude < LON_MIN || longitude > LON_MAX) {
            log.warn("[PARSING_PENDING] Coordinates outside the US dropped ({}, {}) on listing {}", latitude, longitude,
                    listing.getListingId());
        } else {
            location.setCoordinates(latitude, longitude);
        }
        listing.setLocation(location);
    }

    /** The seoId of the state location entity ({@code locationEntities[type 5]}: "oklahoma"), or null. */
    static String stateSeoId(JsonNode location) {
        for (JsonNode entity : location.path("locationEntities")) {
            if (entity.path("type").asInt(-1) == 5) {
                return CompassPage.text(entity, "seoId");
            }
        }
        return null;
    }

    // ==========================================================================================
    // Key figures, building, comfort
    // ==========================================================================================

    /**
     * {@code size}: bedrooms (0 = studio), full bathrooms (a half bath is a toilet; total bathrooms when
     * the full count is missing), total rooms (0 = not given), living area in sqft (→ m²), stories of a
     * house (property levels). The unit's floor is {@code location.floor} (condos, apartments).
     */
    private static void applyFigures(RealEstateListing listing, JsonNode data, Map<String, List<String>> mls,
                                     CompassPending pending) {
        JsonNode size = data.path("size");
        Property property = listing.getProperty();
        property.setBedrooms(CompassPage.integer(size, "bedrooms"));
        Integer full = CompassPage.integer(size, "fullBathrooms");
        property.setBathrooms(full != null ? full : CompassPage.integer(size, "totalBathrooms"));
        Integer rooms = CompassPage.integer(size, "totalRooms");
        if (rooms != null && rooms > 0) {
            property.setRoomsTotal(rooms);
        }
        Double sqft = CompassPage.decimal(size, "squareFeet");
        if (sqft != null && sqft > 0) {
            property.setSurface((int) Math.round(sqft * SQFT_TO_SQM));
        }
        SubTypeEnum subType = listing.getBasic().getPropertySubType();
        Integer stories = CompassPage.integer(size, "stories");
        if (stories != null && stories > 0 && subType != null && subType.isHouseType()) {
            property.setPropertyLevels(stories);
        }
        String floor = CompassPage.text(data.path("location"), "floor");
        if (floor != null && (subType == null || subType.isFloorRelated())) {
            applyFloor(property, floor, pending);
        }
    }

    /** "1", "12" → the floor number; "PH" → penthouse; "G", "Ground", "L" → ground floor; "B" → basement. */
    static void applyFloor(Property property, String floor, CompassPending pending) {
        String key = CompassFeatures.fold(floor);
        if (key.matches("\\d{1,3}")) {
            property.setFloorNr(Integer.parseInt(key));
            return;
        }
        switch (key) {
            case "ph", "penthouse" -> property.setFloorNrAmenityIfNotAlreadySet(FloorNumberEnum.FLOORNR_PENTHOUSE);
            case "g", "ground", "l", "lobby" -> {
                property.setFloorNr(0);
                property.setFloorNrAmenityIfNotAlreadySet(FloorNumberEnum.FLOORNR_GROUND);
            }
            case "b", "basement", "lower level" -> property.setFloorNrAmenityIfNotAlreadySet(FloorNumberEnum.FLOORNR_BASEMENT);
            default -> pending.note("unmapped floor '" + floor + "'");
        }
    }

    /**
     * Year built ({@code buildingInfo.buildingYearOpened}, else the "Year Built" key detail; stored as the
     * year, the model's convention), building floors ({@code buildingInfo.buildingFloors} / "Stories"), lot
     * size of houses and whole buildings (sqft → m²; condos carry a meaningless 0-1 sqft lot), parking
     * spaces, material, roof and build status (MLS fields).
     */
    private static void applyBuilding(RealEstateListing listing, JsonNode data, JsonNode info,
                                      Map<String, List<String>> mls, Map<String, String> keyDetails,
                                      CompassPending pending) {
        Building building = listing.getBuilding();
        JsonNode buildingInfo = data.path("buildingInfo");
        Integer year = CompassPage.integer(buildingInfo, "buildingYearOpened");
        if (year == null) {
            Double fromKey = CompassPage.number(keyDetails.get("Year Built"));
            year = fromKey == null ? null : fromKey.intValue();
        }
        int nextYear = Instant.now().atZone(java.time.ZoneOffset.UTC).getYear() + 2;
        if (year != null && year >= 1700 && year <= nextYear) {
            building.setBuildingAge(year);
        }
        Integer floors = CompassPage.integer(buildingInfo, "buildingFloors");
        if (floors == null) {
            Double fromKey = CompassPage.number(CompassFeatures.keyValues(buildingInfo.path("buildingKeyDetails")).get("Stories"));
            floors = fromKey == null ? null : fromKey.intValue();
        }
        if (floors != null && floors > 0 && floors < 200) {
            building.setHeight(floors);
        }
        SubTypeEnum subType = listing.getBasic().getPropertySubType();
        Double lot = CompassPage.decimal(data.path("size"), "lotSizeInSquareFeet");
        if (lot != null && lot >= 100 && subType != null && (subType.isHouseType() || subType == SubTypeEnum.RES_BUILDINGCASTLE)) {
            building.setLandSz((int) Math.round(lot * SQFT_TO_SQM));
            building.setLandSzM("m2");
        }
        Integer parking = CompassPage.integer(info, "totalParkingSpaces");
        if (parking == null || parking <= 0) {
            parking = CompassPage.integer(info, "garageSpaces");
        }
        if (parking != null && parking > 0) {
            building.setParkingCount(parking);
            building.addBuildingFacility(BuildingFacilitiesEnum.PARKING);
        }
        CompassFeatures.applyMaterial(building, mls.get("Construction Materials"), pending);
        CompassFeatures.applyRoof(building, mls.get("Roof"), pending);
        CompassFeatures.applyBuildStatus(listing.getProperty(), CompassFeatures.first(mls, "Property Build Status"), pending);
    }

    /** Heating and cooling (MLS fields), furnished (key detail or {@code detailedInfo.furnished}). */
    private static void applyComfort(RealEstateListing listing, JsonNode info, Map<String, List<String>> mls,
                                     Map<String, String> keyDetails, CompassPending pending) {
        Furnish furnish = listing.getFurnish();
        CompassFeatures.applyHeating(furnish, mls.get("Heating"), pending);
        CompassFeatures.applyCooling(furnish, mls.get("Cooling"));
        String furnished = keyDetails.getOrDefault("Furnished", CompassPage.text(info, "furnished"));
        if (furnished != null) {
            CompassFeatures.applyFurnished(furnish, furnished, pending);
        }
    }

    /**
     * Rentals: availability ({@code date.available}), pets ("Pet Policy" key detail "Allowed" / "Not
     * Allowed", MLS "Pets Allowed" Yes/No), the security deposit amount (MLS "Security Deposit" / "Security
     * Deposit Paid", USD, not converted). The lease length ("Lease Length: Yearly Renewal / Negotiable")
     * has no model field.
     */
    private static void applyRental(RealEstateListing listing, JsonNode data, Map<String, List<String>> mls,
                                    Map<String, String> keyDetails) {
        Transaction transaction = listing.getTransaction();
        String pets = keyDetails.get("Pet Policy");
        String petsAllowed = CompassFeatures.first(mls, "Pets Allowed");
        if ((pets != null && CompassFeatures.fold(pets).contains("allowed") && !CompassFeatures.fold(pets).startsWith("not"))
                || (petsAllowed != null && CompassFeatures.fold(petsAllowed).startsWith("yes"))) {
            transaction.addPolicy(PoliciesEnum.PETS_ALLOWED);
        }
        if (!listing.getBasic().isRent()) {
            return;
        }
        Instant available = CompassPage.instant(data.path("date"), "available");
        if (available != null) {
            transaction.setAvailableC(AvailableChoiceEnum.FROM);
            transaction.setAvailability(Date.from(available));
        }
        Double deposit = CompassPage.number(CompassFeatures.first(mls, "Security Deposit", "Security Deposit Paid"));
        if (deposit != null && deposit > 0) {
            transaction.setSecurityDeposit(SecurityDepositEnum.SPECIFIC_AMOUNT);
            transaction.setSecurityDepositValue((int) Math.round(deposit));
        }
    }

    // ==========================================================================================
    // Advertiser and contact
    // ==========================================================================================

    /**
     * {@code fullContacts}: the listing side's agents, each with company, name, phone and email (32 / 32
     * Oklahoma City details had both). The "Listing Agent" comes first, then the co-listing agents; the
     * buyer's side ("Selling Agent", "Buyer Agent") is never used. Phone and email come from the first
     * listing-side contact that has them.
     *
     * <p>Advertiser type: For-sale-by-owner listings (source {@code national_fizber}, company "For sale by
     * owner, please contact") are PRIVATE, reached through the relay {@code fsboinquiries@compass.com} only.
     * Everything else comes from an MLS or Compass's own agents: AGENCY, with the brokerage as agency name.
     * extRefId: the MLS number ({@code externalId}, the page's "MLS #"); Compass's own listings have none.
     */
    private static void applyContact(RealEstateListing listing, JsonNode data) {
        ContactExternal contact = new ContactExternal();
        List<JsonNode> listingSide = new ArrayList<>();
        for (JsonNode person : data.path("fullContacts")) {
            String role = CompassFeatures.fold(CompassPage.text(person, "contactType"));
            if (role.contains("selling") || role.contains("buyer")) {
                continue;
            }
            if (role.equals("listing agent")) {
                listingSide.add(0, person);
            } else {
                listingSide.add(person);
            }
        }
        for (JsonNode person : listingSide) {
            if (contact.getExtPhone() == null) {
                contact.setExtPhone(phone(CompassPage.text(person, "phone")));
            }
            if (contact.getExtEmail() == null) {
                contact.setExtEmail(email(CompassPage.text(person, "email")));
            }
        }
        JsonNode main = listingSide.isEmpty() ? null : listingSide.get(0);
        String company = main == null ? null : CompassPage.text(main, "company");
        String source = CompassPage.text(data.path("databaseSource"), "externalSourceName");
        boolean fsbo = (source != null && source.contains("fizber"))
                || (company != null && CompassFeatures.fold(company).startsWith("for sale by owner"));
        if (fsbo) {
            contact.setUsrType(UserTypeEnum.PRIVATE);
        } else if (main != null) {
            contact.setUsrType(UserTypeEnum.AGENCY);
            contact.setAgencyName(company != null ? company : courtesyOf(data));
            contact.setContactName(CompassPage.text(main, "contactName"));
        }
        contact.setExtRefId(CompassPage.text(data, "externalId"));
        listing.setContactExternal(contact);
    }

    /** "Listing Courtesy of Coldwell Banker Select" → "Coldwell Banker Select". */
    private static String courtesyOf(JsonNode data) {
        String text = CompassPage.text(data.path("dealInfo"), "courtesyOf");
        return text == null ? null : text.replaceFirst("(?i)^listing courtesy of\\s+", "");
    }

    /**
     * US numbers as {@code +1} and 10 digits ("(405) 637-6611", "5122948468", "1-405-637-6611"); any other
     * number with a "+" as given; otherwise the digits as published. Null for fewer than 7 digits.
     */
    static String phone(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() < 7) {
            return null;
        }
        if (digits.length() == 10) {
            return "+1" + digits;
        }
        if (digits.length() == 11 && digits.startsWith("1")) {
            return "+" + digits;
        }
        return raw.trim().startsWith("+") ? "+" + digits : digits;
    }

    static String email(String raw) {
        if (raw == null || !raw.contains("@")) {
            return null;
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    // ==========================================================================================
    // Description
    // ==========================================================================================

    /** {@code description}: the full remarks (the page shows them whole after "Read more"). */
    private static String description(JsonNode data) {
        JsonNode value = data.get("description");
        if (value == null || !value.isTextual()) {
            return null;
        }
        String text = value.asText("").replace("\r\n", "\n").trim();
        return text.isEmpty() ? null : text;
    }

    /** A detail URL ({@code /homedetails/<slug>/<id>_lid/}). */
    static String detailUrl(String slug, String rawId) {
        return CompassConstants.SITE_URL + CompassConstants.DETAIL_PATH + slug + "/" + rawId + "_lid/";
    }
}
