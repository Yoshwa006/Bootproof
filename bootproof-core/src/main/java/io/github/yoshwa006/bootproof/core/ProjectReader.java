package io.github.yoshwa006.bootproof.core;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.yaml.snakeyaml.error.YAMLException;

/** Reads a project's Java files, Spring config and Flyway migrations into a {@link ProjectModel}. */
public final class ProjectReader {

    private final Path projectFolder;

    public ProjectReader(Path projectFolder) {
        this.projectFolder = projectFolder.toAbsolutePath().normalize();
    }

    /** Reads the given folders. Folders that don't exist are skipped. */
    public ProjectModel read(List<Path> javaFolders, List<Path> resourceFolders) throws IOException {
        List<JavaSource> javaSources = new ArrayList<>();
        List<ConfigDocument> config = new ArrayList<>();
        List<String> unreadable = new ArrayList<>();

        ParserConfiguration settings = new ParserConfiguration();
        settings.setLanguageLevel(ParserConfiguration.LanguageLevel.BLEEDING_EDGE);
        JavaParser parser = new JavaParser(settings);
        for (Path file : files(javaFolders)) {
            if (!file.toString().endsWith(".java")) {
                continue;
            }
            ParseResult<CompilationUnit> result = parser.parse(file);
            if (result.isSuccessful() && result.getResult().isPresent()) {
                javaSources.add(new JavaSource(relative(file), result.getResult().get()));
            } else {
                unreadable.add(relative(file) + ": not valid Java, or newer than the parser supports");
            }
        }

        List<Path> resources = files(resourceFolders);
        for (Path file : resources) {
            if (!ConfigReader.isConfigFile(file)) {
                continue;
            }
            try {
                config.addAll(ConfigReader.read(file, relative(file)));
            } catch (YAMLException | IllegalArgumentException | IOException e) {
                // Only the type is reported: the parser's message can quote a line that holds a secret.
                unreadable.add(relative(file) + ": invalid config file (" + e.getClass().getSimpleName() + ")");
            }
        }
        DatabaseHistory database = DatabaseHistory.empty();
        if (javaSources.stream().noneMatch(ProjectReader::isJavaMigration)) {
            database = MigrationReader.read(resources, this::relative, unreadable);
        } else {
            unreadable.add("Java migrations can't be followed yet, so database checks were skipped");
        }
        return new ProjectModel(javaSources, config, database, unreadable);
    }

    private static boolean isJavaMigration(JavaSource source) {
        return source.imports("org.flywaydb.core.api.migration.BaseJavaMigration")
                || source.imports("org.flywaydb.core.api.migration.JavaMigration");
    }

    private static List<Path> files(List<Path> folders) throws IOException {
        List<Path> files = new ArrayList<>();
        for (Path folder : folders) {
            Path absolute = folder.toAbsolutePath().normalize();
            if (Files.isDirectory(absolute)) {
                try (Stream<Path> paths = Files.walk(absolute)) {
                    paths.filter(Files::isRegularFile).forEach(files::add);
                }
            }
        }
        return files.stream().distinct().sorted().toList();
    }

    private Path relative(Path file) {
        return file.startsWith(projectFolder) ? projectFolder.relativize(file) : file;
    }
}
