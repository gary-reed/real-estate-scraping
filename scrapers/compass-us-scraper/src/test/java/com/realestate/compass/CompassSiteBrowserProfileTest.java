package com.realestate.compass;

import com.realestate.compass.phase.CompassPhase3;
import com.realestate.compass.phase.CompassScraperDetails;
import com.scraper.browser.client.BehaviorProfileFactory;
import com.scraper.browser.client.DelegatedBrowserSettings;
import com.scraper.browser.core.config.BrowserBehaviorConfig;
import com.scraper.browser.core.config.ProfileAdapters;
import com.scraper.browser.core.worker.collaborators.DelistedCheck;
import com.scraper.websocket.delegation.BrowserBehaviorProfile;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Delegated mode must behave like BROWSER mode. Delisting rules are a subset of
 * {@code CompassPhase3.wasDelisted}: they never call a live listing removed.
 */
class CompassSiteBrowserProfileTest {

    private final CompassScraperDetails details = new CompassScraperDetails();
    private final BrowserBehaviorProfile profile =
            new BehaviorProfileFactory(new CompassSiteBrowserProfile(details), new DelegatedBrowserSettings()).build();

    @Test
    void behaviourMatchesCompassBrowserBehavior() {
        BrowserBehaviorConfig browser = new CompassBrowserBehavior();
        BrowserBehaviorConfig delegated = ProfileAdapters.behavior(profile);
        assertEquals(browser.getDetectModalsSelectors(), delegated.getDetectModalsSelectors());
        for (var modal : browser.getDetectModalsSelectors()) {
            assertEquals(browser.closeDetectedModal(modal.id()), delegated.closeDetectedModal(modal.id()), modal.id());
        }
        assertEquals(browser.getCookieConsentSelectors(), delegated.getCookieConsentSelectors());
        assertEquals(browser.lingerMinMs(), delegated.lingerMinMs());
        assertEquals(browser.lingerMaxMs(), delegated.lingerMaxMs());
        assertEquals(browser.blockedPageMarkers(), delegated.blockedPageMarkers());
    }

    @Test
    void siteDetailsMatchCompassScraperDetails() {
        var delegated = ProfileAdapters.site(profile);
        assertEquals(details.getSiteAlias(), delegated.getSiteAlias());
        assertEquals(details.getBaseDomain(), delegated.getBaseDomain());
        assertEquals(details.getCountryCode(), delegated.getCountryCode());
        assertEquals(details.getCurrency(), delegated.getCurrency());
        assertEquals(details.getLanguage(), delegated.getLanguage());
        assertEquals(CompassDelisting.SITE_HOST_MATCH, profile.site().hostMatch());
        assertNotNull(profile.hash());
        assertNull(profile.content().delistedRules().idUrlRegex());
    }

    @Test
    void delistedRulesAgreeWithTheJavaCheck() {
        CompassPhase3 java = new CompassPhase3(null, null, details);
        DelistedCheck rules = ProfileAdapters.delistedCheck(profile);
        String detail = "https://www.compass.com/homedetails/1412-Riverwind-Dr-Midwest-City-OK-73130/2237126537944742617_lid/";
        String search = "https://www.compass.com/homes-for-sale/oklahoma-city-ok/";
        String challenge = "https://www.compass.com/awswaf/challenge?x=1";
        String notFound = fixture("detail-unknown-404.html");
        String live = fixture("detail-buy-house-2237126537944742617.html");

        assertEquals(java.wasDelisted(notFound, 200, detail, detail), rules.wasDelisted(notFound, 200, detail, detail));
        assertEquals(java.wasDelisted(live, 200, detail, detail), rules.wasDelisted(live, 200, detail, detail));
        assertFalse(java.wasDelisted("<html>challenge</html>", 200, challenge, detail));
        assertFalse(rules.wasDelisted("<html>challenge</html>", 200, challenge, detail));
        assertTrue(java.wasDelisted("<html>search</html>", 200, search, detail));
        assertFalse(rules.wasDelisted("<html>search</html>", 200, search, detail));
        assertFalse(java.wasDelisted("", 200, detail, detail));
        assertFalse(rules.wasDelisted("", 200, detail, detail));
        assertTrue(rules.wasDelisted(null, 404, detail, detail));
        assertTrue(rules.wasDelisted(null, 410, detail, detail));

        String sold = fixture("detail-sold-2216127513639140169.html");
        assertTrue(java.wasDelisted(sold, 200, detail, detail));
        assertFalse(rules.wasDelisted(sold, 200, detail, detail));
    }

    private static String fixture(String name) {
        try (InputStream in = CompassSiteBrowserProfileTest.class.getResourceAsStream("/fixtures/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
