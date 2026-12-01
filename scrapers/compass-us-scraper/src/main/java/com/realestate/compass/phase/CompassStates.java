package com.realestate.compass.phase;

import java.util.Locale;
import java.util.Map;

/**
 * Full US state names for {@code location.province}.
 *
 * <p>A listing page never writes its state in full: {@code location.state} is the postal code ("OK"), the
 * title, address and breadcrumb say "OK" too, and the only other trace is the state's location entity
 * ({@code locationEntities[type 5]}: name "OK", seoId "oklahoma", "new-york", "district-of-columbia"). The
 * full name is spelled out only on the state's own search page ("Oklahoma Homes for Sale..."). So the name
 * comes from the postal code, which is on every listing, and the entity's seoId (when present) must agree
 * with it. The table covers the 50 states, DC and the territories.
 */
final class CompassStates {

    private CompassStates() {}

    static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("AL", "Alabama"), Map.entry("AK", "Alaska"), Map.entry("AZ", "Arizona"),
            Map.entry("AR", "Arkansas"), Map.entry("CA", "California"), Map.entry("CO", "Colorado"),
            Map.entry("CT", "Connecticut"), Map.entry("DE", "Delaware"), Map.entry("DC", "District of Columbia"),
            Map.entry("FL", "Florida"), Map.entry("GA", "Georgia"), Map.entry("HI", "Hawaii"),
            Map.entry("ID", "Idaho"), Map.entry("IL", "Illinois"), Map.entry("IN", "Indiana"),
            Map.entry("IA", "Iowa"), Map.entry("KS", "Kansas"), Map.entry("KY", "Kentucky"),
            Map.entry("LA", "Louisiana"), Map.entry("ME", "Maine"), Map.entry("MD", "Maryland"),
            Map.entry("MA", "Massachusetts"), Map.entry("MI", "Michigan"), Map.entry("MN", "Minnesota"),
            Map.entry("MS", "Mississippi"), Map.entry("MO", "Missouri"), Map.entry("MT", "Montana"),
            Map.entry("NE", "Nebraska"), Map.entry("NV", "Nevada"), Map.entry("NH", "New Hampshire"),
            Map.entry("NJ", "New Jersey"), Map.entry("NM", "New Mexico"), Map.entry("NY", "New York"),
            Map.entry("NC", "North Carolina"), Map.entry("ND", "North Dakota"), Map.entry("OH", "Ohio"),
            Map.entry("OK", "Oklahoma"), Map.entry("OR", "Oregon"), Map.entry("PA", "Pennsylvania"),
            Map.entry("RI", "Rhode Island"), Map.entry("SC", "South Carolina"), Map.entry("SD", "South Dakota"),
            Map.entry("TN", "Tennessee"), Map.entry("TX", "Texas"), Map.entry("UT", "Utah"),
            Map.entry("VT", "Vermont"), Map.entry("VA", "Virginia"), Map.entry("WA", "Washington"),
            Map.entry("WV", "West Virginia"), Map.entry("WI", "Wisconsin"), Map.entry("WY", "Wyoming"),
            Map.entry("PR", "Puerto Rico"), Map.entry("VI", "U.S. Virgin Islands"), Map.entry("GU", "Guam"),
            Map.entry("AS", "American Samoa"), Map.entry("MP", "Northern Mariana Islands"));

    /**
     * The full name of a state code ("OK" → "Oklahoma"). When the code is unknown, the state entity's seoId
     * spelled out ("new-york" → "New York"); with neither, the code as given. Both fallbacks and a code that
     * disagrees with the seoId are noted ({@code [PARSING_PENDING]}, stored anyway).
     */
    static String fullName(String code, String stateSeoId, CompassPending pending) {
        String name = code == null ? null : NAMES.get(code.trim().toUpperCase(Locale.ROOT));
        if (name != null) {
            if (stateSeoId != null && !stateSeoId.equals(seoId(name))) {
                pending.note("state code '" + code + "' does not match the state location '" + stateSeoId + "'");
            }
            return name;
        }
        if (stateSeoId != null) {
            pending.note("unknown state code '" + code + "': name taken from the state location '" + stateSeoId + "'");
            return fromSeoId(stateSeoId);
        }
        if (code != null) {
            pending.note("unknown state code '" + code + "' kept as is");
        }
        return code;
    }

    /** "District of Columbia" → "district-of-columbia" (the site's state seoIds). */
    static String seoId(String name) {
        return name.toLowerCase(Locale.ROOT).replace(".", "").replaceAll("[^a-z]+", "-").replaceAll("^-|-$", "");
    }

    /** "new-york" → "New York", "district-of-columbia" → "District of Columbia". */
    static String fromSeoId(String seoId) {
        StringBuilder name = new StringBuilder();
        for (String word : seoId.split("-")) {
            if (word.isEmpty()) {
                continue;
            }
            if (!name.isEmpty()) {
                name.append(' ');
            }
            name.append(word.equals("of") ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1));
        }
        return name.toString();
    }
}
