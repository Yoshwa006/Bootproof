package io.github.yoshwa006.bootproof.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.ServiceLoader;
import java.util.Set;

/** Runs rules against a project. */
public final class Scanner {

    private static final Comparator<Finding> MOST_SERIOUS_FIRST = Comparator.comparing(Finding::severity)
            .reversed()
            .thenComparing(finding -> finding.file().toString())
            .thenComparingInt(Finding::line)
            .thenComparing(Finding::ruleId);

    private final List<Rule> rules;

    public Scanner(List<Rule> rules) {
        Set<String> ids = new HashSet<>();
        for (Rule rule : rules) {
            if (!ids.add(rule.id())) {
                throw new IllegalArgumentException("Two rules use the id " + rule.id());
            }
        }
        this.rules = List.copyOf(rules);
    }

    /** Uses every rule on the class path, including a company's own rules. */
    public static Scanner withInstalledRules(ClassLoader classLoader) {
        List<Rule> rules = new ArrayList<>();
        ServiceLoader.load(Rule.class, classLoader).forEach(rules::add);
        return new Scanner(rules);
    }

    public int ruleCount() {
        return rules.size();
    }

    /** Returns findings, most serious first. A broken rule stops the scan, so it can't hide problems. */
    public List<Finding> scan(ProjectModel project) {
        List<Finding> findings = new ArrayList<>();
        for (Rule rule : rules) {
            try {
                findings.addAll(rule.check(project));
            } catch (RuntimeException e) {
                throw new IllegalStateException("Rule " + rule.id() + " failed", e);
            }
        }
        findings.sort(MOST_SERIOUS_FIRST);
        return List.copyOf(findings);
    }
}
