package io.github.yoshwa006.bootproof.core;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.yoshwa006.bootproof.core.ConfigDocument.Entry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectReaderTest {

    @TempDir
    Path folder;

    @Test
    void readsYamlWithLinesListsAndProfiles() throws IOException {
        write("application.yml", "server:\n  port: 8080\nnames:\n  - a\n  - b\n---\n"
                + "spring.config.activate.on-profile: prod\nserver.port: 80\n");

        List<ConfigDocument> config = read().config();

        assertThat(config).hasSize(2);
        assertThat(config.get(0).entries())
                .containsExactly(new Entry("server.port", "8080", 2), new Entry("names[0]", "a", 4),
                        new Entry("names[1]", "b", 5));
        assertThat(config.get(0).profile()).isEmpty();
        assertThat(config.get(1).profile()).isEqualTo("prod");
    }

    @Test
    void readsPropertiesWithCommentsAndContinuedLines() throws IOException {
        write("application-dev.properties", "# comment\n\na.b = one,\\\n  two\nc:three\n#---\nd=4");

        List<ConfigDocument> config = read().config();

        assertThat(config).hasSize(2);
        assertThat(config.get(0).entries())
                .containsExactly(new Entry("a.b", "one,two", 3), new Entry("c", "three", 5));
        assertThat(config.get(0).isDevelopmentOnly()).isTrue();
        assertThat(config.get(1).entries()).containsExactly(new Entry("d", "4", 7));
    }

    @Test
    void findsSettingsWhateverTheirSpelling() throws IOException {
        write("application.properties", "my-app.readTimeout=5");

        assertThat(read().config().get(0).find("my-app.read-timeout")).hasSize(1);
    }

    @Test
    void readsModernJava() throws IOException {
        write("Modern.java", "record Modern(Object o) { int size() { return switch (o) {"
                + " case String s when s.isEmpty() -> 0; case Point(int x, var y) -> x; default -> 1; }; } }"
                + " record Point(int x, int y) {}");

        ProjectModel project = read();

        assertThat(project.unreadable()).isEmpty();
        assertThat(project.javaSources()).hasSize(1);
    }

    @Test
    void ignoresOtherResourceFiles() throws IOException {
        write("messages.properties", "label.password=Password");

        assertThat(read().config()).isEmpty();
    }

    @Test
    void reportsUnreadableFilesWithoutQuotingThem() throws IOException {
        write("application.yml", "password: 'hidden-value\nother: [");
        write("Broken.java", "class Broken {");

        ProjectModel project = read();

        assertThat(project.unreadable()).hasSize(2);
        assertThat(project.unreadable().toString()).doesNotContain("hidden-value");
    }

    private void write(String name, String text) throws IOException {
        Files.writeString(folder.resolve(name), text);
    }

    private ProjectModel read() throws IOException {
        return new ProjectReader(folder).read(List.of(folder), List.of(folder, folder.resolve("missing")));
    }
}
