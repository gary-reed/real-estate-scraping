package com.realestate.compass.phase;

import com.fasterxml.jackson.databind.JsonNode;
import com.realestate.dialect.model.RealEstateMedia;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The listing's {@code media} and {@code visualAssets}.
 * <ul>
 *   <li>{@code media[]}: {@code {category, originalUrl, thumbnailUrl, width, height, description}}, in
 *       gallery order (the first is the main photo). Category 0 is a photo, category 1 a photo with a
 *       generated caption; both are gallery photos. The CDN serves every photo in fixed renditions of the
 *       same path: {@code /m/<sha256>/origin.jpg} (the upload, what {@code originalUrl} gives), and the sizes
 *       the pages use, {@code 165x165} (the JSON thumbnail), {@code 373x280}, {@code 414x276},
 *       {@code 640x480}, {@code 900x600}, {@code 1290x860}. Full image = {@code originalUrl}; thumbnail =
 *       the same path with {@code 414x276.jpg} (the size closest to 400x300 that the detail page serves).
 *       File key = the path segment before the file name (the sha256, or the uuid of {@code /m/0/<uuid>/}
 *       on Compass's own manual listings). Caption = {@code description}.</li>
 *   <li>{@code visualAssets[]}: category 3 = a 3D tour ({@code my.matterport.com}); a YouTube or Vimeo
 *       link is kept as the video. The MLS "Virtual Tour URL Unbranded" field is the fallback tour
 *       (Phase 3 passes it).</li>
 * </ul>
 * No floor plan was seen in the samples ({@code props.shouldShowFloorplans} false on all of them).
 */
final class CompassMediaParser {

    private static final Logger log = LoggerFactory.getLogger(CompassMediaParser.class);

    static final int PHOTO = 0, PHOTO_CAPTIONED = 1, TOUR = 3;
    static final String THUMB_SIZE = "414x276.jpg";

    private static final Pattern ORIGIN = Pattern.compile("^(https://[^?#]+/)origin\\.[A-Za-z]{3,4}$");
    private static final Pattern FILE_KEY = Pattern.compile("/([^/]+)/[^/]+$");

    private CompassMediaParser() {}

    static RealEstateMedia parse(JsonNode listing, String fallbackTourUrl, String listingId) {
        RealEstateMedia media = new RealEstateMedia();
        Set<String> seen = new HashSet<>();
        int photos = 0;
        JsonNode items = listing.path("media");
        if (items.isArray()) {
            for (JsonNode item : items) {
                int category = item.path("category").asInt(-1);
                String url = url(CompassPage.text(item, "originalUrl"));
                if (url == null) {
                    continue;
                }
                if (category != PHOTO && category != PHOTO_CAPTIONED) {
                    log.debug("[PARSING_PENDING] Media category {} skipped on listing {}: {}", category, listingId, url);
                    continue;
                }
                String key = fileKey(url);
                if (key == null || !seen.add(key)) {
                    continue;
                }
                String caption = CompassPage.text(item, "description");
                media.addImageUrl(url, key, caption);
                String thumb = thumbnail(url);
                if (thumb != null) {
                    media.addThumbImageUrl(thumb, key, caption);
                }
                photos++;
            }
        }
        JsonNode assets = listing.path("visualAssets");
        if (assets.isArray()) {
            for (JsonNode asset : assets) {
                String url = url(CompassPage.text(asset, "originalUrl"));
                if (url == null) {
                    continue;
                }
                if (isVideo(url)) {
                    if (media.getVideoUrl() == null) media.setVideoUrl(url);
                } else if (asset.path("category").asInt(-1) == TOUR) {
                    if (media.getVirtualTourUrl() == null) media.setVirtualTourUrl(url);
                } else {
                    log.debug("[PARSING_PENDING] Visual asset category {} skipped on listing {}: {}",
                            asset.path("category").asInt(-1), listingId, url);
                }
            }
        }
        String fallback = url(fallbackTourUrl);
        if (fallback != null) {
            if (isVideo(fallback)) {
                if (media.getVideoUrl() == null) media.setVideoUrl(fallback);
            } else if (media.getVirtualTourUrl() == null) {
                media.setVirtualTourUrl(fallback);
            }
        }
        if (photos > 0) {
            media.setMediaCount(photos);
        }
        return media;
    }

    /** The 414x276 rendition of an {@code .../origin.jpg} photo; null for any other URL shape. */
    static String thumbnail(String originalUrl) {
        Matcher matcher = ORIGIN.matcher(originalUrl);
        return matcher.matches() ? matcher.group(1) + THUMB_SIZE : null;
    }

    static String fileKey(String url) {
        Matcher matcher = FILE_KEY.matcher(url.replaceFirst("[?#].*$", ""));
        return matcher.find() ? matcher.group(1) : null;
    }

    private static boolean isVideo(String url) {
        String lower = url.toLowerCase();
        return lower.contains("youtube.com/") || lower.contains("youtu.be/") || lower.contains("vimeo.com/");
    }

    private static String url(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("//")) {
            trimmed = "https:" + trimmed;
        }
        return trimmed.startsWith("http") ? trimmed.replace(" ", "%20") : null;
    }
}
