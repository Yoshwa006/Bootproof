package io.github.yoshwa006.bootproof.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class ScannerTest {

    private static final ProjectModel EMPTY = new ProjectModel(List.of(), List.of(), DatabaseHistory.empty(), List.of());

    @Test
    void putsTheMostSeriousFindingFirst() {
        Scanner scanner = new Scanner(List.of(
                rule("A", () -> List.of(finding("A", Severity.LOW))),
                rule("B", () -> List.of(finding("B", Severity.HIGH)))));

        assertThat(scanner.scan(EMPTY)).extracting(Finding::ruleId).containsExactly("B", "A");
    }

    @Test
    void rejectsTwoRulesWithTheSameId() {
        assertThatThrownBy(() -> new Scanner(List.of(rule("A", List::of), rule("A", List::of))))
                .hasMessageContaining("A");
    }

    @Test
    void namesTheRuleThatBroke() {
        Scanner scanner = new Scanner(List.of(rule("A", () -> {
            throw new IllegalArgumentException("bug");
        })));

        assertThatThrownBy(() -> scanner.scan(EMPTY)).hasMessage("Rule A failed");
    }

    private static Finding finding(String id, Severity severity) {
        return new Finding(id, severity, Path.of("File.java"), 1, "message", "fix");
    }

    private static Rule rule(String id, Supplier<List<Finding>> result) {
        return new Rule() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public String title() {
                return id;
            }

            @Override
            public List<Finding> check(ProjectModel project) {
                return result.get();
            }
        };
    }
}
