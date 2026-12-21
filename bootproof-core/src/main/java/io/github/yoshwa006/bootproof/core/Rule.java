package io.github.yoshwa006.bootproof.core;

import java.util.List;

/**
 * One safety check.
 *
 * <p>Rules need a public no-argument constructor and are found with {@link java.util.ServiceLoader}, so a company
 * can add its own rules in a separate JAR.
 */
public interface Rule {

    /** Unique and permanent, such as {@code BP-039}. */
    String id();

    /** Short name of the problem, such as "HTTP call with no timeout". */
    String title();

    /** Returns every problem found, or an empty list. */
    List<Finding> check(ProjectModel project);
}
