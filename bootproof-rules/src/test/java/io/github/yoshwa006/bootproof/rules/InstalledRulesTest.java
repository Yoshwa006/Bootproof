package io.github.yoshwa006.bootproof.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.yoshwa006.bootproof.core.Rule;
import io.github.yoshwa006.bootproof.core.Scanner;
import org.junit.jupiter.api.Test;

class InstalledRulesTest {

    @Test
    void findsEveryRegisteredRule() {
        assertThat(Scanner.withInstalledRules(Rule.class.getClassLoader()).ruleCount()).isEqualTo(3);
    }
}
