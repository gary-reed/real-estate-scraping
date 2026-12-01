package com.realestate.compass.phase;

import com.realestate.dialect.model.RealEstateMedia;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CompassMediaParserTest {

    private static final String HASH = "512c0555cbaddb92f7c303b671f8e04a11c72254a11f22251879f6f526bad2a3";

    private RealEstateMedia media(String fixture) {
        return CompassMediaParser.parse(CompassPage.listing(Fixtures.read(fixture)), null, "test");
    }

    @Test
    void photosComeWithA414x276ThumbOfTheSameFile() {
        RealEstateMedia media = media(CompassPhase3Test.HOUSE);

        assertEquals(2, media.getImagesArray().size());
        assertEquals(2, media.getThumbImagesArray().size());
        assertEquals(2, media.getMediaCount());
        assertEquals("https://www.compass.com/m/" + HASH + "/origin.jpg", media.getImagesArray().get(0).getUrl());
        assertEquals("https://www.compass.com/m/" + HASH + "/414x276.jpg", media.getThumbImagesArray().get(0).getUrl());
        for (int i = 0; i < 2; i++) {
            assertEquals(media.getImagesArray().get(i).getFileKey(), media.getThumbImagesArray().get(i).getFileKey());
        }
        assertEquals(HASH, media.getImagesArray().get(0).getFileKey());
        assertEquals("https://my.matterport.com/show/?m=GXGbNAenogG&play=1", media.getVirtualTourUrl());
        assertNull(media.getVideoUrl());
        assertNull(media.getFloorplanUrl());
    }

    @Test
    void captionsAreKept() {
        RealEstateMedia media = media(CompassPhase3Test.CONDO);
        assertEquals("Welcome Home!", media.getImagesArray().get(0).getCaption());
        assertEquals("Welcome Home!", media.getThumbImagesArray().get(0).getCaption());
    }

    @Test
    void manualListingsUseTheUuidAsFileKey() {
        RealEstateMedia media = media(CompassPhase3Test.COMING_SOON);
        assertEquals("ce1f1f5e-7f0a-4343-8ae7-609c053909bf", media.getImagesArray().get(0).getFileKey());
        assertEquals("https://www.compass.com/m/0/ce1f1f5e-7f0a-4343-8ae7-609c053909bf/414x276.jpg",
                media.getThumbImagesArray().get(0).getUrl());
    }

    @Test
    void fallbackTourAndVideoLinks() {
        RealEstateMedia tour = CompassMediaParser.parse(CompassPage.listing(Fixtures.read(CompassPhase3Test.CONDO)),
                "https://www.tourfactory.com/idxr3246454", "test");
        assertEquals("https://www.tourfactory.com/idxr3246454", tour.getVirtualTourUrl());
        RealEstateMedia video = CompassMediaParser.parse(CompassPage.listing(Fixtures.read(CompassPhase3Test.CONDO)),
                "https://www.youtube.com/watch?v=abcdefghijk", "test");
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", video.getVideoUrl());
        assertNull(video.getVirtualTourUrl());
    }

    @Test
    void thumbnailOnlyForOriginUrls() {
        assertNull(CompassMediaParser.thumbnail("https://www.compass.com/m/" + HASH + "/165x165.jpg"));
        assertEquals("abc", CompassMediaParser.fileKey("https://x.example/m/abc/origin.jpg?v=1"));
    }
}
