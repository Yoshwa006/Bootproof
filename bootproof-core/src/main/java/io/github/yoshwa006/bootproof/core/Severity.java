package io.github.yoshwa006.bootproof.core;

/** How serious a finding is, from least to most serious. */
public enum Severity {
    LOW,
    MEDIUM,
    HIGH;

    public boolean isAtLeast(Severity other) {
        return compareTo(other) >= 0;
    }
}
