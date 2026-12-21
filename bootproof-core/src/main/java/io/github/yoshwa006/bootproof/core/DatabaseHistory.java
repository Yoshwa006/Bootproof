package io.github.yoshwa006.bootproof.core;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The database after every migration has run, and each change that led there. */
public final class DatabaseHistory {

    private final Map<String, Table> tables;
    private final Map<String, SchemaChange> removedTables;
    private final List<SchemaChange> changes;

    DatabaseHistory(Map<String, Table> tables, Map<String, SchemaChange> removedTables, List<SchemaChange> changes) {
        this.tables = Collections.unmodifiableMap(new LinkedHashMap<>(tables));
        this.removedTables = Collections.unmodifiableMap(new LinkedHashMap<>(removedTables));
        this.changes = List.copyOf(changes);
    }

    /** A history with nothing in it, for projects without migrations. */
    public static DatabaseHistory empty() {
        return new DatabaseHistory(Map.of(), Map.of(), List.of());
    }

    public Collection<Table> tables() {
        return tables.values();
    }

    /** Finds a table that exists now. Case and underscores are ignored. */
    public Optional<Table> table(String name) {
        return Table.find(tables, name);
    }

    /** The change that renamed or dropped this table, if it no longer exists. */
    public Optional<SchemaChange> removedTable(String name) {
        return table(name).isPresent() ? Optional.empty() : Table.find(removedTables, name);
    }

    /** Every change, in the order the migrations run. */
    public List<SchemaChange> changes() {
        return changes;
    }
}
