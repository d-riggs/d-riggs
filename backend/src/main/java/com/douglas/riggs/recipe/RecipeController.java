package com.douglas.riggs.recipe;

import java.time.Duration;
import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The public, read-only recipe API. No login needed. */
@RestController
@RequestMapping("/api")
class RecipeController {

    private final RecipeService service;

    RecipeController(RecipeService service) {
        this.service = service;
    }

    /**
     * Newest recipes first. Filters take lookup codes, either repeated ({@code cuisine=italian&cuisine=greek})
     * or comma-separated ({@code cuisine=italian,greek}). Pass the previous page's {@code nextCursor} as
     * {@code cursor} to get the next page.
     */
    @GetMapping("/recipes")
    RecipePage list(
            @RequestParam(required = false) List<String> cuisine,
            @RequestParam(required = false) List<String> protein,
            @RequestParam(required = false) List<String> diet,
            @RequestParam(required = false) List<String> tag,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        return service.list(cuisine, protein, diet, tag, cursor, limit);
    }

    @GetMapping("/recipes/{slug}")
    RecipeDetail detail(@PathVariable String slug) {
        return service.detail(slug).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "recipe not found"));
    }

    /**
     * Most viewed recipes. {@code window} is today, week (default), month, year or all.
     * AI-generated recipes are not ranked.
     */
    @GetMapping("/popular-recipes")
    List<RecipeSummary> popular(@RequestParam(required = false) String window, @RequestParam(required = false) Integer limit) {
        return service.popular(window, limit);
    }

    /**
     * Call once when a recipe page is opened. Always answers 204 for a real recipe, whether or not the
     * view was counted (bots and repeat views within 30 minutes are not), so clients cannot probe the rules.
     */
    @PostMapping("/recipes/{slug}/views")
    ResponseEntity<Void> view(@PathVariable String slug, HttpServletRequest request,
            @RequestHeader(value = "User-Agent", required = false) String userAgent) {
        if (!service.recordView(slug, request.getRemoteAddr(), userAgent)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "recipe not found");
        }
        return ResponseEntity.noContent().build();
    }

    /** The values the filter UI can offer, with recipe counts. Changes rarely, so it may be cached briefly. */
    @GetMapping("/lookups")
    ResponseEntity<Lookups> lookups() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
                .body(service.lookups());
    }
}
