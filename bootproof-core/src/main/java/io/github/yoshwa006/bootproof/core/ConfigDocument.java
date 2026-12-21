package io.github.yoshwa006.bootproof.core;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One Spring config document. A file holds several when they are separated by {@code ---}.
 *
 * @param file path relative to the project folder
 * @param profile the profile it applies to, or an empty string for every profile
 */
public record ConfigDocument(Path file, String profile, List<Entry> entries) {

    private static final Set<String> DEVELOPMENT_PROFILES =
            Set.of("dev", "development", "local", "test", "testing", "it");

    /** One setting. List items have keys such as {@code my.list[0]}. */
    public record Entry(String key, String value, int line) {

        /** The key in lower case without dashes or underscores, because Spring treats those spellings alike. */
        public String normalizedKey() {
            return normalize(key);
        }
    }

    public ConfigDocument {
        entries = List.copyOf(entries);
    }

    /** Finds a setting, including every item when it is written as a list. */
    public List<Entry> find(String key) {
        String wanted = normalize(key);
        return entries.stream()
                .filter(entry -> {
                    String actual = entry.normalizedKey();
                    return actual.equals(wanted) || actual.startsWith(wanted + "[");
                })
                .toList();
    }

    /** True if this document only applies to a developer's machine or to tests. */
    public boolean isDevelopmentOnly() {
        return DEVELOPMENT_PROFILES.contains(profile.toLowerCase(Locale.ROOT));
    }

    private static String normalize(String key) {
        return key.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
    }
}
