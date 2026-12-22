package com.techpath.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

public class CareerCatalog {

    public static final List<CareerProfile> ENTRY_LEVEL_CAREERS = load();

    private static List<CareerProfile> load() {
        try (var source = CareerCatalog.class.getResourceAsStream("/career-catalog.json")) {
            return List.of(new ObjectMapper().readValue(source, CareerProfile[].class));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not load career-catalog.json", ex);
        }
    }

    public static boolean isAllowedCareer(String title) {
        return ENTRY_LEVEL_CAREERS.stream()
                .anyMatch(c -> c.title().equals(title));
    }

    public static CareerProfile getByTitle(String title) {
        return ENTRY_LEVEL_CAREERS.stream()
                .filter(c -> c.title().equals(title))
                .findFirst()
                .orElseThrow();
    }
}

