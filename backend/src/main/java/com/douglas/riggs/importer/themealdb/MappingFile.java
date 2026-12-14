package com.douglas.riggs.importer.themealdb;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the simple {@code Key = value, value} mapping files in {@code import/themealdb/}.
 * (Not {@code .properties}, because keys like "Saudi Arabia" would need escaping.)
 * Keys are matched case-insensitively.
 */
final class MappingFile {

    private MappingFile() {
    }

    static Map<String, List<String>> read(String classpathResource) {
        try (InputStream in = MappingFile.class.getClassLoader().getResourceAsStream(classpathResource)) {
            if (in == null) {
                throw new IllegalStateException("Missing mapping file on classpath: " + classpathResource);
            }
            return parse(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Map<String, List<String>> parse(BufferedReader reader) throws IOException {
        Map<String, List<String>> map = new LinkedHashMap<>();
        String line;
        while ((line = reader.readLine()) != null) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq < 0) {
                throw new IllegalStateException("Bad mapping line (no '='): " + line);
            }
            String key = trimmed.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            List<String> values = Arrays.stream(trimmed.substring(eq + 1).split(","))
                    .map(String::trim).filter(s -> !s.isEmpty()).toList();
            if (map.put(key, values) != null) {
                throw new IllegalStateException("Duplicate mapping key: " + key);
            }
        }
        return map;
    }
}
