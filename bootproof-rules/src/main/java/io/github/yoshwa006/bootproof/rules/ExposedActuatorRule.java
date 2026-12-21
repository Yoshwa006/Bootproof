package io.github.yoshwa006.bootproof.rules;

import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import io.github.yoshwa006.bootproof.core.ConfigDocument;
import io.github.yoshwa006.bootproof.core.ConfigDocument.Entry;
import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.core.JavaSource;
import io.github.yoshwa006.bootproof.core.ProjectModel;
import io.github.yoshwa006.bootproof.core.Rule;
import io.github.yoshwa006.bootproof.core.Severity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Finds sensitive Spring Boot Actuator endpoints that are reachable over HTTP. */
public final class ExposedActuatorRule implements Rule {

    private static final String INCLUDE = "management.endpoints.web.exposure.include";
    private static final String EXCLUDE = "management.endpoints.web.exposure.exclude";
    private static final Set<String> SENSITIVE = Set.of(
            "beans", "configprops", "env", "heapdump", "httpexchanges", "httptrace", "logfile", "loggers",
            "mappings", "sessions", "shutdown", "threaddump");

    @Override
    public String id() {
        return "BP-068";
    }

    @Override
    public String title() {
        return "Sensitive actuator endpoints exposed";
    }

    @Override
    public List<Finding> check(ProjectModel project) {
        List<Finding> findings = new ArrayList<>();
        boolean mentionedInCode = project.javaSources().stream().anyMatch(ExposedActuatorRule::mentionsActuator);
        for (ConfigDocument document : project.config()) {
            List<Entry> include = document.find(INCLUDE);
            if (include.isEmpty() || document.isDevelopmentOnly()) {
                continue;
            }
            Set<String> exposed = exposed(names(include), names(excludesFor(document, project)));
            if (!exposed.isEmpty()) {
                findings.add(new Finding(
                        id(),
                        mentionedInCode ? Severity.LOW : Severity.HIGH,
                        document.file(),
                        include.get(0).line(),
                        "Sensitive actuator endpoints are exposed over HTTP: " + String.join(", ", exposed) + "."
                                + (mentionedInCode ? " Your code mentions actuator, so check that it protects them." : ""),
                        "Expose only what you need, such as health and info, or require a login for the rest."));
            }
        }
        return findings;
    }

    private static Set<String> exposed(Set<String> include, Set<String> exclude) {
        Set<String> exposed = new TreeSet<>();
        if (exclude.contains("*")) {
            return exposed;
        }
        if (include.contains("*")) {
            exposed.addAll(SENSITIVE);
            exposed.remove("shutdown"); // Turned off by default, even when everything is exposed.
            exposed.remove("httptrace"); // The old name of httpexchanges.
        }
        include.stream().filter(SENSITIVE::contains).forEach(exposed::add);
        exposed.removeAll(exclude);
        return exposed;
    }

    /** A profile without its own exclude setting inherits the one that applies to every profile. */
    private static List<Entry> excludesFor(ConfigDocument document, ProjectModel project) {
        List<Entry> own = document.find(EXCLUDE);
        if (!own.isEmpty()) {
            return own;
        }
        return project.config().stream()
                .filter(other -> other.profile().isEmpty())
                .flatMap(other -> other.find(EXCLUDE).stream())
                .toList();
    }

    private static Set<String> names(List<Entry> entries) {
        return entries.stream()
                .flatMap(entry -> Arrays.stream(entry.value().split(",")))
                .map(name -> name.strip().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private static boolean mentionsActuator(JavaSource source) {
        return source.unit().findAll(NameExpr.class).stream()
                        .anyMatch(name -> name.getNameAsString().equals("EndpointRequest"))
                || source.unit().findAll(StringLiteralExpr.class).stream()
                        .anyMatch(text -> text.getValue().contains("/actuator"));
    }
}
