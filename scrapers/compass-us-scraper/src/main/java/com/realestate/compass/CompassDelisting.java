package com.realestate.compass;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The page-level signals of a removed listing, shared by {@code CompassPhase3.wasDelisted} (Java) and the
 * delegator's {@code DelistedRules} ({@link CompassSiteBrowserProfile}), so that both say the same thing:
 * <ul>
 *   <li>the site's 404 page: HTTP 404 and {@code <title>404 Error - Compass</title>} (an unknown id);</li>
 *   <li>a redirect that left the requested listing: the final URL no longer holds the requested
 *       {@code _lid} id, is still on compass.com and is not an anti-bot challenge.</li>
 * </ul>
 * The status of the listing itself (sold, pending...) is read from the page state by Phase 3 only: the same
 * words appear in the price history of live listings, so they are no page marker for the delegator.
 */
public final class CompassDelisting {

    private CompassDelisting() {}

    /** Lower-case: the site's not-found page title. */
    public static final String NOT_FOUND_TITLE = "<title>404 error - compass</title>";

    /** Group 1 = the listing id of a requested detail URL. */
    public static final String ID_URL_REGEX = "/homedetails/[^/?#]+/(\\d{15,22})_lid";

    public static final String SITE_HOST_MATCH = "compass.";

    /** AWS WAF challenge and CAPTCHA URLs: a block, never a removal. */
    public static final List<String> CHALLENGE_URL_MARKERS = List.of("captcha", "challenge", "awswaf", "/waf");

    private static final Pattern ID_URL = Pattern.compile(ID_URL_REGEX);

    /** The requested detail id is gone from the final URL, which is still on the site and not a challenge. */
    public static boolean leftTheListing(String pageUrl, String requestedUrl) {
        if (pageUrl == null || requestedUrl == null) {
            return false;
        }
        Matcher matcher = ID_URL.matcher(requestedUrl);
        if (!matcher.find() || pageUrl.contains(matcher.group(1))) {
            return false;
        }
        String lower = pageUrl.toLowerCase(Locale.ROOT);
        return CHALLENGE_URL_MARKERS.stream().noneMatch(lower::contains) && lower.contains(SITE_HOST_MATCH);
    }
}
