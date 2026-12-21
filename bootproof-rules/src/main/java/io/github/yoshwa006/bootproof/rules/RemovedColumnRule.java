package io.github.yoshwa006.bootproof.rules;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.BinaryExpr;
import com.github.javaparser.ast.expr.EnclosedExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.MemberValuePair;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NormalAnnotationExpr;
import com.github.javaparser.ast.expr.SingleMemberAnnotationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.expr.TextBlockLiteralExpr;
import io.github.yoshwa006.bootproof.core.DatabaseHistory;
import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.core.JavaSource;
import io.github.yoshwa006.bootproof.core.JpaEntity;
import io.github.yoshwa006.bootproof.core.ProjectModel;
import io.github.yoshwa006.bootproof.core.Rule;
import io.github.yoshwa006.bootproof.core.SchemaChange;
import io.github.yoshwa006.bootproof.core.Severity;
import io.github.yoshwa006.bootproof.core.SqlTokenizer;
import io.github.yoshwa006.bootproof.core.SqlTokenizer.Token;
import io.github.yoshwa006.bootproof.core.Table;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Finds entities and native SQL that still use a table or column a migration has renamed or dropped. */
public final class RemovedColumnRule implements Rule {

    private static final Set<String> JDBC_METHODS =
            Set.of("query", "queryForObject", "queryForList", "queryForMap", "queryForRowSet", "queryForStream",
                    "update", "batchUpdate", "sql", "execute");
    private static final Set<String> BEFORE_TABLE = Set.of("from", "join", "update", "into");
    private static final Set<String> BEFORE_COLUMN = Set.of(
            "select", "distinct", "where", "and", "or", "not", "on", "by", "set", "having", "case", "when", "then",
            "else", "between", "like", ".", ",", "(", "=", "<", ">", "+", "-", "*", "/", "|");

    @Override
    public String id() {
        return "BP-017";
    }

    @Override
    public String title() {
        return "Renamed or dropped column still in use";
    }

    @Override
    public List<Finding> check(ProjectModel project) {
        List<Finding> findings = new ArrayList<>();
        if (project.database().changes().isEmpty()) {
            return findings;
        }
        Set<String> reportedFields = new LinkedHashSet<>();
        for (JpaEntity entity : JpaEntity.findAll(project.javaSources())) {
            checkEntity(entity, project.database(), reportedFields, findings);
        }
        for (JavaSource source : project.javaSources()) {
            for (Expression query : nativeQueries(source)) {
                text(query).ifPresent(sql -> checkQuery(sql, source.file(), line(query), project.database(), findings));
            }
        }
        return findings;
    }

    private void checkEntity(
            JpaEntity entity, DatabaseHistory database, Set<String> reportedFields, List<Finding> findings) {
        Optional<Table> table = database.table(entity.tableName());
        if (table.isEmpty()) {
            database.removedTable(entity.tableName()).ifPresent(change -> findings.add(
                    finding(entity.file(), entity.line(), entity.className(), "Table '" + change.name() + "'", change)));
            return;
        }
        for (JpaEntity.Field field : entity.fields()) {
            table.get().removedColumn(field.columnName()).ifPresent(change -> {
                String user = entity.className() + "." + field.name();
                if (reportedFields.add(user)) {
                    findings.add(finding(field.file(), field.line(), user, column(change), change));
                }
            });
        }
    }

    /** Reports a removed column only when every table in the query is known, so it can't belong to another one. */
    private void checkQuery(String sql, Path file, int line, DatabaseHistory database, List<Finding> findings) {
        List<Token> tokens;
        try {
            tokens = SqlTokenizer.tokenize(sql);
        } catch (IllegalArgumentException e) {
            return;
        }
        List<Table> tables = new ArrayList<>();
        for (int i = 1; i < tokens.size(); i++) {
            if (BEFORE_TABLE.contains(tokens.get(i - 1).lowerCase()) && !tokens.get(i).is("set")) {
                int name = i;
                while (name + 2 < tokens.size() && tokens.get(name + 1).is(".")) {
                    name += 2;
                }
                String tableName = tokens.get(name).lowerCase();
                Optional<Table> table = database.tables().stream()
                        .filter(candidate -> candidate.name().equals(tableName)).findFirst();
                if (table.isEmpty() || table.get().isUncertain()) {
                    return;
                }
                tables.add(table.get());
            }
        }
        for (Table table : new LinkedHashSet<>(tables)) {
            for (SchemaChange change : database.changes()) {
                boolean removed = table.removedColumn(change.name()).filter(change::equals).isPresent();
                boolean elsewhere = tables.stream().anyMatch(other -> other.column(change.name()).isPresent());
                if (removed && !elsewhere && uses(tokens, change.name())) {
                    findings.add(finding(file, line, "This query", column(change), change));
                }
            }
        }
    }

    /** True if the name is only ever used as a column, and never as the label of a result, as in {@code a AS b}. */
    private static boolean uses(List<Token> tokens, String column) {
        boolean used = false;
        for (int i = 1; i < tokens.size(); i++) {
            if (tokens.get(i).isName() && tokens.get(i).lowerCase().equals(column)) {
                if (!BEFORE_COLUMN.contains(tokens.get(i - 1).lowerCase())) {
                    return false;
                }
                used = true;
            }
        }
        return used;
    }

    private static List<Expression> nativeQueries(JavaSource source) {
        List<Expression> queries = new ArrayList<>();
        for (AnnotationExpr annotation : source.unit().findAll(AnnotationExpr.class)) {
            String name = annotation.getName().getIdentifier();
            if (annotation instanceof SingleMemberAnnotationExpr single && name.equals("NativeQuery")) {
                queries.add(single.getMemberValue());
            } else if (annotation instanceof NormalAnnotationExpr normal
                    && (name.equals("NativeQuery") || (name.equals("Query") && hasPair(normal, "nativeQuery", "true")))) {
                normal.getPairs().stream()
                        .filter(pair -> pair.getNameAsString().equals("value"))
                        .map(MemberValuePair::getValue)
                        .forEach(queries::add);
            }
        }
        boolean usesJdbc = source.unit().getImports().stream()
                .anyMatch(declaration -> declaration.getNameAsString().startsWith("org.springframework.jdbc.core"));
        for (MethodCallExpr call : source.unit().findAll(MethodCallExpr.class)) {
            String method = call.getNameAsString();
            if (!call.getArguments().isEmpty()
                    && (method.equals("createNativeQuery") || (usesJdbc && JDBC_METHODS.contains(method)))) {
                queries.add(call.getArgument(0));
            }
        }
        return queries;
    }

    private static boolean hasPair(NormalAnnotationExpr annotation, String name, String value) {
        return annotation.getPairs().stream()
                .anyMatch(pair -> pair.getNameAsString().equals(name) && pair.getValue().toString().equals(value));
    }

    /** Reads plain text, text blocks and text joined with {@code +}. Anything else is unknown. */
    private static Optional<String> text(Expression expression) {
        if (expression instanceof StringLiteralExpr literal) {
            return Optional.of(literal.asString());
        }
        if (expression instanceof TextBlockLiteralExpr block) {
            return Optional.of(block.asString());
        }
        if (expression instanceof EnclosedExpr enclosed) {
            return text(enclosed.getInner());
        }
        if (expression instanceof BinaryExpr joined && joined.getOperator() == BinaryExpr.Operator.PLUS) {
            return text(joined.getLeft()).flatMap(left -> text(joined.getRight()).map(left::concat));
        }
        return Optional.empty();
    }

    private static String column(SchemaChange change) {
        return "Column '" + change.table() + "." + change.name() + "'";
    }

    private Finding finding(Path file, int line, String user, String what, SchemaChange change) {
        boolean renamed = !change.newName().isEmpty();
        return new Finding(
                id(),
                Severity.HIGH,
                file,
                line,
                what + " was " + (renamed ? "renamed to '" + change.newName() + "'" : "dropped") + " in "
                        + change.file().getFileName() + " (line " + change.line() + "), but " + user + " still uses it.",
                renamed ? "Use the new name here." : "Remove it from the code, or bring it back in a new migration.");
    }

    private static int line(Node node) {
        return node.getBegin().map(position -> position.line).orElse(1);
    }
}
