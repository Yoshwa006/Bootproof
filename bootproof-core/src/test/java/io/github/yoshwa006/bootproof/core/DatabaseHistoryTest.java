package io.github.yoshwa006.bootproof.core;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.yoshwa006.bootproof.core.SchemaChange.Kind;
import io.github.yoshwa006.bootproof.core.Table.Column;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseHistoryTest {

    @TempDir
    Path folder;

    @Test
    void readsATable() throws IOException {
        Table table = history("""
                CREATE TABLE IF NOT EXISTS shop."Orders" (
                    id BIGSERIAL PRIMARY KEY,
                    status VARCHAR(20) NOT NULL DEFAULT 'not null',
                    total NUMERIC(10, 2) NOT NULL,
                    key VARCHAR(20),
                    created TIMESTAMP WITH TIME ZONE,
                    CONSTRAINT one_key UNIQUE (key),
                    FOREIGN KEY (id) REFERENCES other (id)
                );
                """).table("orders").orElseThrow();

        assertThat(table.isUncertain()).isFalse();
        assertThat(table.columns()).containsExactly(
                new Column("id", "bigserial", true, true),
                new Column("status", "varchar(20)", true, true),
                new Column("total", "numeric(10,2)", true, false),
                new Column("key", "varchar(20)", false, false),
                new Column("created", "timestamp with time zone", false, false));
        assertThat(table.indexes()).extracting(Table.Index::columns)
                .containsExactly(List.of("id"), List.of("key"));
    }

    @Test
    void readsMySqlTables() throws IOException {
        Table table = history("""
                CREATE TABLE `orders` (
                  `id` int NOT NULL AUTO_INCREMENT,
                  `email` varchar(255) DEFAULT NULL COMMENT 'a, b; (c',
                  PRIMARY KEY (`id`),
                  KEY `by_email` (`email`(20))
                ) ENGINE=InnoDB;
                ALTER TABLE orders CHANGE COLUMN email contact varchar(300) NOT NULL, ADD INDEX by_contact (contact);
                """).table("orders").orElseThrow();

        assertThat(table.columns()).extracting(Column::name).containsExactly("id", "contact");
        assertThat(table.removedColumn("email").orElseThrow().newName()).isEqualTo("contact");
        assertThat(table.indexes()).extracting(Table.Index::name).contains("by_contact");
    }

    @Test
    void followsChangesInVersionOrder() throws IOException {
        write("V1__create.sql", "create table orders (id int, status text, note text);");
        write("V2__rename.sql", "\nalter table orders rename column status to state, drop column note;");
        write("V10__again.sql", "alter table orders rename to purchases; alter table purchases add note text not null;");

        DatabaseHistory history = read().database();

        Table table = history.table("purchases").orElseThrow();
        assertThat(table.columns()).extracting(Column::name).containsExactly("id", "state", "note");
        assertThat(table.removedColumn("status")).get()
                .satisfies(change -> assertThat(change.line()).isEqualTo(2))
                .satisfies(change -> assertThat(change.file()).isEqualTo(Path.of("V2__rename.sql")));
        assertThat(table.removedColumn("note")).isEmpty();
        assertThat(history.removedTable("orders").orElseThrow().newName()).isEqualTo("purchases");
        assertThat(history.changes()).extracting(SchemaChange::kind).containsExactly(
                Kind.TABLE_CREATED, Kind.COLUMN_RENAMED, Kind.COLUMN_DROPPED, Kind.TABLE_RENAMED, Kind.COLUMN_ADDED);
    }

    @Test
    void followsIndexesAndColumnChanges() throws IOException {
        Table table = history("""
                CREATE TABLE a (x int, y int);
                CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS a_x ON a USING btree (x DESC, lower(y)) WHERE x > 1;
                CREATE INDEX gone ON a (y);
                DROP INDEX gone;
                ALTER TABLE ONLY a ALTER COLUMN x TYPE bigint, ALTER y SET NOT NULL, ADD CONSTRAINT c CHECK (x > 0);
                """).table("a").orElseThrow();

        assertThat(table.indexes()).containsExactly(new Table.Index("a_x", List.of("x", ""), true, true));
        assertThat(table.columns())
                .containsExactly(new Column("x", "bigint", false, false), new Column("y", "int", true, false));
    }

    @Test
    void ignoresCommentsStringsAndTemporaryTables() throws IOException {
        DatabaseHistory history = history("""
                -- DROP TABLE a;
                /* ALTER TABLE a DROP COLUMN x; */
                CREATE TABLE a (x int);
                INSERT INTO a VALUES ('; DROP TABLE a; it''s fine');
                CREATE FUNCTION f() RETURNS int AS $body$ DROP TABLE a; $body$ LANGUAGE sql;
                CREATE TEMPORARY TABLE b (x int);
                """);

        assertThat(history.tables()).extracting(Table::name).containsExactly("a");
    }

    @Test
    void readsVeryLongValues() throws IOException {
        String longValue = "f".repeat(200_000);

        assertThat(history("CREATE TABLE a (x int); INSERT INTO a VALUES (0x" + longValue + ");").tables()).hasSize(1);
    }

    @Test
    void isUncertainWhenItCannotKnow() throws IOException {
        DatabaseHistory history = history("""
                ALTER TABLE made_elsewhere ADD COLUMN x int;
                CREATE TABLE copied AS SELECT * FROM a;
                CREATE TABLE scripted (x int);
                DO $$ BEGIN EXECUTE 'ALTER TABLE scripted DROP COLUMN x'; END $$;
                CREATE TABLE plain (x int);
                """);

        assertThat(history.tables()).filteredOn(Table::isUncertain).extracting(Table::name)
                .containsExactly("made_elsewhere", "copied", "scripted");
    }

    @Test
    void skipsDatabaseChecksWhenMigrationsAreUnclear() throws IOException {
        write("V1__a.sql", "create table a (x int);");
        write("V1.0__b.sql", "create table b (x int);");

        ProjectModel project = read();

        assertThat(project.database().tables()).isEmpty();
        assertThat(project.unreadable()).hasSize(1);
    }

    private DatabaseHistory history(String sql) throws IOException {
        write("V1__test.sql", sql);
        ProjectModel project = read();
        assertThat(project.unreadable()).isEmpty();
        return project.database();
    }

    private void write(String name, String text) throws IOException {
        Files.writeString(folder.resolve(name), text);
    }

    private ProjectModel read() throws IOException {
        return new ProjectReader(folder).read(List.of(), List.of(folder));
    }
}
