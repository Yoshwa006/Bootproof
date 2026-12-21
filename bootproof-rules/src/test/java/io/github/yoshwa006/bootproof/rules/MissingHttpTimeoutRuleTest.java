package io.github.yoshwa006.bootproof.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.testkit.RuleTester;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MissingHttpTimeoutRuleTest {

    private static final String IMPORTS = "import org.springframework.web.client.*;"
            + "import org.springframework.web.reactive.function.client.WebClient;\n";

    @ParameterizedTest
    @ValueSource(strings = {
        "RestTemplate client = new RestTemplate();",
        "RestClient client = RestClient.create();",
        "RestClient client = RestClient.create(\"https://example.com\");",
        "RestClient client = RestClient.builder().baseUrl(\"https://example.com\").build();",
        "WebClient client = WebClient.create();",
        "WebClient client = WebClient.builder().build();"
    })
    void reportsClientsWithNoTimeout(String field) {
        List<Finding> findings = scan(field);

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).line()).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "RestTemplate client = new RestTemplate(factory());",
        "RestTemplate client() { RestTemplate t = new RestTemplate(); t.setRequestFactory(factory()); return t; }",
        "RestTemplate client; Client() { this.client = new RestTemplate(); client.setRequestFactory(factory()); }",
        "RestClient client = RestClient.builder().requestFactory(factory()).build();",
        "RestClient client(RestClient.Builder builder) { return builder.build(); }",
        "WebClient client = WebClient.builder().clientConnector(connector()).build();",
        "Object call() { return WebClient.create().get().retrieve().bodyToMono(String.class).timeout(LIMIT); }"
    })
    void acceptsClientsThatMayHaveATimeout(String member) {
        assertThat(scan(member)).isEmpty();
    }

    @Test
    void ignoresOtherClassesWithTheSameName() {
        assertThat(RuleTester.of(new MissingHttpTimeoutRule())
                        .java("Client.java", "import com.example.RestTemplate;\nclass Client { Object o = new RestTemplate(); }")
                        .scan())
                .isEmpty();
    }

    private static List<Finding> scan(String member) {
        return RuleTester.of(new MissingHttpTimeoutRule())
                .java("Client.java", IMPORTS + "class Client {\n" + member + "\n}")
                .scan();
    }
}
