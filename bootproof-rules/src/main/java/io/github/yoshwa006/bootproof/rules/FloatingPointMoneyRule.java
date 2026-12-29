package io.github.yoshwa006.bootproof.rules;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.core.JavaSource;
import io.github.yoshwa006.bootproof.core.ProjectModel;
import io.github.yoshwa006.bootproof.core.Rule;
import io.github.yoshwa006.bootproof.core.Severity;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Finds money stored in a {@code double} or {@code float}.
 *
 * <p>Floating point cannot hold most decimal amounts exactly ({@code 0.1 + 0.2} is
 * {@code 0.30000000000000004}), so totals drift over many invoices. Field names are split into
 * whole words first, so {@code coffeeTemperature} does not match {@code fee}.
 */
public final class FloatingPointMoneyRule implements Rule {

    private static final Set<String> FLOATING_TYPES = Set.of("double", "Double", "float", "Float");
    private static final Set<String> MONEY_WORDS =
            Set.of("price", "amount", "cost", "salary", "balance", "fee", "tax", "payment");
    private static final Set<String> NOT_MONEY_WORDS =
            Set.of("percent", "rate", "ratio", "count", "score", "weight");

    @Override
    public String id() {
        return "BP-087";
    }

    @Override
    public String title() {
        return "Money stored as double or float";
    }

    @Override
    public List<Finding> check(ProjectModel project) {
        List<Finding> findings = new ArrayList<>();
        for (JavaSource source : project.javaSources()) {
            for (FieldDeclaration field : source.unit().findAll(FieldDeclaration.class)) {
                if (!isFloating(field.getElementType().asString())) {
                    continue;
                }
                for (VariableDeclarator variable : field.getVariables()) {
                    checkName(source, variable, variable.getNameAsString(), findings);
                }
            }
            for (RecordDeclaration record : source.unit().findAll(RecordDeclaration.class)) {
                record.getParameters().forEach(parameter -> {
                    if (isFloating(parameter.getType().asString())) {
                        checkName(source, parameter, parameter.getNameAsString(), findings);
                    }
                });
            }
        }
        return findings;
    }

    private void checkName(JavaSource source, Node node, String name, List<Finding> findings) {
        List<String> words = words(name);
        boolean looksLikeMoney = words.stream().anyMatch(MONEY_WORDS::contains);
        boolean looksLikeSomethingElse = words.stream().anyMatch(NOT_MONEY_WORDS::contains);
        if (!looksLikeMoney || looksLikeSomethingElse) {
            return;
        }
        int line = node.getBegin().map(position -> position.line).orElse(1);
        findings.add(new Finding(
                id(),
                Severity.MEDIUM,
                source.file(),
                line,
                "'" + name + "' looks like money stored in a floating-point type, which cannot hold "
                        + "most decimal amounts exactly, so totals can drift.",
                "Use BigDecimal for the amount, or store whole paise or cents in a long."));
    }

    private static boolean isFloating(String type) {
        String simple = type.substring(type.lastIndexOf('.') + 1);
        return FLOATING_TYPES.contains(simple);
    }

    /** Splits a field name into lower-case words at capitals, underscores and digits. */
    private static List<String> words(String name) {
        List<String> words = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean boundary = c == '_' || Character.isDigit(c)
                    || (Character.isUpperCase(c) && word.length() > 0
                            && !Character.isUpperCase(name.charAt(i - 1)));
            if (boundary && word.length() > 0) {
                words.add(word.toString().toLowerCase(Locale.ROOT));
                word.setLength(0);
            }
            if (Character.isLetter(c)) {
                word.append(c);
            }
        }
        if (word.length() > 0) {
            words.add(word.toString().toLowerCase(Locale.ROOT));
        }
        return words;
    }
}
