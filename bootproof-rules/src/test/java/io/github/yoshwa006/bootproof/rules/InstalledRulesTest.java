package io.github.yoshwa006.bootproof.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.yoshwa006.bootproof.core.Rule;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ServiceLoader;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class InstalledRulesTest {

    @Test
    void everyRuleIsRegistered() throws IOException, URISyntaxException {
        Path classes = Path.of(HardcodedSecretRule.class.getResource("HardcodedSecretRule.class").toURI());
        List<String> written;
        try (Stream<Path> files = Files.list(classes.getParent())) {
            written = files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith("Rule.class"))
                    .map(name -> name.replace(".class", ""))
                    .toList();
        }

        List<String> registered = ServiceLoader.load(Rule.class).stream()
                .map(rule -> rule.type().getSimpleName())
                .toList();

        assertThat(registered).containsExactlyInAnyOrderElementsOf(written);
    }
}
