package com.realestate.compass;

import com.scraper.browser.client.DelegatedBrowserWorkerManager;
import com.scraper.browser.local.BrowserWorkerManager;
import com.scraper.flavor.cms.config.ScraperModeRequirements;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The library is on the classpath here, so these tests cover the site-class gaps a new scraper hits
 * after adding the dependency: missing {@code BrowserBehaviorConfig} or {@code SiteBrowserProfileProvider}.
 */
class ScraperModeSiteRequirementsTest {

    @Test
    void browserWithoutABehaviorClassSaysHowToWriteOne() {
        DefaultListableBeanFactory beans = factory();
        beans.registerBeanDefinition("workers", new RootBeanDefinition(BrowserWorkerManager.class));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> check(beans, "BROWSER"));

        assertTrue(ex.getMessage().contains("BrowserBehaviorConfig"));
        assertTrue(ex.getMessage().contains("<Site>BrowserBehavior"));
        assertTrue(ex.getMessage().contains("@Configuration"));
    }

    @Test
    void browserWithoutEnableCmsFlavorSaysSo() {
        DefaultListableBeanFactory beans = factory();
        beans.registerBeanDefinition("behavior", new RootBeanDefinition(CompassBrowserBehavior.class));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> check(beans, "BROWSER"));

        assertTrue(ex.getMessage().contains("@EnableCmsFlavor"));
    }

    @Test
    void browserWithABehaviorClassPasses() {
        DefaultListableBeanFactory beans = factory();
        beans.registerBeanDefinition("workers", new RootBeanDefinition(BrowserWorkerManager.class));
        beans.registerBeanDefinition("behavior", new RootBeanDefinition(CompassBrowserBehavior.class));

        assertDoesNotThrow(() -> check(beans, "BROWSER"));
    }

    @Test
    void delegatedWithoutAProfileSaysHowToWriteOne() {
        DefaultListableBeanFactory beans = factory();
        beans.registerBeanDefinition("workers", new RootBeanDefinition(DelegatedBrowserWorkerManager.class));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> check(beans, "DELEGATED"));

        assertTrue(ex.getMessage().contains("SiteBrowserProfileProvider"));
        assertTrue(ex.getMessage().contains("<Site>SiteBrowserProfile"));
        assertTrue(ex.getMessage().contains("BrowserBehaviorConfig"));
    }

    @Test
    void delegatedWithoutEnableCmsFlavorSaysSo() {
        DefaultListableBeanFactory beans = factory();
        beans.registerBeanDefinition("profile", new RootBeanDefinition(CompassSiteBrowserProfile.class));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> check(beans, "DELEGATED"));

        assertTrue(ex.getMessage().contains("@EnableCmsFlavor"));
    }

    @Test
    void delegatedWithAProfileAndTheClientPasses() {
        DefaultListableBeanFactory beans = factory();
        beans.registerBeanDefinition("profile", new RootBeanDefinition(CompassSiteBrowserProfile.class));
        beans.registerBeanDefinition("workers", new RootBeanDefinition(DelegatedBrowserWorkerManager.class));

        assertDoesNotThrow(() -> check(beans, "DELEGATED"));
    }

    private static DefaultListableBeanFactory factory() {
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.setBeanClassLoader(Thread.currentThread().getContextClassLoader());
        return beans;
    }

    private static void check(DefaultListableBeanFactory beans, String mode) {
        MockEnvironment env = new MockEnvironment().withProperty("scraper.mode", mode);
        ScraperModeRequirements requirements = new ScraperModeRequirements();
        requirements.setEnvironment(env);
        requirements.postProcessBeanFactory(beans);
    }
}
