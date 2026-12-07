package com.stockflow.common.util;

import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;

public final class SlugUtils {

    private SlugUtils() {
    }

    public static String generateUniqueSlug(String name, Predicate<String> existsBySlug) {
        String base = name.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (base.isEmpty()) {
            base = "org";
        }
        if (base.length() > 85) {
            base = base.substring(0, 85);
        }
        String candidate = base;
        int attempt = 0;
        while (existsBySlug.test(candidate)) {
            attempt++;
            String suffix = UUID.randomUUID().toString().substring(0, 6);
            candidate = attempt > 10
                    ? "org-" + UUID.randomUUID().toString().substring(0, 12)
                    : base + "-" + suffix;
        }
        return candidate;
    }
}
