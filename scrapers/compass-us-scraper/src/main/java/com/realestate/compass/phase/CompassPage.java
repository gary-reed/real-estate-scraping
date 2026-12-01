package com.realestate.compass.phase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.realestate.compass.CompassConstants;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The JSON states embedded in compass.com pages, shared by the four phases.
 * <ul>
 *   <li>Search pages: {@code <script>(function (global) {global.uc={...};})(this);</script>}, the cards
 *       in {@code sharedReactAppProps.initialResults.lolResults.data[].listing}.</li>
 *   <li>Detail pages: {@code <script>window.__INITIAL_DATA__ = {...};</script>}, the listing in
 *       {@code props.listingRelation.listing}.</li>
 * </ul>
 * Both are strict JSON. A listing is {@code /homedetails/<address-slug>/<listingIdSHA>_lid/}; the
 * {@code listingIdSHA} (19 digits in every sample, despite its name) is the site's listing id.
 */
final class CompassPage {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    static final String SEARCH_MARKER = "global.uc=";
    static final String DETAIL_MARKER = "window.__INITIAL_DATA__";

    /** The raw listing id: 19 digits in every sample (2115201084781209833 to 2239173854207207001). */
    static final String RAW_ID_REGEX = "\\d{15,22}";

    /** A detail URL; group 1 is the listing id. The {@code _pid} links (property pages) do not match. */
    static final Pattern DETAIL_URL = Pattern.compile(
            Pattern.quote(CompassConstants.DETAIL_PATH) + "[^/?#]+/(" + RAW_ID_REGEX + ")_lid(?:[/?#]|$)");

    private static final Pattern DOLLARS = Pattern.compile("^\\$\\s*(\\d{1,3}(?:,\\d{3})*|\\d+)(?:\\.\\d+)?$");
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");

    private CompassPage() {}

    // ==================== Embedded states ====================

    /** {@code global.uc} of a search page, or null (an error page, a challenge, an empty body). */
    static JsonNode searchState(String html) {
        return embedded(html, SEARCH_MARKER);
    }

    /** {@code sharedReactAppProps.initialResults} of a search state ({@code MissingNode} when absent). */
    static JsonNode initialResults(JsonNode uc) {
        return uc == null ? MAPPER.missingNode() : uc.path("sharedReactAppProps").path("initialResults");
    }

    /** {@code props.listingRelation.listing} of a detail page, or null when the page holds no listing. */
    static JsonNode listing(String html) {
        JsonNode data = embedded(html, DETAIL_MARKER);
        JsonNode listing = data == null ? null : data.path("props").path("listingRelation").path("listing");
        return listing != null && listing.isObject() && listing.has("listingIdSHA") ? listing : null;
    }

    /** The JSON object right after {@code marker} (Jackson stops at its closing brace), or null. */
    static JsonNode embedded(String html, String marker) {
        if (html == null) {
            return null;
        }
        int at = html.indexOf(marker);
        if (at < 0) {
            return null;
        }
        int brace = html.indexOf('{', at + marker.length());
        if (brace < 0 || brace - at > marker.length() + 8) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(html.substring(brace));
            return node != null && node.isObject() ? node : null;
        } catch (Exception e) {
            return null;
        }
    }

    // ==================== URLs ====================

    /** The raw listing id of a detail URL (absolute or relative), null for anything else. */
    static String idOfDetailUrl(String url) {
        if (url == null) {
            return null;
        }
        Matcher matcher = DETAIL_URL.matcher(url);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** An absolute site URL for a site path ({@code /homedetails/...}); absolute URLs unchanged. */
    static String absolute(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        return path.startsWith("http") ? path : CompassConstants.SITE_URL + (path.startsWith("/") ? "" : "/") + path;
    }

    // ==================== Typed getters ====================

    /** Non-blank trimmed text with spaces collapsed; null otherwise (also for the site's "-" placeholder). */
    static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull() || value.isContainerNode()) {
            return null;
        }
        return clean(value.asText(""));
    }

    static String clean(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.replace(' ', ' ').replaceAll("\\s+", " ").trim();
        return text.isEmpty() || "-".equals(text) ? null : text;
    }

    static Integer integer(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isNumber()) {
            return null;
        }
        return value.asInt();
    }

    static Double decimal(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isNumber()) {
            return null;
        }
        return value.asDouble();
    }

    /** {@code true} only for a JSON {@code true}. */
    static boolean isTrue(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value != null && value.isBoolean() && value.asBoolean();
    }

    /** An epoch-millisecond field as an instant; null when absent or not positive. */
    static Instant instant(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isNumber() || value.asLong() <= 0) {
            return null;
        }
        return Instant.ofEpochMilli(value.asLong());
    }

    /** The texts of an array field, cleaned, without blanks. */
    static List<String> texts(JsonNode node, String field) {
        List<String> values = new ArrayList<>();
        JsonNode array = node == null ? null : node.get(field);
        if (array != null && array.isArray()) {
            for (JsonNode item : array) {
                String text = item.isValueNode() ? clean(item.asText("")) : null;
                if (text != null) {
                    values.add(text);
                }
            }
        }
        return values;
    }

    /** "$1,795" / "$2,500,000" → the whole dollars; null for anything else ("Price Upon Request", "$1.2M"). */
    static Long dollars(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = DOLLARS.matcher(text.trim());
        return matcher.matches() ? Long.parseLong(matcher.group(1).replace(",", "")) : null;
    }

    /** The first number of a text ("2.0", "$5,484.00", "1795"), commas removed; null when there is none. */
    static Double number(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = NUMBER.matcher(text.replace(",", ""));
        return matcher.find() ? Double.parseDouble(matcher.group()) : null;
    }
}
