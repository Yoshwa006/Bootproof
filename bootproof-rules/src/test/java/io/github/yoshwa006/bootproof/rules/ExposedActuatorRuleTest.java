package io.github.yoshwa006.bootproof.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.core.Severity;
import io.github.yoshwa006.bootproof.testkit.RuleTester;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExposedActuatorRuleTest {

    private static final String INCLUDE = "management.endpoints.web.exposure.include";
    private static final String EXCLUDE = "management.endpoints.web.exposure.exclude";

    @Test
    void reportsAWildcard() {
        List<Finding> findings = tester().config("application.yml",
                "management:\n  endpoints:\n    web:\n      exposure:\n        include: '*'").scan();

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).severity()).isEqualTo(Severity.HIGH);
        assertThat(findings.get(0).line()).isEqualTo(5);
        assertThat(findings.get(0).message()).contains("env", "heapdump").doesNotContain("shutdown");
    }

    @Test
    void reportsNamedEndpointsInAYamlList() {
        List<Finding> findings = tester().config("application.yml", INCLUDE + ":\n  - health\n  - env").scan();

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains(": env.");
    }

    @Test
    void acceptsSafeEndpoints() {
        assertThat(tester().config("application.properties", INCLUDE + "=health,info,prometheus").scan()).isEmpty();
    }

    @Test
    void usesTheSharedExcludeSettingForAProfile() {
        assertThat(tester()
                        .config("application.properties", EXCLUDE + "=env")
                        .config("application-prod.properties", INCLUDE + "=health,env")
                        .scan())
                .isEmpty();
    }

    @Test
    void ignoresDevelopmentProfiles() {
        assertThat(tester().config("application-dev.properties", INCLUDE + "=*").scan()).isEmpty();
    }

    @Test
    void isLessSureWhenTheCodeMayProtectTheEndpoints() {
        List<Finding> findings = tester()
                .config("application.properties", INCLUDE + "=*")
                .java("Security.java", "class Security { String path = \"/actuator/**\"; }")
                .scan();

        assertThat(findings).extracting(Finding::severity).containsExactly(Severity.LOW);
    }

    private static RuleTester tester() {
        return RuleTester.of(new ExposedActuatorRule());
    }
}
