package com.realestate.compass.phase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * The {@code [PARSING_PENDING]} issues of one parse. {@link #reject} makes the listing come back next
 * run instead of being stored; {@link #note} is for the documented exceptions that are stored anyway
 * (an unknown amenity label kept in {@code othrAmens}, a free-text floor, a minor descriptive value).
 * {@link #ignore} is a page that was fetched and is out of scope: it is stored as ignored.
 */
final class CompassPending {

    private static final Logger log = LoggerFactory.getLogger(CompassPending.class);

    private final String listingId;
    private final List<String> reasons = new ArrayList<>();
    private final List<String> ignored = new ArrayList<>();
    private String missingType;

    CompassPending(String listingId) {
        this.listingId = listingId;
    }

    void reject(String reason) {
        reasons.add(reason);
        log.warn("[PARSING_PENDING] {} — listing {}", reason, listingId);
    }

    /** Fetched, but not a listing we keep. Stored so the next run does not fetch it again. */
    void ignore(String reason) {
        ignored.add(reason);
        log.info("[PARSING_IGNORED] {} — listing {}", reason, listingId);
    }

    /** The page has listing JSON and no property type. Empty records are stored; a priced one is not. */
    void missingType(String reason) {
        this.missingType = reason;
        log.warn("[PARSING_PENDING] {} — listing {}", reason, listingId);
    }

    void note(String reason) {
        log.warn("[PARSING_PENDING] {} (stored anyway) — listing {}", reason, listingId);
    }

    boolean failed() {
        return !reasons.isEmpty();
    }

    List<String> reasons() {
        return List.copyOf(reasons);
    }

    List<String> ignored() {
        return List.copyOf(ignored);
    }

    String missingType() {
        return missingType;
    }
}
