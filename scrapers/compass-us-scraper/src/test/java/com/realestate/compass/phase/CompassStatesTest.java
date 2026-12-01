package com.realestate.compass.phase;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CompassStatesTest {

    private final CompassPending pending = new CompassPending("test");

    @Test
    void codesBecomeFullNames() {
        assertEquals("Oklahoma", CompassStates.fullName("OK", "oklahoma", pending));
        assertEquals("New York", CompassStates.fullName("NY", "new-york", pending));
        assertEquals("District of Columbia", CompassStates.fullName("DC", "district-of-columbia", pending));
        assertEquals("North Carolina", CompassStates.fullName("nc", null, pending));
    }

    @Test
    void everyNameMatchesTheSiteSeoIdShape() {
        // seoIds seen on the site: oklahoma, new-york, north-carolina, new-mexico, district-of-columbia
        assertEquals(56, CompassStates.NAMES.size());
        for (Map.Entry<String, String> state : CompassStates.NAMES.entrySet()) {
            if (!state.getKey().equals("VI")) {   // "U.S. Virgin Islands": the dots do not survive a slug
                assertEquals(state.getValue(), CompassStates.fromSeoId(CompassStates.seoId(state.getValue())), state.getKey());
            }
        }
        assertEquals("district-of-columbia", CompassStates.seoId("District of Columbia"));
    }

    @Test
    void unknownCodeFallsBackToTheStateLocationThenTheCode() {
        assertEquals("New York", CompassStates.fullName("XX", "new-york", pending));
        assertEquals("XX", CompassStates.fullName("XX", null, pending));
        assertNull(CompassStates.fullName(null, null, pending));
    }
}
