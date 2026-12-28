package com.douglas.riggs.recipe;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;

/**
 * Position in the "newest first" list: the last recipe's created_at and id. Keyset pagination
 * (rather than offset) stays fast on deep pages and does not skip or repeat recipes when new
 * ones arrive. Encoded as an opaque string so clients do not depend on its shape.
 */
record RecipeCursor(Instant createdAt, long id) {

    String encode() {
        String raw = createdAt.toString() + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** @throws IllegalArgumentException if the text is not a cursor this class produced */
    static RecipeCursor decode(String encoded) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            int bar = raw.indexOf('|');
            if (bar < 0) {
                throw new IllegalArgumentException("malformed cursor");
            }
            return new RecipeCursor(Instant.parse(raw.substring(0, bar)), Long.parseLong(raw.substring(bar + 1)));
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid cursor", e);
        }
    }
}
