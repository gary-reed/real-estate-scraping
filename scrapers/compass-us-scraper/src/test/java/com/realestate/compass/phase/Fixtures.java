package com.realestate.compass.phase;

import com.scraper.commons.core.domain.Work;
import com.scraper.commons.core.domain.WorkResult;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Saved pages (src/test/resources/fixtures, see its README) wrapped as engine results. */
final class Fixtures {

    static final String ALIAS = "compass-us";

    private static final Pattern FILE_ID = Pattern.compile("-(\\d{15,22})\\.html$");

    private Fixtures() {}

    static String read(String name) {
        try (InputStream in = Fixtures.class.getResourceAsStream("/fixtures/" + name)) {
            if (in == null) {
                throw new IllegalArgumentException("fixture not found: " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A saved detail page as Phase 3 receives it: the detail URL and the prefixed listing id. */
    static WorkResult detail(String fileName) {
        Matcher id = FILE_ID.matcher(fileName);
        String rawId = id.find() ? id.group(1) : "1111111111111111111";
        return detail(read(fileName), rawId, 200);
    }

    static WorkResult detail(String content, String rawId, int status) {
        Work work = Work.builder(CompassPhase3.detailUrl("Some-Address-Oklahoma-City-OK-73112", rawId))
                .property("listingId", ALIAS + rawId)
                .build();
        return WorkResult.success(work, content, status, Duration.ZERO, "test");
    }

    static WorkResult page(String url, String content, int status) {
        return WorkResult.success(new Work(url), content, status, Duration.ZERO, "test");
    }
}
