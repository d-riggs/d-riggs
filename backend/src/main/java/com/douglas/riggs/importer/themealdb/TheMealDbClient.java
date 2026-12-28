package com.douglas.riggs.importer.themealdb;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Thin HTTP layer over TheMealDB's JSON API: delays between calls, retries, and a stable return shape. */
@Component
public class TheMealDbClient {

    private static final Logger log = LoggerFactory.getLogger(TheMealDbClient.class);
    private static final int ATTEMPTS = 3;

    private final RestClient http;
    private final Duration delay;

    public TheMealDbClient(TheMealDbProperties props) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.http = RestClient.builder()
                .baseUrl(props.baseUrl() + "/" + props.apiKey())
                .requestFactory(factory)
                .build();
        this.delay = props.requestDelay();
    }

    /** All meals whose name starts with this letter. */
    public List<Map<String, String>> searchByLetter(String letter) {
        return meals("/search.php?f=" + letter);
    }

    public List<String> categoryNames() {
        return meals("/list.php?c=list").stream().map(m -> m.get("strCategory")).toList();
    }

    public List<String> mealIdsInCategory(String category) {
        return meals("/filter.php?c=" + category.replace(" ", "%20")).stream().map(m -> m.get("idMeal")).toList();
    }

    public Optional<Map<String, String>> lookup(String id) {
        return meals("/lookup.php?i=" + id).stream().findFirst();
    }

    /** The API wraps every list in {"meals": [...]}; the value is null (or a message string) when empty. */
    private List<Map<String, String>> meals(String path) {
        Map<String, Object> body = get(path);
        List<Map<String, String>> result = new ArrayList<>();
        if (body != null && body.get("meals") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    Map<String, String> row = new LinkedHashMap<>();
                    map.forEach((k, v) -> row.put(String.valueOf(k), v == null ? null : String.valueOf(v)));
                    result.add(row);
                }
            }
        }
        return result;
    }

    private Map<String, Object> get(String path) {
        RestClientException last = null;
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            sleep(delay.multipliedBy(attempt)); // polite pause, longer on each retry
            try {
                return http.get().uri(path).retrieve().body(new ParameterizedTypeReference<Map<String, Object>>() {
                });
            } catch (RestClientException e) {
                last = e;
                log.warn("TheMealDB request {} failed (attempt {}/{}): {}", path, attempt, ATTEMPTS, e.getMessage());
            }
        }
        throw last;
    }

    private static void sleep(Duration d) {
        if (d.isZero() || d.isNegative()) {
            return;
        }
        try {
            Thread.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting between requests", e);
        }
    }
}
