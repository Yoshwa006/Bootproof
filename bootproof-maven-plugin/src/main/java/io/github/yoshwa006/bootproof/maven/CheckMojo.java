package io.github.yoshwa006.bootproof.maven;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/** Placeholder for {@code bootproof:check}. Maven needs at least one goal to build a plugin. */
@Mojo(name = "check", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true)
public class CheckMojo extends AbstractMojo {

    /** Skips the scan. */
    @Parameter(property = "bootproof.skip", defaultValue = "false")
    private boolean skip;

    @Override
    public void execute() {
        if (skip) {
            getLog().info("Bootproof skipped.");
            return;
        }
        getLog().warn("Bootproof has no rules yet. Nothing was checked.");
    }
}
