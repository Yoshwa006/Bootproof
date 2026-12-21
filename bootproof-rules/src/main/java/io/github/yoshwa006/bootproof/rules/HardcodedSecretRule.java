package io.github.yoshwa006.bootproof.rules;

import io.github.yoshwa006.bootproof.core.ConfigDocument;
import io.github.yoshwa006.bootproof.core.ConfigDocument.Entry;
import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.core.ProjectModel;
import io.github.yoshwa006.bootproof.core.Rule;
import io.github.yoshwa006.bootproof.core.Severity;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds passwords and keys written directly in Spring config. It never prints the value. */
public final class HardcodedSecretRule implements Rule {

    private static final Pattern SECRET_KEY =
            Pattern.compile(".*(?:password|passwd|pwd|secret|secretkey|apikey|privatekey|accesstoken|authtoken)");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{[^:}]+(?::(.*))?}");
    private static final Pattern NOT_A_SECRET = Pattern.compile(
            "true|false|/.*|(?:https?|file|classpath):.*|ENC\\(.*\\)|@.*@|\\{(?!noop}).+", Pattern.DOTALL);

    @Override
    public String id() {
        return "BP-069";
    }

    @Override
    public String title() {
        return "Password or key in config";
    }

    @Override
    public List<Finding> check(ProjectModel project) {
        List<Finding> findings = new ArrayList<>();
        for (ConfigDocument document : project.config()) {
            for (Entry entry : document.entries()) {
                if (SECRET_KEY.matcher(entry.normalizedKey()).matches()) {
                    checkValue(document, entry, findings);
                }
            }
        }
        return findings;
    }

    private void checkValue(ConfigDocument document, Entry entry, List<Finding> findings) {
        String value = entry.value();
        Matcher placeholder = PLACEHOLDER.matcher(value);
        boolean isFallback = placeholder.matches();
        if (isFallback) {
            value = placeholder.group(1) == null ? "" : placeholder.group(1);
        }
        if (value.isBlank() || value.contains("${") || NOT_A_SECRET.matcher(value).matches()) {
            return;
        }
        Severity severity = document.isDevelopmentOnly() ? Severity.LOW : isFallback ? Severity.MEDIUM : Severity.HIGH;
        findings.add(new Finding(
                id(),
                severity,
                document.file(),
                entry.line(),
                "'" + entry.key() + "' has a " + (isFallback ? "fallback value" : "value") + " written in the file.",
                "Read it from an environment variable or a secret store. If it was ever committed, change it too."));
    }
}
