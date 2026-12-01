package com.realestate.compass;

import com.scraper.flavor.cms.EnableCmsFlavor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** compass.com (United States) scraper: the cms flavor with the real-estate dialect. */
@SpringBootApplication
@EnableCmsFlavor
public class CompassScraperApplication {

    public static void main(String[] args) {
        SpringApplication.run(CompassScraperApplication.class, args);
    }
}
