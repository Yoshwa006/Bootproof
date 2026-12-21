package io.github.yoshwa006.bootproof.testkit;

import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.core.ProjectModel;
import io.github.yoshwa006.bootproof.core.ProjectReader;
import io.github.yoshwa006.bootproof.core.Rule;
import io.github.yoshwa006.bootproof.core.Scanner;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Tests one rule against a small made-up project.
 *
 * <pre>{@code
 * List<Finding> findings = RuleTester.of(new MyRule())
 *         .java("Client.java", "class Client {}")
 *         .config("application.yml", "server.port: 8080")
 *         .scan();
 * }</pre>
 */
public final class RuleTester {

    private final Rule rule;
    private final Map<String, String> files = new LinkedHashMap<>();

    private RuleTester(Rule rule) {
        this.rule = rule;
    }

    public static RuleTester of(Rule rule) {
        return new RuleTester(rule);
    }

    public RuleTester java(String name, String code) {
        files.put("java/" + name, code);
        return this;
    }

    public RuleTester config(String name, String text) {
        files.put("resources/" + name, text);
        return this;
    }

    /** Runs the rule. Fails if a test file can't be read, so a typo can't look like a clean result. */
    public List<Finding> scan() {
        try {
            Path folder = Files.createTempDirectory("bootproof");
            try {
                for (Map.Entry<String, String> file : files.entrySet()) {
                    Path path = folder.resolve(file.getKey());
                    Files.createDirectories(path.getParent());
                    Files.writeString(path, file.getValue());
                }
                ProjectModel project = new ProjectReader(folder)
                        .read(List.of(folder.resolve("java")), List.of(folder.resolve("resources")));
                if (!project.unreadable().isEmpty()) {
                    throw new IllegalArgumentException("Unreadable test files: " + project.unreadable());
                }
                return new Scanner(List.of(rule)).scan(project);
            } finally {
                delete(folder);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void delete(Path folder) throws IOException {
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
