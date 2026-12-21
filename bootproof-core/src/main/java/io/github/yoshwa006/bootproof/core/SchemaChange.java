package io.github.yoshwa006.bootproof.core;

import java.nio.file.Path;

/**
 * One change a migration makes to the database.
 *
 * @param table the table's name when the change ran, in lower case
 * @param name the old name of the column, index or table
 * @param newName the new name after a rename, otherwise an empty string
 * @param file the migration, relative to the project folder
 */
public record SchemaChange(Kind kind, String table, String name, String newName, Path file, int line) {

    /** What changed. */
    public enum Kind {
        TABLE_CREATED,
        TABLE_RENAMED,
        TABLE_DROPPED,
        COLUMN_ADDED,
        COLUMN_CHANGED,
        COLUMN_RENAMED,
        COLUMN_DROPPED,
        INDEX_CREATED,
        INDEX_DROPPED
    }
}
