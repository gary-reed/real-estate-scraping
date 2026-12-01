package com.realestate.compass.phase;

import com.fasterxml.jackson.databind.JsonNode;
import com.realestate.dialect.model.Basic.SubTypeEnum;
import com.realestate.dialect.model.Building;
import com.realestate.dialect.model.Building.BuildingFacilitiesEnum;
import com.realestate.dialect.model.Building.ConstructionMaterialEnum;
import com.realestate.dialect.model.Building.HouseStyleEnum;
import com.realestate.dialect.model.Building.RoofEnum;
import com.realestate.dialect.model.Furnish;
import com.realestate.dialect.model.Furnish.BasicAppliancesEnum;
import com.realestate.dialect.model.Furnish.FurnishAmenitiesEnum;
import com.realestate.dialect.model.Furnish.FurnishingTypeEnum;
import com.realestate.dialect.model.Furnish.HeatingSystemEnum;
import com.realestate.dialect.model.Interior;
import com.realestate.dialect.model.Interior.KitchenTypeEnum;
import com.realestate.dialect.model.Interior.ShowerBathEnum;
import com.realestate.dialect.model.Property;
import com.realestate.dialect.model.Property.FloorTypeEnum;
import com.realestate.dialect.model.Property.PropertyAmenitiesEnum;
import com.realestate.dialect.model.Property.PropertyStatusEnum;
import com.realestate.dialect.model.Property.ViewEnum;
import com.realestate.dialect.model.RealEstateListing;
import com.realestate.dialect.model.Transaction.PoliciesEnum;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The feature data of a listing, beyond the key figures:
 * <ul>
 *   <li>{@code detailedInfo.amenities}: Compass's own normalized labels, the same vocabulary for every MLS
 *       (76 distinct labels in 32 Oklahoma City samples; see RECON.md). Mapped label by label below.</li>
 *   <li>{@code detailedInfo.architecturalStyle}, {@code detailedInfo.view}: short lists.</li>
 *   <li>{@code detailedInfo.listingDetails}: the MLS's own fields, grouped in categories; their names are
 *       RESO-like but differ between MLSs, so only a few common ones are read ("Heating", "Cooling",
 *       "Construction Materials", "Roof", "Property Build Status", "Pets Allowed", "Security Deposit").</li>
 * </ul>
 * Every unknown value is kept (amenities in {@code othrAmens}) with a {@code [PARSING_PENDING]} note and the
 * listing is stored anyway: they are descriptive, never mandatory (documented exception, RECON.md §8).
 */
final class CompassFeatures {

    private CompassFeatures() {}

    // ==================== Amenities ====================

    /** Labels deliberately not mapped to an enum: kept in {@code othrAmens} without a note. */
    private static final Set<String> PLAIN = Set.of(
            "breakfast bar", "breakfast nook", "pantry", "walk-in closet", "custom closet", "home office",
            "formal dining room", "wet bar", "window treatments", "granite kitchen counter",
            "stainless steel appliances", "kitchen dining", "ceiling fan", "laundry", "laundry area",
            "laundry in building", "cable included", "electricity included", "water included", "gas included",
            "heat included", "trash included", "porch", "basement", "spa", "hot tub", "corner lot",
            "private entrance", "guest house", "disposal", "trash compactor", "street parking", "tennis court",
            "pickleball", "garden", "pool", "fenced yard", "yard", "sprinkler system", "outdoor kitchen",
            "fire pit", "wine cellar", "media room", "game room", "sauna", "mudroom", "loft");

    /** Labels that are an architectural style (they repeat {@code architecturalStyle}): not amenities. */
    private static final Map<String, HouseStyleEnum> STYLES = Map.ofEntries(
            Map.entry("a-frame", HouseStyleEnum.A_FRAME),
            Map.entry("bungalow", HouseStyleEnum.BUNGALOW),
            Map.entry("colonial", HouseStyleEnum.COLONIAL),
            Map.entry("contemporary", HouseStyleEnum.CONTEMPORARY),
            Map.entry("modern", HouseStyleEnum.CONTEMPORARY),
            Map.entry("mid-century modern", HouseStyleEnum.CONTEMPORARY),
            Map.entry("cottage", HouseStyleEnum.COTTAGE),
            Map.entry("log", HouseStyleEnum.LOG),
            Map.entry("log cabin", HouseStyleEnum.LOG),
            Map.entry("mediterranean", HouseStyleEnum.MEDITERRANEAN),
            Map.entry("ranch", HouseStyleEnum.RANCH),
            Map.entry("spanish", HouseStyleEnum.SPANISH),
            Map.entry("tudor", HouseStyleEnum.TUDOR),
            Map.entry("victorian", HouseStyleEnum.VICTORIAN));

    /** Styles with no value in our enum, recognised so that they are neither amenities nor notes. */
    private static final Set<String> OTHER_STYLES = Set.of(
            "traditional", "craftsman", "dallas", "other", "farmhouse", "split level", "french", "prairie",
            "transitional", "european", "cape cod", "georgian", "townhouse", "condo", "high rise", "low rise",
            "mid rise", "duplex", "fourplex", "triplex", "patio home", "cabin", "barndominium",
            "manufactured", "mobile", "tiny house");

    static void applyAmenities(RealEstateListing listing, JsonNode info, SubTypeEnum subType, CompassPending pending) {
        Property property = listing.getProperty();
        Building building = listing.getBuilding();
        Furnish furnish = listing.getFurnish();
        Interior interior = listing.getInterior();
        List<String> labels = CompassPage.texts(info, "amenities");
        Set<String> styles = new LinkedHashSet<>();
        CompassPage.texts(info, "architecturalStyle").forEach(s -> styles.add(fold(s)));
        boolean association = CompassPage.isTrue(info, "associationYN");
        boolean privatePool = labels.stream().map(CompassFeatures::fold).anyMatch("private pool"::equals);
        Set<FloorTypeEnum> floors = EnumSet.noneOf(FloorTypeEnum.class);
        List<String> others = new ArrayList<>();
        for (String label : labels) {
            String key = fold(label);
            if (styles.contains(key) || STYLES.containsKey(key) || OTHER_STYLES.contains(key)) {
                continue;
            }
            switch (key) {
                case "fireplace" -> property.addPropertyAmenity(PropertyAmenitiesEnum.FIREPLACE);
                case "balcony", "terrace", "roof deck", "deck", "patio", "private patio", "private outdoor space" ->
                        property.addPropertyAmenity(PropertyAmenitiesEnum.BALCONY_TERRACE);
                case "attic" -> property.addPropertyAmenity(PropertyAmenitiesEnum.ATTIC);
                case "skylight" -> property.addPropertyAmenity(PropertyAmenitiesEnum.SKYLIGHT);
                case "laundry room" -> property.addPropertyAmenity(PropertyAmenitiesEnum.UTILITY_ROOM);
                case "storage", "storage space", "storage room" -> property.addPropertyAmenity(PropertyAmenitiesEnum.CELLAR);
                case "security system", "alarm" -> property.addPropertyAmenity(PropertyAmenitiesEnum.ALARM);
                case "vaulted ceiling", "vaulted ceilings", "cathedral ceiling" ->
                        property.addPropertyAmenity(PropertyAmenitiesEnum.VAULTED_CEILING);
                case "crown molding" -> property.addPropertyAmenity(PropertyAmenitiesEnum.CROWN_MOLDING);
                case "bay window" -> property.addPropertyAmenity(PropertyAmenitiesEnum.BAY_WINDOW);
                case "radiant heat", "heated floors" -> property.addPropertyAmenity(PropertyAmenitiesEnum.UNDERFLOOR_HEATING);
                case "elevator" -> building.addBuildingFacility(BuildingFacilitiesEnum.ELEVATOR);
                case "doorman", "full-time doorman", "part-time doorman", "virtual doorman", "concierge" ->
                        building.addBuildingFacility(BuildingFacilitiesEnum.CONCIERGE);
                case "gym", "fitness center", "fitness room" -> building.addBuildingFacility(BuildingFacilitiesEnum.GYM);
                case "private pool" -> building.addBuildingFacility(BuildingFacilitiesEnum.POOL_PRIVATE);
                case "community pool", "shared pool", "common pool" -> building.addBuildingFacility(BuildingFacilitiesEnum.POOL_SHARED);
                case "private garden" -> building.addBuildingFacility(BuildingFacilitiesEnum.GARDEN_PRIVATE);
                case "common garden", "shared garden" -> building.addBuildingFacility(BuildingFacilitiesEnum.GARDEN_SHARED);
                case "garage", "attached garage", "detached garage", "parking", "parking included", "parking available",
                     "private parking", "covered parking", "carport", "additional parking", "assigned parking",
                     "driveway", "valet parking" -> building.addBuildingFacility(BuildingFacilitiesEnum.PARKING);
                case "bike room", "bike storage" -> building.addBuildingFacility(BuildingFacilitiesEnum.BIKE_STORAGE);
                case "wheelchair accessible", "accessible" -> building.addBuildingFacility(BuildingFacilitiesEnum.DISABLED_ACCESS);
                case "gated community", "gated", "24-hour security" -> building.addBuildingFacility(BuildingFacilitiesEnum.SECURITY);
                case "common outdoor space", "shared outdoor space", "clubhouse", "community room", "lounge", "playground" ->
                        building.addBuildingFacility(BuildingFacilitiesEnum.COMMUNAL_AREAS);
                case "dishwasher" -> furnish.addBasicAppliance(BasicAppliancesEnum.DISHWASHER);
                case "refrigerator" -> furnish.addBasicAppliance(BasicAppliancesEnum.REFRIGERATOR);
                case "freezer" -> furnish.addBasicAppliance(BasicAppliancesEnum.FREEZER);
                case "microwave" -> furnish.addBasicAppliance(BasicAppliancesEnum.MICROWAVE);
                case "oven", "wall oven", "double oven" -> furnish.addBasicAppliance(BasicAppliancesEnum.OVEN);
                case "range", "stove", "gas stove", "electric stove", "cooktop", "gas range" ->
                        furnish.addBasicAppliance(BasicAppliancesEnum.STOVE);
                case "washer" -> furnish.addBasicAppliance(BasicAppliancesEnum.WASHING_MACHINE);
                case "dryer" -> furnish.addBasicAppliance(BasicAppliancesEnum.DRYER);
                case "washer / dryer in unit", "washer/dryer in unit", "washer/dryer", "in-unit laundry" -> {
                    furnish.addBasicAppliance(BasicAppliancesEnum.WASHING_MACHINE);
                    furnish.addBasicAppliance(BasicAppliancesEnum.DRYER);
                }
                case "air conditioning", "central air", "central ac" -> furnish.addFurnishAmenity(FurnishAmenitiesEnum.AIR_CONDITIONER);
                case "internet included", "high speed internet" -> furnish.addFurnishAmenity(FurnishAmenitiesEnum.INTERNET);
                case "fully furnished", "furnished" -> furnish.setFurnishType(FurnishingTypeEnum.FURNISHED);
                case "partially furnished" -> furnish.setFurnishType(FurnishingTypeEnum.SEMI_FURNISHED);
                case "unfurnished" -> furnish.setFurnishType(FurnishingTypeEnum.UNFURNISHED);
                case "gas heat" -> furnish.setHeatingSystem(HeatingSystemEnum.GAS);
                case "electric heat" -> furnish.setHeatingSystem(HeatingSystemEnum.ELECTRIC);
                case "central heat", "central heating" -> furnish.setHeatingSystem(HeatingSystemEnum.CENTRAL);
                case "heat pump" -> furnish.setHeatingSystem(HeatingSystemEnum.HEAT_PUMP);
                case "hardwood floors", "wood floors" -> floors.add(FloorTypeEnum.HARDWOOD);
                case "tile floors" -> floors.add(FloorTypeEnum.TILE);
                case "carpet floors" -> floors.add(FloorTypeEnum.CARPET);
                case "laminate floors" -> floors.add(FloorTypeEnum.LAMINATE);
                case "vinyl floors" -> floors.add(FloorTypeEnum.VINYL);
                case "concrete floors" -> floors.add(FloorTypeEnum.CONCRETE);
                case "soaking tub", "bathtub" -> interior.addShowerBath(ShowerBathEnum.BATHTUB);
                case "jacuzzi", "whirlpool tub" -> interior.addShowerBath(ShowerBathEnum.JACUZZI);
                case "walk-in shower" -> interior.addShowerBath(ShowerBathEnum.WALK_IN_SHOWER);
                case "open kitchen" -> interior.setKitchenType(KitchenTypeEnum.OPEN_PLAN);
                case "pet friendly", "pets allowed", "cats allowed", "dogs allowed", "cats and dogs allowed" ->
                        listing.getTransaction().addPolicy(PoliciesEnum.PETS_ALLOWED);
                case "no pets" -> { }
                default -> {
                    others.add(label);
                    if (!PLAIN.contains(key)) {
                        pending.note("unknown amenity '" + label + "' kept in othrAmens");
                    }
                }
            }
        }
        // "Pool" alone is the community's pool when the property is in an association, unknown otherwise.
        if (labels.stream().map(CompassFeatures::fold).anyMatch("pool"::equals) && !privatePool && association) {
            building.addBuildingFacility(BuildingFacilitiesEnum.POOL_SHARED);
            others.remove("Pool");
        }
        if (floors.size() == 1) {
            property.setFloorType(floors.iterator().next());
        }
        if (!others.isEmpty()) {
            property.setOthrAmens(others);
        }
        applyStyle(building, CompassPage.texts(info, "architecturalStyle"), pending);
        applyView(property, CompassPage.texts(info, "view"), pending);
    }

    private static void applyStyle(Building building, List<String> styles, CompassPending pending) {
        Set<HouseStyleEnum> mapped = EnumSet.noneOf(HouseStyleEnum.class);
        for (String style : styles) {
            String key = fold(style);
            HouseStyleEnum value = STYLES.get(key);
            if (value != null) {
                mapped.add(value);
            } else if (!OTHER_STYLES.contains(key)) {
                pending.note("unknown architectural style '" + style + "'");
            }
        }
        if (mapped.size() == 1) {
            building.setHouseStyle(mapped.iterator().next());
        }
    }

    private static void applyView(Property property, List<String> views, CompassPending pending) {
        for (String view : views) {
            ViewEnum value = switch (fold(view)) {
                case "none" -> null;
                case "city", "city view", "skyline", "city skyline" -> ViewEnum.CITY_VIEW;
                case "park", "park view" -> ViewEnum.PARK_VIEW;
                case "garden", "garden view" -> ViewEnum.GARDEN_VIEW;
                case "mountain", "mountains", "mountain view", "mountain(s)" -> ViewEnum.MOUNTAIN_VIEW;
                case "ocean", "ocean view", "sea", "bay" -> ViewEnum.SEA_VIEW;
                case "courtyard" -> ViewEnum.COURTYARD_VIEW;
                case "street" -> ViewEnum.STREET_VIEW;
                default -> {
                    pending.note("unmapped view '" + view + "'");
                    yield null;
                }
            };
            if (value != null) {
                property.setView(value);
                return;
            }
        }
    }

    // ==================== MLS fields ====================

    /** {@code detailedInfo.listingDetails[].subCategories[].fields[]} flattened: key → values (first one wins). */
    static Map<String, List<String>> mlsFields(JsonNode info) {
        Map<String, List<String>> fields = new LinkedHashMap<>();
        for (JsonNode category : info.path("listingDetails")) {
            for (JsonNode sub : category.path("subCategories")) {
                for (JsonNode field : sub.path("fields")) {
                    String key = CompassPage.text(field, "key");
                    List<String> values = CompassPage.texts(field, "values");
                    if (key != null && !values.isEmpty()) {
                        fields.putIfAbsent(key, values);
                    }
                }
            }
        }
        return fields;
    }

    /** A {@code [{key, value}]} list ({@code keyDetails}, {@code buildingKeyDetails}): key → value, "-" dropped. */
    static Map<String, String> keyValues(JsonNode array) {
        Map<String, String> values = new LinkedHashMap<>();
        if (array != null && array.isArray()) {
            for (JsonNode item : array) {
                String key = CompassPage.text(item, "key");
                String value = CompassPage.text(item, "value");
                if (key != null && value != null) {
                    values.putIfAbsent(key, value);
                }
            }
        }
        return values;
    }

    static String first(Map<String, List<String>> fields, String... keys) {
        for (String key : keys) {
            List<String> values = fields.get(key);
            if (values != null && !values.isEmpty()) {
                return values.get(0);
            }
        }
        return null;
    }

    /** "Heating": "Central Gas", "Zoned Gas", "Central Electric", "Geothermal", "Heat Pump"... */
    static void applyHeating(Furnish furnish, List<String> values, CompassPending pending) {
        if (values == null || furnish.getHeatingSystem() != null) {
            return;
        }
        for (String value : values) {
            String key = fold(value);
            HeatingSystemEnum heating = key.contains("heat pump") || key.contains("geothermal") ? HeatingSystemEnum.HEAT_PUMP
                    : key.contains("radiant") || key.contains("floor") ? HeatingSystemEnum.UNDERFLOOR
                    : key.contains("gas") || key.contains("propane") ? HeatingSystemEnum.GAS
                    : key.contains("electric") ? HeatingSystemEnum.ELECTRIC
                    : key.contains("oil") ? HeatingSystemEnum.OIL
                    : key.contains("central") ? HeatingSystemEnum.CENTRAL
                    : null;
            if (heating != null) {
                furnish.setHeatingSystem(heating);
                return;
            }
            if (!key.equals("none") && !key.equals("other")) {
                pending.note("unmapped heating '" + value + "'");
            }
        }
    }

    /** "Cooling": any system but "None" (or ceiling fans only) is air conditioning. */
    static void applyCooling(Furnish furnish, List<String> values) {
        if (values == null) {
            return;
        }
        for (String value : values) {
            String key = fold(value);
            if (!key.equals("none") && !key.startsWith("ceiling fan") && !key.equals("other")) {
                furnish.addFurnishAmenity(FurnishAmenitiesEnum.AIR_CONDITIONER);
                return;
            }
        }
    }

    /** "Construction Materials": "Brick", "Brick &amp; Frame", "Stone", "Frame"... Two materials = mixed. */
    static void applyMaterial(Building building, List<String> values, CompassPending pending) {
        if (values == null) {
            return;
        }
        Set<ConstructionMaterialEnum> found = EnumSet.noneOf(ConstructionMaterialEnum.class);
        for (String value : values) {
            String key = fold(value);
            int before = found.size();
            if (key.contains("brick")) found.add(ConstructionMaterialEnum.BRICK);
            if (key.contains("stone")) found.add(ConstructionMaterialEnum.STONE);
            if (key.contains("frame") || key.contains("wood") || key.contains("log") || key.contains("cedar")) {
                found.add(ConstructionMaterialEnum.WOOD);
            }
            if (key.contains("concrete") || key.contains("block") || key.contains("cinder")) found.add(ConstructionMaterialEnum.CONCRETE);
            if (key.contains("steel") || key.contains("metal")) found.add(ConstructionMaterialEnum.STEEL);
            if (found.size() == before && !key.equals("other") && !key.contains("masonry") && !key.contains("siding")
                    && !key.contains("stucco") && !key.equals("efis") && !key.contains("vinyl")) {
                pending.note("unmapped construction material '" + value + "'");
            }
        }
        if (found.size() == 1) {
            building.setConstMaterial(found.iterator().next());
        } else if (found.size() > 1) {
            building.setConstMaterial(ConstructionMaterialEnum.MIXED);
        }
    }

    /** "Roof": only the stated materials of our enum; asphalt shingles ("Composition") have no value. */
    static void applyRoof(Building building, List<String> values, CompassPending pending) {
        if (values == null) {
            return;
        }
        for (String value : values) {
            String key = fold(value);
            RoofEnum roof = key.contains("metal") ? RoofEnum.METAL
                    : key.contains("slate") ? RoofEnum.SLATE
                    : key.contains("tile") ? RoofEnum.TILED
                    : key.equals("flat") ? RoofEnum.FLAT
                    : null;
            if (roof != null) {
                building.setRoof(roof);
                return;
            }
            if (!key.contains("comp") && !key.contains("shingle") && !key.equals("other") && !key.contains("asphalt")) {
                pending.note("unmapped roof '" + value + "'");
            }
        }
    }

    /** "Property Build Status": "Existing" (says nothing), "New Home"/"New Construction", "Under Construction". */
    static void applyBuildStatus(Property property, String value, CompassPending pending) {
        if (value == null) {
            return;
        }
        switch (fold(value)) {
            case "existing", "resale" -> { }
            case "new home", "new construction", "new" -> property.setPropertyStatus(PropertyStatusEnum.NEW_BUILD);
            case "under construction", "to be built", "proposed" -> property.setPropertyStatus(PropertyStatusEnum.UNFINISHED);
            default -> pending.note("unmapped build status '" + value + "'");
        }
    }

    /** "Furnished" key detail / {@code detailedInfo.furnished}. */
    static void applyFurnished(Furnish furnish, String value, CompassPending pending) {
        if (value == null) {
            return;
        }
        switch (fold(value)) {
            case "fully furnished", "furnished", "yes" -> furnish.setFurnishType(FurnishingTypeEnum.FURNISHED);
            case "partially furnished", "partially", "semi-furnished" -> furnish.setFurnishType(FurnishingTypeEnum.SEMI_FURNISHED);
            case "unfurnished", "not furnished", "no" -> furnish.setFurnishType(FurnishingTypeEnum.UNFURNISHED);
            default -> pending.note("unmapped furnished '" + value + "'");
        }
    }

    /** Lower-case, accents removed, spaces collapsed. */
    static String fold(String text) {
        if (text == null) {
            return "";
        }
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
}
