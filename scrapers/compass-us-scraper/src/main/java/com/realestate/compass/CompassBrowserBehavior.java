package com.realestate.compass;

import com.scraper.browser.core.config.BrowserBehaviorConfig;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * compass.com browser behaviour for {@code scraper.mode: BROWSER}. The same modals and cookie button
 * are sent to a delegator by {@link CompassSiteBrowserProfile}.
 *
 * <p>The only overlay is the TrustArc cookie notice ({@code #consent_blackbar} / {@code #truste-consent-track}).
 * It stayed empty in the recon session, so the reject button is TrustArc's standard one.
 * RECON-UNVERIFIED: the banner was not seen open. No login or newsletter wall was met.
 */
@Configuration
public class CompassBrowserBehavior extends BrowserBehaviorConfig {

    public static final String MODAL_COOKIE_CONSENT = "cookie-consent";

    /** TrustArc banner while it is shown, and its "Required cookies only" button. */
    static final String CONSENT_DETECT = "#truste-consent-track:not([style*='none'])";
    static final String CONSENT_REJECT = "#truste-consent-required";
    static final String CONSENT_REJECT_FALLBACK = "#truste-consent-track button[id*='required']";

    @Override
    public List<ModalConfig> getDetectModalsSelectors() {
        return List.of(ModalConfig.of(MODAL_COOKIE_CONSENT, CONSENT_DETECT));
    }

    @Override
    public ModalCloseAction closeDetectedModal(String modalId) {
        return switch (modalId) {
            case MODAL_COOKIE_CONSENT -> ModalCloseAction.clickSelector(CONSENT_REJECT);
            default -> null;
        };
    }

    @Override
    public List<String> getCookieConsentSelectors() {
        return List.of(CONSENT_REJECT, CONSENT_REJECT_FALLBACK);
    }

    /**
     * No stay after a page is saved. The delegator implements that stay as a scroll, and on Compass
     * the scroll stopped returning: it sits until a 60 second limit, and the next listing is counted
     * only after that. On 16 Nov the scroll returned at once, so a 4-6 second stay matched the windows.
     */
    @Override
    public int lingerMinMs() {
        return 0;
    }

    @Override
    public int lingerMaxMs() {
        return 0;
    }
}
