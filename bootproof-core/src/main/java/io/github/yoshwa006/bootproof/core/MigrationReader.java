package io.github.yoshwa006.bootproof.core;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds Flyway SQL migrations and replays them in version order. */
final class MigrationReader {

    private static final Pattern FILE_NAME = Pattern.compile("V([0-9]+(?:[._][0-9]+)*)__.*\\.sql");

    private record Migration(Path file, List<BigInteger> version) {}

    private MigrationReader() {}

    /** Returns an empty history, and says why in {@code unreadable}, when the order or contents are unclear. */
    static DatabaseHistory read(List<Path> files, UnaryOperator<Path> relative, List<String> unreadable) {
        List<Migration> migrations = new ArrayList<>();
        Set<List<BigInteger>> versions = new HashSet<>();
        for (Path file : files) {
            Matcher name = FILE_NAME.matcher(file.getFileName().toString());
            if (name.matches()) {
                Migration migration = new Migration(file, version(name.group(1)));
                if (!versions.add(migration.version())) {
                    unreadable.add(relative.apply(file) + ": two migrations have version " + name.group(1)
                            + ", so database checks were skipped");
                    return DatabaseHistory.empty();
                }
                migrations.add(migration);
            }
        }
        migrations.sort(Comparator.comparing(Migration::version, MigrationReader::compare));

        MigrationReplayer replayer = new MigrationReplayer();
        for (Migration migration : migrations) {
            Path file = relative.apply(migration.file());
            try {
                replayer.apply(file, Files.readString(migration.file()));
            } catch (IOException | IllegalArgumentException e) {
                unreadable.add(file + ": SQL could not be followed, so database checks were skipped");
                return DatabaseHistory.empty();
            }
        }
        return replayer.finish();
    }

    private static List<BigInteger> version(String text) {
        List<BigInteger> parts = new ArrayList<>();
        for (String part : text.split("[._]")) {
            parts.add(new BigInteger(part));
        }
        while (parts.size() > 1 && parts.get(parts.size() - 1).signum() == 0) {
            parts.remove(parts.size() - 1); // Flyway treats 1.0 and 1 as the same version.
        }
        return parts;
    }

    private static int compare(List<BigInteger> left, List<BigInteger> right) {
        for (int i = 0; i < Math.max(left.size(), right.size()); i++) {
            BigInteger a = i < left.size() ? left.get(i) : BigInteger.ZERO;
            BigInteger b = i < right.size() ? right.get(i) : BigInteger.ZERO;
            if (!a.equals(b)) {
                return a.compareTo(b);
            }
        }
        return 0;
    }
}
