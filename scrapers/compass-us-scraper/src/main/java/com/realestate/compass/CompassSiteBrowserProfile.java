package com.realestate.compass;

import com.scraper.browser.client.SiteBrowserProfileProvider;
import com.scraper.commons.core.phase.ScraperBasicDetails;
import com.scraper.websocket.delegation.BrowserBehaviorProfile;
import com.scraper.websocket.delegation.BrowserBehaviorProfile.Content;
import com.scraper.websocket.delegation.BrowserBehaviorProfile.DelistedRules;
import com.scraper.websocket.delegation.BrowserBehaviorProfile.Modal;
import com.scraper.websocket.delegation.BrowserBehaviorProfile.Pacing;
import com.scraper.websocket.delegation.BrowserBehaviorProfile.Site;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * compass.com's browser behaviour as data, for {@code scraper.mode: DELEGATED}. It says the same thing as
 * {@link CompassBrowserBehavior} (the cookie notice, and no stay on the page after a fetch) plus the page-level
 * delisting signals the delegator can apply without the scraper's Java.
 *
 * <p>The AWS WAF challenge is solved by the browser itself: a request without {@code aws-waf-token} is
 * {@code 202} with an empty body. A redirect onto a challenge URL is not a removed listing. The profile
 * cannot exclude those URLs from the "the listing id left the page" rule, so that rule stays in
 * {@code CompassPhase3} only. The profile still treats HTTP 404/410 and the site's 404 title as removed.
 */
@Component
public class CompassSiteBrowserProfile implements SiteBrowserProfileProvider {

    private final ScraperBasicDetails scraperDetails;

    public CompassSiteBrowserProfile(ScraperBasicDetails scraperDetails) {
        this.scraperDetails = scraperDetails;
    }

    @Override
    public BrowserBehaviorProfile siteProfile() {
        Site site = new Site(
                scraperDetails.getSiteAlias(),
                scraperDetails.getBaseDomain(),
                scraperDetails.getCountryCode(),
                scraperDetails.getLanguage().getLocaleCode(),
                scraperDetails.getCurrency(),
                CompassDelisting.SITE_HOST_MATCH);
        List<Modal> modals = List.of(new Modal(
                CompassBrowserBehavior.MODAL_COOKIE_CONSENT,
                CompassBrowserBehavior.CONSENT_DETECT,
                CompassBrowserBehavior.CONSENT_REJECT,
                null));
        List<String> cookieSelectors = List.of(
                CompassBrowserBehavior.CONSENT_REJECT,
                CompassBrowserBehavior.CONSENT_REJECT_FALLBACK);
        DelistedRules delisted = new DelistedRules(
                List.of(404, 410),
                null,
                CompassDelisting.SITE_HOST_MATCH,
                List.of(CompassDelisting.NOT_FOUND_TITLE));
        return new BrowserBehaviorProfile(
                scraperDetails.getSiteAlias(),
                1,
                null,
                site,
                null,
                new Pacing(0, 0, 0, 0, 0, 0),
                modals,
                cookieSelectors,
                List.of(),
                null,
                new Content(delisted));
    }
}
