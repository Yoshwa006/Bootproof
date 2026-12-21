package io.github.yoshwa006.bootproof.maven;

import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.core.ProjectModel;
import io.github.yoshwa006.bootproof.core.ProjectReader;
import io.github.yoshwa006.bootproof.core.Rule;
import io.github.yoshwa006.bootproof.core.Scanner;
import io.github.yoshwa006.bootproof.core.Severity;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;

/** Scans the project and fails the build when it finds a serious problem. */
@Mojo(name = "check", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true)
public class CheckMojo extends AbstractMojo {

    /** When the build fails. */
    public enum FailOn {
        LOW,
        MEDIUM,
        HIGH,
        NEVER
    }

    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;

    /** Lowest severity that fails the build: LOW, MEDIUM, HIGH or NEVER. */
    @Parameter(property = "bootproof.failOn", defaultValue = "HIGH")
    private FailOn failOn;

    /** Skips the scan. */
    @Parameter(property = "bootproof.skip", defaultValue = "false")
    private boolean skip;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (skip) {
            getLog().info("Bootproof skipped.");
            return;
        }
        if ("pom".equals(project.getPackaging())) {
            return;
        }

        Scanner scanner = Scanner.withInstalledRules(Rule.class.getClassLoader());
        ProjectModel model = readProject();
        List<Finding> findings;
        try {
            findings = scanner.scan(model);
        } catch (IllegalStateException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }

        model.unreadable().forEach(problem -> getLog().warn("Not checked: " + problem));
        findings.forEach(this::print);
        getLog().info("Bootproof ran " + scanner.ruleCount() + " rules on " + model.javaSources().size()
                + " Java files. Problems found: " + findings.size());

        long blocking = findings.stream().filter(this::failsBuild).count();
        if (blocking > 0) {
            throw new MojoFailureException("Bootproof found " + blocking + " problem(s) at or above " + failOn + ".");
        }
    }

    private ProjectModel readProject() throws MojoExecutionException {
        Path buildFolder = Path.of(project.getBuild().getDirectory());
        List<Path> javaFolders = project.getCompileSourceRoots().stream()
                .map(Path::of)
                .filter(folder -> !folder.startsWith(buildFolder)) // Generated code isn't the team's to fix.
                .toList();
        List<Path> resourceFolders = project.getResources().stream()
                .map(resource -> Path.of(resource.getDirectory()))
                .toList();
        try {
            return new ProjectReader(project.getBasedir().toPath()).read(javaFolders, resourceFolders);
        } catch (IOException e) {
            throw new MojoExecutionException("Bootproof could not read the project", e);
        }
    }

    private boolean failsBuild(Finding finding) {
        return failOn != FailOn.NEVER && finding.severity().isAtLeast(Severity.valueOf(failOn.name()));
    }

    private void print(Finding finding) {
        String text = String.format("%s %s %s:%d%n    %s%n    Fix: %s", finding.severity(), finding.ruleId(),
                finding.file(), finding.line(), finding.message(), finding.fix());
        if (failsBuild(finding)) {
            getLog().error(text);
        } else {
            getLog().warn(text);
        }
    }
}
