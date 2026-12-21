package io.github.yoshwa006.bootproof.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.core.Severity;
import io.github.yoshwa006.bootproof.testkit.RuleTester;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HardcodedSecretRuleTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "spring.datasource.password=fake-value",
        "app.jwt-secret=fake-value",
        "payment.apiKey=fake-value",
        "spring.security.user.password={noop}fake-value"
    })
    void reportsSecretsWithoutPrintingThem(String line) {
        List<Finding> findings = scan("application.properties", line);

        assertThat(findings).extracting(Finding::severity).containsExactly(Severity.HIGH);
        assertThat(findings.toString()).doesNotContain("fake-value");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "spring.datasource.password=${DB_PASSWORD}",
        "spring.datasource.password=${DB_PASSWORD:}",
        "spring.datasource.password=",
        "spring.datasource.password=ENC(abc)",
        "spring.security.user.password={bcrypt}abc",
        "app.reset-password=/account/reset",
        "app.password-length=12"
    })
    void acceptsSafeValues(String line) {
        assertThat(scan("application.properties", line)).isEmpty();
    }

    @Test
    void reportsAFallbackValueAsMedium() {
        assertThat(scan("application.yml", "db.password: ${DB_PASSWORD:fake-value}"))
                .extracting(Finding::severity)
                .containsExactly(Severity.MEDIUM);
    }

    @Test
    void reportsDevelopmentConfigAsLow() {
        assertThat(scan("application-local.yml", "db.password: fake-value"))
                .extracting(Finding::severity)
                .containsExactly(Severity.LOW);
    }

    private static List<Finding> scan(String file, String text) {
        return RuleTester.of(new HardcodedSecretRule()).config(file, text).scan();
    }
}
