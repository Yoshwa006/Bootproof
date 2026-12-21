package io.github.yoshwa006.bootproof.core;

import io.github.yoshwa006.bootproof.core.ConfigDocument.Entry;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/** Reads Spring config files and keeps the line number of every setting. */
final class ConfigReader {

    private static final Pattern FILE_NAME =
            Pattern.compile("(?:application|bootstrap)(?:-(.+))?\\.(properties|ya?ml)");

    private ConfigReader() {}

    static boolean isConfigFile(Path file) {
        return FILE_NAME.matcher(file.getFileName().toString()).matches();
    }

    static List<ConfigDocument> read(Path file, Path relativeFile) throws IOException {
        Matcher name = FILE_NAME.matcher(file.getFileName().toString());
        if (!name.matches()) {
            throw new IllegalArgumentException("Not a Spring config file: " + file);
        }
        String text = Files.readString(file);
        List<List<Entry>> documents = name.group(2).equals("properties") ? readProperties(text) : readYaml(text);

        List<ConfigDocument> result = new ArrayList<>();
        for (List<Entry> entries : documents) {
            result.add(new ConfigDocument(relativeFile, profile(name.group(1), entries), entries));
        }
        return result;
    }

    private static String profile(String fromFileName, List<Entry> entries) {
        for (Entry entry : entries) {
            if (entry.key().equals("spring.config.activate.on-profile") || entry.key().equals("spring.profiles")) {
                return entry.value();
            }
        }
        return fromFileName == null ? "" : fromFileName;
    }

    private static List<List<Entry>> readYaml(String text) {
        List<List<Entry>> documents = new ArrayList<>();
        for (Node root : new Yaml().composeAll(new StringReader(text))) {
            List<Entry> entries = new ArrayList<>();
            flatten("", root, entries);
            documents.add(entries);
        }
        return documents;
    }

    private static void flatten(String key, Node node, List<Entry> entries) {
        if (node instanceof MappingNode mapping) {
            for (NodeTuple tuple : mapping.getValue()) {
                if (tuple.getKeyNode() instanceof ScalarNode name) {
                    flatten(key.isEmpty() ? name.getValue() : key + "." + name.getValue(), tuple.getValueNode(), entries);
                }
            }
        } else if (node instanceof SequenceNode sequence) {
            for (int i = 0; i < sequence.getValue().size(); i++) {
                flatten(key + "[" + i + "]", sequence.getValue().get(i), entries);
            }
        } else if (node instanceof ScalarNode scalar && !key.isEmpty()) {
            entries.add(new Entry(key, scalar.getValue(), node.getStartMark().getLine() + 1));
        }
    }

    private static List<List<Entry>> readProperties(String text) throws IOException {
        List<List<Entry>> documents = new ArrayList<>();
        List<Entry> entries = new ArrayList<>();
        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.equals("#---") || line.equals("!---")) {
                documents.add(entries);
                entries = new ArrayList<>();
                continue;
            }
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) {
                continue;
            }
            int firstLine = i + 1;
            StringBuilder setting = new StringBuilder(lines[i]);
            while (endsWithContinuation(lines[i]) && i + 1 < lines.length) {
                i++;
                setting.append('\n').append(lines[i]);
            }
            // Properties handles escapes and continued lines exactly as Java does.
            Properties parsed = new Properties();
            parsed.load(new StringReader(setting.toString()));
            for (String key : parsed.stringPropertyNames()) {
                entries.add(new Entry(key, parsed.getProperty(key).strip(), firstLine));
            }
        }
        documents.add(entries);
        return documents;
    }

    private static boolean endsWithContinuation(String line) {
        int slashes = 0;
        for (int i = line.length() - 1; i >= 0 && line.charAt(i) == '\\'; i--) {
            slashes++;
        }
        return slashes % 2 == 1;
    }
}
