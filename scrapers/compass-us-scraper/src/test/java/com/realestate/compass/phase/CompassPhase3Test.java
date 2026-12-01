package com.realestate.compass.phase;

import com.realestate.dialect.model.Basic.OperationEnum;
import com.realestate.dialect.model.Basic.SubTypeEnum;
import com.realestate.dialect.model.Basic.TypeEnum;
import com.realestate.dialect.model.Building.BuildingFacilitiesEnum;
import com.realestate.dialect.model.Building.ConstructionMaterialEnum;
import com.realestate.dialect.model.Building.HouseStyleEnum;
import com.realestate.dialect.model.ContactExternal.UserTypeEnum;
import com.realestate.dialect.model.Furnish.BasicAppliancesEnum;
import com.realestate.dialect.model.Furnish.FurnishAmenitiesEnum;
import com.realestate.dialect.model.Furnish.FurnishingTypeEnum;
import com.realestate.dialect.model.Furnish.HeatingSystemEnum;
import com.realestate.dialect.model.Interior.KitchenTypeEnum;
import com.realestate.dialect.model.Property.PropertyAmenitiesEnum;
import com.realestate.dialect.model.Property.PropertyStatusEnum;
import com.realestate.dialect.model.RealEstateListing;
import com.realestate.dialect.model.Transaction.AvailableChoiceEnum;
import com.realestate.dialect.model.Transaction.PoliciesEnum;
import com.realestate.dialect.model.Transaction.SecurityDepositEnum;
import com.scraper.commons.core.domain.WorkResult;
import com.scraper.flavor.cms.model.Location.PrecisionLevelEnum;
import com.scraper.flavor.cms.model.ScrapingDetails.ScrapingActionStatusEnum;
import com.scraper.flavor.cms.model._ListingDetails.AnnounceStatusEnum;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompassPhase3Test {

    static final String HOUSE = "detail-buy-house-2237126537944742617.html";
    static final String CONDO = "detail-buy-condo-2238062985855731817.html";
    static final String UNDISCLOSED = "detail-buy-undisclosed-2215393069935964601.html";
    static final String HALF_DUPLEX = "detail-buy-half-duplex-2238079694058762329.html";
    static final String DUPLEX_BUILDING = "detail-buy-duplex-building-2225620095017562849.html";
    static final String TOWNHOUSE = "detail-buy-townhouse-2236617171499468609.html";
    static final String PRICE_REDUCED = "detail-buy-price-reduced-townhouse-2215389243220460521.html";
    static final String RENT_FURNISHED = "detail-rent-furnished-house-2237322905083294993.html";
    static final String RENT_APARTMENT = "detail-rent-apartment-2235015774550660697.html";
    static final String RENT_HOUSE = "detail-rent-house-2237278785887162361.html";
    static final String FSBO = "detail-buy-fsbo-austin-2115201084781209833.html";
    static final String COMING_SOON = "detail-buy-coming-soon-compass-austin-2184922358551059729.html";
    static final String LAND = "detail-buy-land-2217558820064601937.html";
    static final String OTHER = "detail-buy-other-2225706737002613129.html";
    static final String PENDING = "detail-pending-2236470987010386929.html";
    static final String SOLD = "detail-sold-2216127513639140169.html";
    static final String NOT_FOUND = "detail-unknown-404.html";

    private static final List<String> STORABLE = List.of(HOUSE, CONDO, UNDISCLOSED, HALF_DUPLEX, DUPLEX_BUILDING,
            TOWNHOUSE, PRICE_REDUCED, RENT_FURNISHED, RENT_APARTMENT, RENT_HOUSE, FSBO, COMING_SOON);

    private final CompassPhase3 phase3 = new CompassPhase3(null, null, new CompassScraperDetails());

    private RealEstateListing parse(String fixture) {
        return phase3.parseListingDetails(Fixtures.detail(fixture));
    }

    private RealEstateListing read(String fixture) {
        WorkResult result = Fixtures.detail(fixture);
        return phase3.read(result, new CompassPending("test"));
    }

    @Test
    void everyStorableVariantParsesWithItsMandatoryFields() {
        for (String fixture : STORABLE) {
            RealEstateListing listing = parse(fixture);
            assertNotNull(listing, fixture);
            assertNotNull(listing.getBasic().getOperation(), fixture);
            assertNotNull(listing.getBasic().getPropertySubType(), fixture);
            assertNotNull(listing.getBasic().getPrice(), fixture);
            assertEquals("USD", listing.getBasic().getCurrency(), fixture);
            assertNotNull(listing.getLocation().getGeopoint(), fixture);
            assertNotNull(listing.getMedia().getImagesArray(), fixture);
            assertTrue(listing.getContactExternal().getExtPhone() != null || listing.getContactExternal().getExtEmail() != null, fixture);
            assertEquals(listing.getListingId(), "compass-us" + listing.getScrapingDetails().getExternalId(), fixture);
        }
    }

    // ==================== Sale variants ====================

    @Test
    void houseForSale() {
        RealEstateListing listing = parse(HOUSE);

        assertEquals("compass-us2237126537944742617", listing.getListingId());
        assertEquals("2237126537944742617", listing.getScrapingDetails().getExternalId());
        assertTrue(listing.getScrapingDetails().getExtListingUrl().endsWith("/2237126537944742617_lid/"));
        assertEquals(OperationEnum.BUY, listing.getBasic().getOperation());
        assertEquals(TypeEnum.RESIDENTIAL, listing.getBasic().getPropertyType());
        assertEquals(SubTypeEnum.RES_DETACHEDHOUSE_VILLA, listing.getBasic().getPropertySubType());
        assertEquals(325000d, listing.getBasic().getPrice());
        assertNull(listing.getBasic().getOriginalPrice(), "set by postProcess only");
        assertEquals(33.33, listing.getTransaction().getCommCharges(), "HOA $400 / year, the site's monthly figure");

        assertEquals(3, listing.getProperty().getBedrooms());
        assertEquals(2, listing.getProperty().getBathrooms(), "full baths; the half bath is not counted");
        assertEquals(7, listing.getProperty().getRoomsTotal());
        assertEquals(190, listing.getProperty().getSurface(), "2 040 sqft");
        assertEquals(871, listing.getBuilding().getLandSz(), "9 378 sqft lot");
        assertEquals("m2", listing.getBuilding().getLandSzM());
        assertEquals(2009, listing.getBuilding().getBuildingAge());
        assertEquals(3, listing.getBuilding().getParkingCount());
        assertTrue(listing.getBuilding().getBuildingFacilities().contains(BuildingFacilitiesEnum.PARKING));
        assertEquals(ConstructionMaterialEnum.MIXED, listing.getBuilding().getConstMaterialEnum(), "Brick & Frame");
        assertNull(listing.getBuilding().getRoofEnum(), "Composition (asphalt shingles) has no value");
        assertNull(listing.getProperty().getPropertyStatusEnum(), "'Existing' says nothing about the condition");

        assertTrue(listing.getProperty().containsAmenity(PropertyAmenitiesEnum.FIREPLACE));
        assertTrue(listing.getProperty().containsAmenity(PropertyAmenitiesEnum.BALCONY_TERRACE), "Deck");
        assertTrue(listing.getFurnish().getFurnishAmenities().contains(FurnishAmenitiesEnum.AIR_CONDITIONER));
        assertTrue(listing.getFurnish().getFurnishAmenities().contains(FurnishAmenitiesEnum.INTERNET));
        assertTrue(listing.getFurnish().getBasicAppliances().containsAll(List.of(BasicAppliancesEnum.DISHWASHER,
                BasicAppliancesEnum.MICROWAVE, BasicAppliancesEnum.REFRIGERATOR, BasicAppliancesEnum.STOVE)));
        assertEquals(HeatingSystemEnum.GAS, listing.getFurnish().getHeatingSystemEnum(), "Central Gas");
        assertNull(listing.getProperty().getFloorTypeEnum(), "carpet and tile: no single floor type");
        assertTrue(listing.getProperty().getOthrAmens().containsAll(List.of("Pantry", "Walk-in Closet", "Spa")));
        assertFalse(listing.getProperty().getOthrAmens().contains("Traditional"), "a style, not an amenity");

        assertEquals("United States", listing.getLocation().getCountry());
        assertEquals("Oklahoma", listing.getLocation().getProvince(), "the page gives the code OK");
        assertEquals("Midwest City", listing.getLocation().getCity());
        assertEquals("73130", listing.getLocation().getPostcode());
        assertEquals("1412 Riverwind Drive", listing.getLocation().getAddress());
        assertEquals(PrecisionLevelEnum.EXACT_PRECISE, listing.getLocation().getPrecisionLvl());
        assertEquals(Boolean.FALSE, listing.getLocation().getHideStNr());
        assertEquals(Boolean.TRUE, listing.getLocation().getIsPrecise());
        assertEquals(35.4504739, listing.getLocation().getGeopoint().getLatitude(), 1e-7);
        assertEquals(-97.34041049999999, listing.getLocation().getGeopoint().getLongitude(), 1e-7);

        assertEquals("+14055505635", listing.getContactExternal().getExtPhone());
        assertEquals("gwyn.self@cbokc.com", listing.getContactExternal().getExtEmail());
        assertEquals(UserTypeEnum.AGENCY, listing.getContactExternal().getUsrType());
        assertEquals("Coldwell Banker Select", listing.getContactExternal().getAgencyName());
        assertEquals("Gwyn Self", listing.getContactExternal().getContactName());
        assertEquals("1255598", listing.getContactExternal().getExtRefId(), "the MLS number");

        assertEquals(Instant.ofEpochMilli(1794463200000L), listing.getCreated());
        assertEquals(Instant.ofEpochMilli(1794529348687L), listing.getUpdated());
        assertTrue(listing.getDescription().startsWith("Located on a cul-de-sac"));
        assertEquals(2, listing.getMedia().getImagesArray().size());
        assertEquals("https://my.matterport.com/show/?m=GXGbNAenogG&play=1", listing.getMedia().getVirtualTourUrl());
    }

    @Test
    void condoWithFloorHoaAndCommunityPool() {
        RealEstateListing listing = parse(CONDO);

        assertEquals(SubTypeEnum.RES_APARTMENT, listing.getBasic().getPropertySubType());
        assertEquals(299900d, listing.getBasic().getPrice());
        assertEquals(457d, listing.getTransaction().getCommCharges());
        assertEquals(1, listing.getProperty().getFloorNr());
        assertEquals(3, listing.getProperty().getBathrooms());
        assertEquals(191, listing.getProperty().getSurface());
        assertNull(listing.getBuilding().getLandSz(), "a condo's lot is not the unit's");
        assertEquals(1979, listing.getBuilding().getBuildingAge());
        assertTrue(listing.getBuilding().getBuildingFacilities().containsAll(List.of(
                BuildingFacilitiesEnum.POOL_SHARED, BuildingFacilitiesEnum.COMMUNAL_AREAS, BuildingFacilitiesEnum.PARKING)));
        assertTrue(listing.getFurnish().getBasicAppliances().containsAll(List.of(
                BasicAppliancesEnum.WASHING_MACHINE, BasicAppliancesEnum.DRYER)));
        assertEquals(HeatingSystemEnum.ELECTRIC, listing.getFurnish().getHeatingSystemEnum());
        assertEquals("6325 North Villa Avenue, Unit 136", listing.getLocation().getAddress());
        assertEquals("Oklahoma", listing.getLocation().getProvince(), "code OK, state location 'oklahoma'");
        assertEquals("+14056376611", listing.getContactExternal().getExtPhone());
        assertEquals("1257632", listing.getContactExternal().getExtRefId());
    }

    @Test
    void undisclosedAddressKeepsTheZipAndTheCoordinatesOnly() {
        RealEstateListing listing = parse(UNDISCLOSED);

        assertNull(listing.getLocation().getAddress(), "hidden by the seller; the JSON number is not stored");
        assertEquals(PrecisionLevelEnum.POSTCODE_PRECISE, listing.getLocation().getPrecisionLvl());
        assertEquals(Boolean.TRUE, listing.getLocation().getHideStNr());
        assertEquals(Boolean.FALSE, listing.getLocation().getIsPrecise());
        assertEquals("73120", listing.getLocation().getPostcode());
        assertNotNull(listing.getLocation().getGeopoint());
        assertEquals("bbills0916@yahoo.com", listing.getContactExternal().getExtEmail(), "lower-cased");
        assertEquals(HouseStyleEnum.A_FRAME, listing.getBuilding().getHouseStyleEnum());
        assertEquals(KitchenTypeEnum.OPEN_PLAN, listing.getInterior().getKitchenTypeEnum());
    }

    @Test
    void halfDuplexIsAnAttachedHouseAndATypoHoaIsDropped() {
        RealEstateListing listing = parse(HALF_DUPLEX);

        assertEquals(SubTypeEnum.RES_ATTACH_SEMIHOUSE, listing.getBasic().getPropertySubType());
        assertNull(listing.getTransaction().getCommCharges(), "$132,000 / year on a 235 000 USD home");
        assertTrue(listing.getBuilding().getBuildingFacilities().contains(BuildingFacilitiesEnum.SECURITY), "Gated Community");
    }

    @Test
    void wholeDuplexForSaleIsABuilding() {
        RealEstateListing listing = parse(DUPLEX_BUILDING);

        assertEquals(SubTypeEnum.RES_BUILDINGCASTLE, listing.getBasic().getPropertySubType());
        assertEquals(2, listing.getBuilding().getHeight());
        assertEquals(650, listing.getBuilding().getLandSz());
        assertEquals(PropertyStatusEnum.UNFINISHED, listing.getProperty().getPropertyStatusEnum(), "Under Construction");
        assertEquals(ConstructionMaterialEnum.WOOD, listing.getBuilding().getConstMaterialEnum(), "Frame");
        assertEquals(8, listing.getBuilding().getParkingCount());
        assertEquals(4, listing.getProperty().getBathrooms());
    }

    @Test
    void townhouseAndCurrentPriceAfterAReduction() {
        RealEstateListing townhouse = parse(TOWNHOUSE);
        assertEquals(SubTypeEnum.RES_ATTACH_SEMIHOUSE, townhouse.getBasic().getPropertySubType());
        assertEquals(85000d, townhouse.getBasic().getPrice());
        assertNull(townhouse.getBuilding().getParkingCount(), "0 spaces is no parking");

        RealEstateListing reduced = parse(PRICE_REDUCED);
        assertEquals(259000d, reduced.getBasic().getPrice(), "lastKnown, not the first list price 265 000");
    }

    // ==================== Rent variants ====================

    @Test
    void furnishedHouseForRentWithPets() {
        RealEstateListing listing = parse(RENT_FURNISHED);

        assertEquals(OperationEnum.RENT, listing.getBasic().getOperation());
        assertEquals(SubTypeEnum.RES_DETACHEDHOUSE_VILLA, listing.getBasic().getPropertySubType(), "Rental / Single Family");
        assertEquals(6495d, listing.getBasic().getPrice(), "monthly rent");
        assertEquals(FurnishingTypeEnum.FURNISHED, listing.getFurnish().getFurnishType());
        assertTrue(listing.getTransaction().getPolicies().contains(PoliciesEnum.PETS_ALLOWED));
        assertEquals(1907, listing.getBuilding().getBuildingAge());
        assertNull(listing.getBuilding().getConstMaterialEnum(), "EFIS");
    }

    @Test
    void apartmentForRentWithDepositAndAvailability() {
        RealEstateListing listing = parse(RENT_APARTMENT);

        assertEquals(SubTypeEnum.RES_APARTMENT, listing.getBasic().getPropertySubType());
        assertEquals(1795d, listing.getBasic().getPrice());
        assertEquals(SecurityDepositEnum.SPECIFIC_AMOUNT, listing.getTransaction().getSecurityDepositEnum());
        assertEquals(1795, listing.getTransaction().getSecurityDepositValue());
        assertEquals(AvailableChoiceEnum.FROM, listing.getTransaction().getAvailableC());
        assertNotNull(listing.getTransaction().getAvailable());
        assertTrue(listing.getTransaction().getPolicies() == null
                || !listing.getTransaction().getPolicies().contains(PoliciesEnum.PETS_ALLOWED), "Not Allowed");
        assertEquals(PropertyStatusEnum.NEW_BUILD, listing.getProperty().getPropertyStatusEnum(), "New Home");
        assertEquals(ConstructionMaterialEnum.BRICK, listing.getBuilding().getConstMaterialEnum());
        assertEquals("832 East Drive, Unit C", listing.getLocation().getAddress());
    }

    @Test
    void houseForRentFromALargeLandlord() {
        RealEstateListing listing = parse(RENT_HOUSE);

        assertEquals(SubTypeEnum.RES_DETACHEDHOUSE_VILLA, listing.getBasic().getPropertySubType());
        assertEquals(1265d, listing.getBasic().getPrice());
        assertEquals("+16783501439", listing.getContactExternal().getExtPhone());
        assertEquals("SFR OpCo OK LLC", listing.getContactExternal().getAgencyName());
        assertNull(listing.getTransaction().getCommCharges(), "no HOA on rentals");
    }

    // ==================== Advertisers ====================

    @Test
    void forSaleByOwnerIsPrivateWithTheRelayEmail() {
        RealEstateListing listing = parse(FSBO);

        assertEquals(UserTypeEnum.PRIVATE, listing.getContactExternal().getUsrType());
        assertEquals("fsboinquiries@compass.com", listing.getContactExternal().getExtEmail());
        assertNull(listing.getContactExternal().getExtPhone());
        assertNull(listing.getContactExternal().getAgencyName());
        assertEquals(SubTypeEnum.RES_BUILDINGCASTLE, listing.getBasic().getPropertySubType(), "two homes sold together");
        assertEquals(3, listing.getProperty().getBathrooms(), "total when the full count is missing");
        assertEquals("Texas", listing.getLocation().getProvince());
    }

    @Test
    void compassComingSoonListing() {
        RealEstateListing listing = parse(COMING_SOON);

        assertEquals(2495000d, listing.getBasic().getPrice(), "no 'listed' yet: lastKnown");
        assertEquals("+15122948468", listing.getContactExternal().getExtPhone(), "digits only on the page");
        assertEquals("Compass", listing.getContactExternal().getAgencyName());
        assertNull(listing.getContactExternal().getExtRefId(), "no MLS number");
        assertNull(listing.getCreated());
        assertNull(listing.getTransaction().getCommCharges(), "the only charge is the property tax");
        assertEquals("ce1f1f5e-7f0a-4343-8ae7-609c053909bf", listing.getMedia().getImagesArray().get(0).getFileKey());
        assertFalse(phase3.wasDelisted(Fixtures.read(COMING_SOON), 200, null, null));
    }

    @Test
    void phonesAreNormalised() {
        assertEquals("+14056376611", CompassPhase3.phone("(405) 637-6611"));
        assertEquals("+15122948468", CompassPhase3.phone("5122948468"));
        assertEquals("+14056376611", CompassPhase3.phone("1-405-637-6611"));
        assertEquals("+442071234567", CompassPhase3.phone("+44 20 7123 4567"));
        assertNull(CompassPhase3.phone("12345"));
        assertNull(CompassPhase3.email("not an email"));
    }

    // ==================== Rejections ====================

    @Test
    void outOfScopeTypesAreStoredAsIgnored() {
        for (String fixture : List.of(LAND, OTHER)) {
            RealEstateListing listing = parse(fixture);
            assertNotNull(listing, fixture);
            assertEquals(AnnounceStatusEnum.IGNORED, listing.getStatus(), fixture);
            assertEquals(ScrapingActionStatusEnum.ACTION_IGNORED, listing.getScrapingDetails().getActionStatus(), fixture);
            assertNull(listing.getBasic().getPropertySubType(), fixture);
            assertNotNull(phase3.executeParseLogic(Fixtures.detail(fixture)), fixture);
        }
        assertTrue(parse(OTHER).getScrapingDetails().getTags().stream().anyMatch(tag -> tag.contains("(out of scope)")));
        assertEquals(400000.0, parse(OTHER).getBasic().getPrice());
    }

    @Test
    void emptyReleasedRecordIsStoredAsIgnoredUsingTheCardPrice() {
        String html = Fixtures.read(OTHER)
                .replace("\"GLOBAL\":[\"Other\"]", "\"GLOBAL\":[]")
                .replace(",\"longitude\":-97.4178992,\"latitude\":35.4170539", "")
                .replace("\"lastKnown\":400000,\"listed\":400000", "\"lastKnown\":0,\"listed\":0")
                .replace("\"localizedStatus\":\"Active\"", "\"localizedStatus\":\"Released\"");
        WorkResult result = Fixtures.detail(html, "2225706737002613129", 200);
        phase3.useCardPrices(Map.of("compass-us2225706737002613129", "259000"));

        RealEstateListing listing = phase3.parseListingDetails(result);

        assertNotNull(listing);
        assertEquals(AnnounceStatusEnum.IGNORED, listing.getStatus());
        assertEquals(259000.0, listing.getBasic().getPrice());
        assertTrue(listing.getScrapingDetails().getTags().stream().anyMatch(tag -> tag.startsWith("no property type")));
        assertNotNull(phase3.executeParseLogic(result));
    }

    @Test
    void missingTypeOnAPricedPageIsStillAFailure() {
        String html = Fixtures.read(OTHER).replace("\"GLOBAL\":[\"Other\"]", "\"GLOBAL\":[]");
        assertNull(phase3.parseListingDetails(Fixtures.detail(html, "2225706737002613129", 200)));
    }

    @Test
    void unmappedTypeIsRejected() {
        String html = Fixtures.read(HOUSE).replace("\"GLOBAL\":[\"Single Family\"]", "\"GLOBAL\":[\"Castle\"]");
        assertNull(phase3.parseListingDetails(Fixtures.detail(html, "2237126537944742617", 200)));
    }

    @Test
    void listingWithoutPhoneOrEmailIsRejected() {
        String html = Fixtures.read(HOUSE)
                .replaceAll("\"phone\":\"[^\"]*\",", "")
                .replaceAll("\"email\":\"[^\"]*\",", "");
        WorkResult result = Fixtures.detail(html, "2237126537944742617", 200);
        assertNull(phase3.parseListingDetails(result));
        RealEstateListing read = phase3.read(result, new CompassPending("test"));
        assertNull(read.getContactExternal().getExtPhone());
        assertNull(read.getContactExternal().getExtEmail());
    }

    @Test
    void listingWithoutCoordinatesIsRejected() {
        String html = Fixtures.read(HOUSE).replace("\"latitude\":35.4504739,", "");
        assertNull(phase3.parseListingDetails(Fixtures.detail(html, "2237126537944742617", 200)));
    }

    @Test
    void aPageWithoutListingStateGivesNothing() {
        assertNull(parse(NOT_FOUND));
    }

    // ==================== Delisted ====================

    @Test
    void delistedDetection() {
        String detail = CompassPhase3.detailUrl("7913-Frye-Ln-Oklahoma-City-OK-73135", "2236470987010386929");
        assertTrue(phase3.wasDelisted(Fixtures.read(PENDING), 200, detail, detail), "Pending");
        assertTrue(phase3.wasDelisted(Fixtures.read(SOLD), 200, detail, detail), "Sold");
        assertTrue(phase3.wasDelisted(Fixtures.read(NOT_FOUND), 404, detail, detail));
        assertTrue(phase3.wasDelisted(Fixtures.read(NOT_FOUND), 200, detail, detail), "the 404 page served as 200");
        assertTrue(phase3.wasDelisted("<html></html>", 200, "https://www.compass.com/homes-for-sale/oklahoma-city-ok/", detail),
                "redirected away from the listing");
        assertFalse(phase3.wasDelisted(Fixtures.read(HOUSE), 200, detail, detail));
        assertFalse(phase3.wasDelisted("", 202, detail, detail), "the WAF challenge (202, empty) is a block");
        assertFalse(phase3.wasDelisted("<html>challenge</html>", 200,
                "https://www.compass.com/awswaf/challenge?x=1", detail));
    }

    // ==================== USD is the stored currency ====================

    @Test
    void postProcessLeavesAUsdPriceUnchanged() {
        CompassPhase3 converting = new CompassPhase3(null, null, new CompassScraperDetails()) {
            @Override
            protected double getExchangeRate() {
                return 0.9;
            }
        };
        RealEstateListing listing = converting.parseListingDetails(Fixtures.detail(HOUSE));
        RealEstateListing processed = converting.postProcess(listing);
        assertNotNull(processed);
        assertEquals(325000d, processed.getBasic().getPrice(), 0.01);
        assertNull(processed.getBasic().getOriginalPrice());
        assertEquals(33.33, processed.getTransaction().getCommCharges(), "HOA stays in USD");
    }
}
