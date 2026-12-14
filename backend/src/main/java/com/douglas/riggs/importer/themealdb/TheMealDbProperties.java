package com.douglas.riggs.importer.themealdb;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for the TheMealDB importer ({@code import.themealdb.*}).
 *
 * @param apiKey       the free development key is "1". TheMealDB asks public/production
 *                     services to use a paid key; see docs/PLAN.md section 4a.
 * @param requestDelay pause before each request. Their pages state no numeric rate limit,
 *                     so we stay polite.
 */
@ConfigurationProperties("import.themealdb")
public record TheMealDbProperties(
        @DefaultValue("https://www.themealdb.com/api/json/v1") String baseUrl,
        @DefaultValue("1") String apiKey,
        @DefaultValue("250ms") Duration requestDelay) {
}
