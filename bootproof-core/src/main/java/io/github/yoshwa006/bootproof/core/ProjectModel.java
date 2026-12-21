package io.github.yoshwa006.bootproof.core;

import java.util.List;

/**
 * Everything a rule can look at.
 *
 * @param unreadable files that could not be read, with the reason
 */
public record ProjectModel(List<JavaSource> javaSources, List<ConfigDocument> config, List<String> unreadable) {

    public ProjectModel {
        javaSources = List.copyOf(javaSources);
        config = List.copyOf(config);
        unreadable = List.copyOf(unreadable);
    }
}
