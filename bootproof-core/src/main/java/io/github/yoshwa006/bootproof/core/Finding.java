package io.github.yoshwa006.bootproof.core;

import java.nio.file.Path;
import java.util.Objects;

/**
 * One problem found in the scanned project.
 *
 * @param ruleId the rule that found it, such as {@code BP-039}
 * @param file path relative to the project folder
 * @param line line number, starting at 1
 * @param message what is wrong; must never contain a secret value
 * @param fix how to fix it
 */
public record Finding(String ruleId, Severity severity, Path file, int line, String message, String fix) {

    public Finding {
        Objects.requireNonNull(ruleId, "ruleId");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(fix, "fix");
    }
}
