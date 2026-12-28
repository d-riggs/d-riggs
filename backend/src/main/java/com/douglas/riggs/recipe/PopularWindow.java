package com.douglas.riggs.recipe;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;

/** The time windows for "popular". Days are UTC and include today: "week" is today plus the 6 days before. */
enum PopularWindow {
    TODAY(1), WEEK(7), MONTH(30), YEAR(365), ALL(0);

    private final int days;

    PopularWindow(int days) {
        this.days = days;
    }

    /** First day included, or null for all time. */
    LocalDate since(LocalDate today) {
        return days == 0 ? null : today.minusDays(days - 1L);
    }

    /** null or blank means WEEK; an unknown name is empty. */
    static Optional<PopularWindow> parse(String text) {
        if (text == null || text.isBlank()) {
            return Optional.of(WEEK);
        }
        try {
            return Optional.of(valueOf(text.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
