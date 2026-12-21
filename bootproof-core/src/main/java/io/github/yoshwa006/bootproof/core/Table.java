package io.github.yoshwa006.bootproof.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** A database table as it looks after every migration has run. Names are in lower case. */
public final class Table {

    /** A column. {@code hasDefault} is also true when the database fills the value in. */
    public record Column(String name, String type, boolean required, boolean hasDefault) {}

    /** An index, primary key or unique constraint. {@code partial} means it only covers some rows. */
    public record Index(String name, List<String> columns, boolean unique, boolean partial) {

        public Index {
            columns = List.copyOf(columns);
        }
    }

    String name;
    boolean uncertain;
    final Map<String, Column> columns = new LinkedHashMap<>();
    final Map<String, SchemaChange> removedColumns = new LinkedHashMap<>();
    final List<Index> indexes = new ArrayList<>();

    Table(String name) {
        this.name = name;
    }

    public String name() {
        return name;
    }

    /**
     * True when the migrations don't tell the whole story, for example because the table was created somewhere else.
     * Rules must not report a column as missing from an uncertain table.
     */
    public boolean isUncertain() {
        return uncertain;
    }

    public Collection<Column> columns() {
        return Collections.unmodifiableCollection(columns.values());
    }

    public List<Index> indexes() {
        return Collections.unmodifiableList(indexes);
    }

    /** Finds a column. Case and underscores are ignored, so {@code customerId} finds {@code customer_id}. */
    public Optional<Column> column(String columnName) {
        return find(columns, columnName);
    }

    /** The change that renamed or dropped this column, if it no longer exists. */
    public Optional<SchemaChange> removedColumn(String columnName) {
        return column(columnName).isPresent() ? Optional.empty() : find(removedColumns, columnName);
    }

    static <T> Optional<T> find(Map<String, T> values, String name) {
        String wanted = simplify(name);
        return values.entrySet().stream()
                .filter(entry -> simplify(entry.getKey()).equals(wanted))
                .map(Map.Entry::getValue)
                .findFirst();
    }

    private static String simplify(String name) {
        return name.toLowerCase(Locale.ROOT).replace("_", "");
    }
}
