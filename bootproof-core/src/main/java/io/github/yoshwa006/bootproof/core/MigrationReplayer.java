package io.github.yoshwa006.bootproof.core;

import io.github.yoshwa006.bootproof.core.SchemaChange.Kind;
import io.github.yoshwa006.bootproof.core.SqlTokenizer.Token;
import io.github.yoshwa006.bootproof.core.Table.Column;
import io.github.yoshwa006.bootproof.core.Table.Index;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Applies migrations in order and keeps track of every table.
 *
 * <p>It understands the common PostgreSQL and MySQL commands. When it meets something it can't follow, it marks the
 * table as uncertain instead of guessing.
 */
final class MigrationReplayer {

    private static final Set<String> CONSTRAINTS =
            Set.of("constraint", "primary", "unique", "foreign", "check", "exclude", "fulltext", "spatial", "period");
    private static final Set<String> AFTER_TYPE = Set.of(
            "not", "null", "default", "primary", "unique", "references", "check", "constraint", "generated", "collate",
            "auto_increment", "comment", "on", "as", "first", "after", "using", "key");

    private final Map<String, Table> tables = new LinkedHashMap<>();
    private final Map<String, SchemaChange> removedTables = new LinkedHashMap<>();
    private final List<SchemaChange> changes = new ArrayList<>();
    private final Set<String> changedByScripts = new HashSet<>();
    private Path file;

    void apply(Path migration, String sql) {
        file = migration;
        List<Token> statement = new ArrayList<>();
        for (Token token : SqlTokenizer.tokenize(sql)) {
            if (token.is(";")) {
                apply(new Tokens(statement));
                statement = new ArrayList<>();
            } else {
                statement.add(token);
            }
        }
        apply(new Tokens(statement));
    }

    DatabaseHistory finish() {
        for (Table table : tables.values()) {
            if (changedByScripts.contains(table.name)) {
                table.uncertain = true;
            }
        }
        return new DatabaseHistory(tables, removedTables, changes);
    }

    private void apply(Tokens sql) {
        if (sql.skip("create")) {
            sql.skip("or", "replace");
            if (sql.skipAny("temp", "temporary", "local", "global")) {
                return;
            }
            sql.skipAny("unlogged", "foreign");
            if (sql.skip("table")) {
                createTable(sql);
            } else {
                boolean unique = sql.skip("unique");
                if (sql.skip("index")) {
                    createIndex(sql, unique);
                }
            }
        } else if (sql.skip("alter", "table")) {
            alterTable(sql);
        } else if (sql.skip("drop", "table")) {
            sql.skip("if", "exists");
            for (Tokens name : sql.splitByComma()) {
                dropTable(name);
            }
        } else if (sql.skip("drop", "index")) {
            dropIndex(sql);
        } else if (sql.skip("rename", "table")) {
            for (Tokens part : sql.splitByComma()) {
                Token old = part.name();
                part.skip("to");
                renameTable(existing(old), part.name());
            }
        } else if (sql.skipAny("do", "exec", "execute", "call", "begin", "if")) {
            // Scripts can change any table they mention, and only the database can say what they really did.
            changedByScripts.addAll(sql.everyWordInScript());
        }
    }

    private void createTable(Tokens sql) {
        boolean optional = sql.skip("if", "not", "exists");
        Token name = sql.name();
        if (optional && tables.containsKey(name.lowerCase())) {
            return;
        }
        Table table = new Table(name.lowerCase());
        table.uncertain = tables.containsKey(table.name); // The same name in two schemas, or a missing DROP.
        tables.put(table.name, table);
        removedTables.remove(table.name);
        record(Kind.TABLE_CREATED, table, table.name, "", name.line());

        if (!sql.at("(")) {
            table.uncertain = true; // CREATE TABLE ... AS SELECT, or PARTITION OF.
            return;
        }
        for (Tokens item : sql.group().splitByComma()) {
            if (item.at("like")) {
                table.uncertain = true;
            } else if (!addConstraint(table, item)) {
                addColumn(table, item, false);
            }
        }
        if (sql.everyWord().contains("inherits") || sql.everyWord().contains("select")) {
            table.uncertain = true;
        }
    }

    /** Reads a constraint or a MySQL {@code KEY}, and returns false if this is a column instead. */
    private boolean addConstraint(Table table, Tokens item) {
        String name = "";
        if (item.skip("constraint")) {
            name = CONSTRAINTS.contains(item.peekWord()) ? "" : item.name().lowerCase();
        }
        String kind = item.peekWord();
        boolean plainIndex = (kind.equals("key") || kind.equals("index")) && item.looksLikeIndex();
        if (!CONSTRAINTS.contains(kind) && !plainIndex) {
            return !name.isEmpty();
        }
        boolean unique = kind.equals("primary") || kind.equals("unique");
        if (unique || plainIndex) {
            item.next();
            item.skipAny("key", "index");
            if (!item.at("(") && item.hasNext()) {
                name = item.name().lowerCase();
            }
            if (item.skipTo("(")) {
                table.indexes.add(new Index(name, item.group().columnNames(), unique, false));
            }
        }
        return true;
    }

    private void addColumn(Table table, Tokens item, boolean recordChange) {
        Token name = item.name();
        Column column = column(name.lowerCase(), item);
        table.columns.put(column.name(), column);
        table.removedColumns.remove(column.name());
        List<String> words = item.everyWord();
        if (words.contains("primary") || words.contains("unique")) {
            table.indexes.add(new Index("", List.of(column.name()), true, false));
        }
        if (recordChange) {
            record(Kind.COLUMN_ADDED, table, column.name(), "", name.line());
        }
    }

    private static Column column(String name, Tokens definition) {
        String type = definition.takeUntil(AFTER_TYPE);
        List<String> words = definition.everyWord();
        int not = words.indexOf("not");
        boolean required = words.contains("primary") || (not >= 0 && words.indexOf("null") == not + 1);
        boolean hasDefault = words.contains("default") || words.contains("generated")
                || words.contains("auto_increment") || type.contains("serial");
        return new Column(name, type, required, hasDefault);
    }

    private void alterTable(Tokens sql) {
        sql.skip("if", "exists");
        sql.skip("only");
        Table table = existing(sql.name());
        for (Tokens action : sql.splitByComma()) {
            alterTable(table, action);
        }
    }

    private void alterTable(Table table, Tokens action) {
        int line = action.line();
        if (action.skip("add")) {
            boolean column = action.skip("column");
            action.skip("if", "not", "exists");
            if (action.at("(")) {
                action.group().splitByComma().forEach(item -> addColumn(table, item, true));
            } else if (column || !addConstraint(table, action)) {
                addColumn(table, action, true);
            }
        } else if (action.skip("drop")) {
            boolean column = action.skip("column");
            action.skip("if", "exists");
            if (action.at("(")) {
                table.uncertain = true;
            } else if (column || !Set.of("constraint", "index", "key", "primary", "foreign", "check", "partition")
                    .contains(action.peekWord())) {
                removeColumn(table, Kind.COLUMN_DROPPED, action.name().lowerCase(), "", line);
            }
        } else if (action.skip("rename")) {
            rename(table, action, line);
        } else if (action.skip("change")) { // MySQL: CHANGE old_name new_name definition
            action.skip("column");
            String old = action.name().lowerCase();
            Column changed = column(action.name().lowerCase(), action);
            if (old.equals(changed.name())) {
                changeColumn(table, changed, line);
            } else {
                removeColumn(table, Kind.COLUMN_RENAMED, old, changed.name(), line);
                table.columns.put(changed.name(), changed);
                table.removedColumns.remove(changed.name());
            }
        } else if (action.skip("modify")) { // MySQL: MODIFY name definition
            action.skip("column");
            changeColumn(table, column(action.name().lowerCase(), action), line);
        } else if (action.skip("alter")) {
            action.skip("column");
            alterColumn(table, action, line);
        }
    }

    private void rename(Table table, Tokens action, int line) {
        if (Set.of("constraint", "index", "key").contains(action.peekWord())) {
            return;
        }
        if (action.skipAny("to", "as")) {
            renameTable(table, action.name());
            return;
        }
        action.skip("column");
        Token old = action.name();
        if (!action.skip("to")) { // MySQL: ALTER TABLE a RENAME b
            renameTable(table, old);
            return;
        }
        String newName = action.name().lowerCase();
        Column column = table.columns.get(old.lowerCase());
        removeColumn(table, Kind.COLUMN_RENAMED, old.lowerCase(), newName, line);
        table.columns.put(newName, column == null
                ? new Column(newName, "", false, false)
                : new Column(newName, column.type(), column.required(), column.hasDefault()));
        table.removedColumns.remove(newName);
        table.indexes.replaceAll(index -> new Index(index.name(), index.columns().stream()
                .map(name -> name.equals(old.lowerCase()) ? newName : name).toList(), index.unique(), index.partial()));
    }

    private void alterColumn(Table table, Tokens action, int line) {
        String name = action.name().lowerCase();
        Column old = table.columns.get(name);
        if (old == null) {
            return;
        }
        String type = old.type();
        boolean required = old.required();
        boolean hasDefault = old.hasDefault();
        if (action.skip("type") || action.skip("set", "data", "type")) {
            type = action.takeUntil(AFTER_TYPE);
        } else if (action.skip("set", "not", "null")) {
            required = true;
        } else if (action.skip("drop", "not", "null")) {
            required = false;
        } else if (action.skip("set", "default")) {
            hasDefault = true;
        } else if (action.skip("drop", "default")) {
            hasDefault = false;
        }
        changeColumn(table, new Column(name, type, required, hasDefault), line);
    }

    private void changeColumn(Table table, Column column, int line) {
        table.columns.put(column.name(), column);
        record(Kind.COLUMN_CHANGED, table, column.name(), "", line);
    }

    private void removeColumn(Table table, Kind kind, String name, String newName, int line) {
        table.columns.remove(name);
        table.removedColumns.put(name, record(kind, table, name, newName, line));
        if (kind == Kind.COLUMN_DROPPED) {
            table.indexes.removeIf(index -> index.columns().contains(name));
        }
    }

    private void renameTable(Table table, Token newToken) {
        String newName = newToken.lowerCase();
        tables.remove(table.name);
        removedTables.put(table.name, record(Kind.TABLE_RENAMED, table, table.name, newName, newToken.line()));
        table.name = newName;
        tables.put(newName, table);
        removedTables.remove(newName);
    }

    private void dropTable(Tokens sql) {
        Token name = sql.name();
        Table table = tables.remove(name.lowerCase());
        if (table != null) {
            removedTables.put(table.name, record(Kind.TABLE_DROPPED, table, table.name, "", name.line()));
        }
    }

    private void createIndex(Tokens sql, boolean unique) {
        int line = sql.line();
        sql.skip("concurrently");
        sql.skip("if", "not", "exists");
        String name = sql.at("on") ? "" : sql.name().lowerCase();
        if (!sql.skipTo("on")) {
            return;
        }
        sql.skip("on");
        sql.skip("only");
        Table table = existing(sql.name());
        if (sql.skipTo("(")) {
            List<String> columns = sql.group().columnNames();
            table.indexes.add(new Index(name, columns, unique, sql.everyWord().contains("where")));
            record(Kind.INDEX_CREATED, table, name, "", line);
        }
    }

    private void dropIndex(Tokens sql) {
        int line = sql.line();
        sql.skip("concurrently");
        sql.skip("if", "exists");
        String name = sql.name().lowerCase();
        for (Table table : tables.values()) {
            if (table.indexes.removeIf(index -> index.name().equals(name))) {
                record(Kind.INDEX_DROPPED, table, name, "", line);
            }
        }
    }

    /** Finds a table, or adds an uncertain one when it was created outside these migrations. */
    private Table existing(Token name) {
        return tables.computeIfAbsent(name.lowerCase(), key -> {
            Table table = new Table(key);
            table.uncertain = true;
            return table;
        });
    }

    private SchemaChange record(Kind kind, Table table, String name, String newName, int line) {
        SchemaChange change = new SchemaChange(kind, table.name, name, newName, file, line);
        changes.add(change);
        return change;
    }

    /** Reads one statement from left to right. */
    private static final class Tokens {

        private static final Pattern NOT_A_WORD = Pattern.compile("\\W+");
        private static final Token END = new Token(SqlTokenizer.Kind.SYMBOL, "", 1);

        private final List<Token> tokens;
        private int position;

        Tokens(List<Token> tokens) {
            this.tokens = tokens;
        }

        boolean hasNext() {
            return position < tokens.size();
        }

        Token peek() {
            return hasNext() ? tokens.get(position) : END;
        }

        /** The next keyword in lower case. A quoted name is never a keyword. */
        String peekWord() {
            return peek().kind() == SqlTokenizer.Kind.WORD ? peek().lowerCase() : "";
        }

        Token next() {
            Token token = peek();
            position++;
            return token;
        }

        int line() {
            return peek().line();
        }

        boolean at(String text) {
            return hasNext() && peek().is(text);
        }

        boolean skip(String... words) {
            for (int i = 0; i < words.length; i++) {
                if (position + i >= tokens.size() || !tokens.get(position + i).is(words[i])) {
                    return false;
                }
            }
            position += words.length;
            return true;
        }

        boolean skipAny(String... words) {
            for (String word : words) {
                if (skip(word)) {
                    return true;
                }
            }
            return false;
        }

        boolean skipTo(String text) {
            while (hasNext() && !at(text)) {
                position++;
            }
            return hasNext();
        }

        /** Reads a name and drops the schema, so {@code shop.orders} becomes {@code orders}. */
        Token name() {
            Token name = next();
            while (at(".")) {
                next();
                name = next();
            }
            if (!name.isName()) {
                throw new IllegalArgumentException("Unexpected SQL on line " + name.line());
            }
            return name;
        }

        /** Reads the contents of a bracketed group, starting at its opening bracket. */
        Tokens group() {
            int start = ++position;
            for (int depth = 1; hasNext(); position++) {
                depth += at("(") ? 1 : at(")") ? -1 : 0;
                if (depth == 0) {
                    return new Tokens(tokens.subList(start, position++));
                }
            }
            throw new IllegalArgumentException("A bracket is never closed");
        }

        List<Tokens> splitByComma() {
            List<Tokens> parts = new ArrayList<>();
            int start = position;
            int depth = 0;
            for (; hasNext(); position++) {
                depth += at("(") ? 1 : at(")") ? -1 : 0;
                if (depth == 0 && at(",")) {
                    parts.add(new Tokens(tokens.subList(start, position)));
                    start = position + 1;
                }
            }
            if (start < tokens.size()) {
                parts.add(new Tokens(tokens.subList(start, tokens.size())));
            }
            return parts;
        }

        String takeUntil(Set<String> words) {
            StringBuilder text = new StringBuilder();
            int depth = 0;
            while (hasNext() && (depth > 0 || !words.contains(peekWord()))) {
                Token token = next();
                depth += token.is("(") ? 1 : token.is(")") ? -1 : 0;
                if (token.kind() == SqlTokenizer.Kind.WORD && !text.isEmpty() && !text.toString().endsWith("(")
                        && !text.toString().endsWith(",")) {
                    text.append(' ');
                }
                text.append(token.lowerCase());
            }
            return text.toString();
        }

        /** Tells {@code KEY by_name (name)} apart from a column such as {@code key varchar(20)}. */
        boolean looksLikeIndex() {
            for (int i = position + 1; i < tokens.size() && i <= position + 2; i++) {
                if (tokens.get(i).is("(")) {
                    return i + 1 < tokens.size() && !Character.isDigit((tokens.get(i + 1).text() + " ").charAt(0));
                }
            }
            return false;
        }

        /** Column names in an index. An expression such as {@code lower(email)} becomes an empty name. */
        List<String> columnNames() {
            return splitByComma().stream().map(Tokens::indexedColumn).toList();
        }

        private String indexedColumn() {
            boolean call = tokens.size() > 1 && tokens.get(1).is("(");
            boolean lengthLimit = call && tokens.size() > 2 && Character.isDigit(tokens.get(2).text().charAt(0));
            return peek().isName() && (!call || lengthLimit) ? peek().lowerCase() : "";
        }

        /** The keywords that are left, in lower case. Quoted names and strings are ignored. */
        List<String> everyWord() {
            return left().filter(token -> token.kind() == SqlTokenizer.Kind.WORD).map(Token::lowerCase).toList();
        }

        /** Every word that is left, including words inside strings, because scripts often keep their SQL there. */
        List<String> everyWordInScript() {
            return left().flatMap(token -> NOT_A_WORD.splitAsStream(token.lowerCase())).toList();
        }

        private Stream<Token> left() {
            return tokens.stream().skip(position);
        }
    }
}
