package io.github.yoshwa006.bootproof.rules;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AssignExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.core.JavaSource;
import io.github.yoshwa006.bootproof.core.ProjectModel;
import io.github.yoshwa006.bootproof.core.Rule;
import io.github.yoshwa006.bootproof.core.Severity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Finds Spring HTTP clients created without a timeout.
 *
 * <p>It only reports clients whose whole setup is visible. It doesn't yet follow an injected
 * {@code RestTemplateBuilder} or settings applied in another file.
 */
public final class MissingHttpTimeoutRule implements Rule {

    private static final String REST_TEMPLATE = "org.springframework.web.client.RestTemplate";
    private static final String REST_CLIENT = "org.springframework.web.client.RestClient";
    private static final String WEB_CLIENT = "org.springframework.web.reactive.function.client.WebClient";

    @Override
    public String id() {
        return "BP-039";
    }

    @Override
    public String title() {
        return "HTTP client with no timeout";
    }

    @Override
    public List<Finding> check(ProjectModel project) {
        List<Finding> findings = new ArrayList<>();
        for (JavaSource source : project.javaSources()) {
            if (source.imports(REST_TEMPLATE)) {
                checkRestTemplate(source, findings);
            }
            if (source.imports(REST_CLIENT)) {
                checkFluentClient(source, "RestClient", Set.of("requestFactory", "apply"), findings);
            }
            // WebClient timeouts are often set on each call with Mono.timeout, so any use of it is trusted.
            if (source.imports(WEB_CLIENT) && !calls(source, "timeout")) {
                checkFluentClient(source, "WebClient", Set.of("clientConnector", "exchangeFunction", "apply"), findings);
            }
        }
        return findings;
    }

    private void checkRestTemplate(JavaSource source, List<Finding> findings) {
        for (ObjectCreationExpr creation : source.unit().findAll(ObjectCreationExpr.class)) {
            boolean plain = creation.getType().getNameAsString().equals("RestTemplate")
                    && creation.getArguments().isEmpty()
                    && creation.getAnonymousClassBody().isEmpty();
            if (plain && !hasRequestFactory(source, creation)) {
                findings.add(finding(source, creation, "RestTemplate"));
            }
        }
    }

    private static boolean hasRequestFactory(JavaSource source, ObjectCreationExpr creation) {
        Optional<String> variable = assignedName(creation);
        return variable.isPresent()
                && source.unit().findAll(MethodCallExpr.class).stream()
                        .filter(call -> call.getNameAsString().equals("setRequestFactory"))
                        .anyMatch(call -> call.getScope().map(MissingHttpTimeoutRule::simpleName).equals(variable));
    }

    private static Optional<String> assignedName(Expression expression) {
        Node parent = expression.getParentNode().orElse(null);
        if (parent instanceof VariableDeclarator variable) {
            return Optional.of(variable.getNameAsString());
        }
        if (parent instanceof AssignExpr assignment) {
            return Optional.of(simpleName(assignment.getTarget()));
        }
        return Optional.empty();
    }

    private static String simpleName(Expression expression) {
        String text = expression.toString();
        return text.startsWith("this.") ? text.substring("this.".length()) : text;
    }

    /** Checks {@code Client.create(...)} and complete {@code Client.builder()...build()} chains. */
    private void checkFluentClient(
            JavaSource source, String client, Set<String> setsTimeout, List<Finding> findings) {
        for (MethodCallExpr call : source.unit().findAll(MethodCallExpr.class)) {
            if (call.getNameAsString().equals("create") && isStaticCallOn(call, client)) {
                boolean fromRestTemplate = call.getArguments().stream()
                        .anyMatch(argument -> argument.toString().toLowerCase().contains("template"));
                if (!fromRestTemplate) {
                    findings.add(finding(source, call, client));
                }
            } else if (call.getNameAsString().equals("build")) {
                Set<String> steps = new HashSet<>();
                MethodCallExpr current = call;
                while (current.getScope().orElse(null) instanceof MethodCallExpr previous) {
                    steps.add(current.getNameAsString());
                    current = previous;
                }
                boolean wholeChain = current.getNameAsString().equals("builder")
                        && current.getArguments().isEmpty()
                        && isStaticCallOn(current, client);
                if (wholeChain && steps.stream().noneMatch(setsTimeout::contains)) {
                    findings.add(finding(source, current, client));
                }
            }
        }
    }

    private static boolean isStaticCallOn(MethodCallExpr call, String client) {
        return call.getScope().map(Expression::toString).filter(client::equals).isPresent();
    }

    private static boolean calls(JavaSource source, String method) {
        return source.unit().findAll(MethodCallExpr.class).stream()
                .anyMatch(call -> call.getNameAsString().equals(method));
    }

    private Finding finding(JavaSource source, Node node, String client) {
        int line = node.getBegin().map(position -> position.line).orElse(1);
        String fix = client.equals("WebClient")
                ? "Set a response timeout on the HTTP connector, or call timeout(...) on each request."
                : "Set connect and read timeouts on its request factory.";
        return new Finding(
                id(),
                Severity.HIGH,
                source.file(),
                line,
                client + " is created with no timeout, so a slow service can block this app's threads or requests.",
                fix);
    }
}
