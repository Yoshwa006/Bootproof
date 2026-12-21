package io.github.yoshwa006.bootproof.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Splits SQL into tokens, so text inside comments and strings is never mistaken for a command. */
public final class SqlTokenizer {

    /** The kind of a {@link Token}. */
    public enum Kind {
        WORD,
        QUOTED_NAME,
        STRING,
        SYMBOL
    }

    /** One piece of SQL. Quotes are removed from names and strings. */
    public record Token(Kind kind, String text, int line) {

        /** True for this unquoted keyword or symbol, in any letter case. */
        public boolean is(String expected) {
            return (kind == Kind.WORD || kind == Kind.SYMBOL) && text.equalsIgnoreCase(expected);
        }

        public boolean isName() {
            return kind == Kind.WORD || kind == Kind.QUOTED_NAME;
        }

        public String lowerCase() {
            return text.toLowerCase(Locale.ROOT);
        }
    }

    private static final Pattern DOLLAR_QUOTE = Pattern.compile("\\$(?:[A-Za-z_][A-Za-z0-9_]*)?\\$");
    private static final Pattern WORD = Pattern.compile("(?:\\$\\{[^}]*+}|[\\p{L}\\p{N}_]++|\\$)++");

    private final String sql;
    private final List<Token> tokens = new ArrayList<>();
    private int position;
    private int line = 1;

    private SqlTokenizer(String sql) {
        this.sql = sql;
    }

    /**
     * Reads all tokens.
     *
     * @throws IllegalArgumentException if a comment or quoted text never ends
     */
    public static List<Token> tokenize(String sql) {
        SqlTokenizer tokenizer = new SqlTokenizer(sql);
        while (tokenizer.position < sql.length()) {
            tokenizer.readNext();
        }
        return List.copyOf(tokenizer.tokens);
    }

    private void readNext() {
        char current = sql.charAt(position);
        if (Character.isWhitespace(current)) {
            moveTo(position + 1);
        } else if (sql.startsWith("--", position) || (current == '#' && startsLine())) {
            int end = sql.indexOf('\n', position);
            moveTo(end < 0 ? sql.length() : end);
        } else if (sql.startsWith("/*", position)) {
            moveTo(endOf("*/", position + 2));
        } else if (current == '\'') {
            readQuoted(Kind.STRING, '\'');
        } else if (current == '"' || current == '`') {
            readQuoted(Kind.QUOTED_NAME, current);
        } else if (!readDollarQuoted() && !readWord()) {
            add(Kind.SYMBOL, String.valueOf(current), position + 1);
        }
    }

    private boolean startsLine() {
        int previous = position - 1;
        while (previous >= 0 && (sql.charAt(previous) == ' ' || sql.charAt(previous) == '\t')) {
            previous--;
        }
        return previous < 0 || sql.charAt(previous) == '\n';
    }

    private void readQuoted(Kind kind, char quote) {
        StringBuilder text = new StringBuilder();
        int i = position + 1;
        while (i < sql.length()) {
            if (sql.charAt(i) != quote) {
                text.append(sql.charAt(i++));
            } else if (i + 1 < sql.length() && sql.charAt(i + 1) == quote) {
                text.append(quote);
                i += 2;
            } else {
                add(kind, text.toString(), i + 1);
                return;
            }
        }
        throw new IllegalArgumentException("Quoted text on line " + line + " never ends");
    }

    private boolean readDollarQuoted() {
        Matcher quote = DOLLAR_QUOTE.matcher(sql).region(position, sql.length());
        if (!quote.lookingAt()) {
            return false;
        }
        int start = quote.end();
        int end = endOf(quote.group(), start);
        add(Kind.STRING, sql.substring(start, end - quote.group().length()), end);
        return true;
    }

    private boolean readWord() {
        Matcher word = WORD.matcher(sql).region(position, sql.length());
        if (!word.lookingAt()) {
            return false;
        }
        add(Kind.WORD, word.group(), word.end());
        return true;
    }

    private int endOf(String marker, int from) {
        int end = sql.indexOf(marker, from);
        if (end < 0) {
            throw new IllegalArgumentException("Text on line " + line + " never ends");
        }
        return end + marker.length();
    }

    private void add(Kind kind, String text, int end) {
        tokens.add(new Token(kind, text, line));
        moveTo(end);
    }

    private void moveTo(int end) {
        for (int i = position; i < end; i++) {
            if (sql.charAt(i) == '\n') {
                line++;
            }
        }
        position = end;
    }
}
