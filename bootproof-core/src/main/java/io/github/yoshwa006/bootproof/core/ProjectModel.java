package io.github.yoshwa006.bootproof.core;

import java.util.List;

/**
 * Everything a rule can look at.
 *
 * @param database the database, worked out from the project's Flyway SQL migrations
 * @param unreadable files that could not be read, with the reason
 */
public record ProjectModel(
        List<JavaSource> javaSources, List<ConfigDocument> config, DatabaseHistory database, List<String> unreadable) {

    public ProjectModel {
        javaSources = List.copyOf(javaSources);
        config = List.copyOf(config);
        unreadable = List.copyOf(unreadable);
    }
}
