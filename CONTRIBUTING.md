# Contributing to Bootproof

Bootproof scans Spring Boot projects for problems that pass tests but fail in production.

## Set up

You need Git and JDK 17 or newer. You don't need to install Maven or Spring.

1. Fork this repository on GitHub.
2. Clone **your fork** and create a branch:

   ```
   git clone https://github.com/YOUR-USERNAME/Bootproof.git
   cd Bootproof
   git switch -c short-name-of-your-change
   ```

3. Check that everything passes before you change anything:

   ```
   .\mvnw.cmd verify      Windows
   sh ./mvnw verify       macOS and Linux
   ```

## How Bootproof works

1. `ProjectReader` reads Java and Spring config files into a `ProjectModel`.
2. Each `Rule` looks at the model and returns `Finding` objects.
3. `CheckMojo`, the Maven command, prints the findings and fails the build if any are serious.

Java files are parsed with [JavaParser](https://javaparser.org), so a rule works with classes, methods and
annotations instead of raw text.

## Add a rule

Use `HardcodedSecretRule` (config) or `MissingHttpTimeoutRule` (Java) as your example.

1. Create `YourRule.java` in `bootproof-rules/src/main/java/io/github/yoshwa006/bootproof/rules`.
2. Add its full class name to
   `bootproof-rules/src/main/resources/META-INF/services/io.github.yoshwa006.bootproof.core.Rule`,
   in alphabetical order.
3. Create `YourRuleTest.java` with `RuleTester`. Test code that must be reported **and** code that must not be.
4. Create `docs/rules/BP-000.md` with your rule's ID: the problem, a bad example, a good example, and known limits.

## Severity

| Level | Use it when |
|---|---|
| `HIGH` | It is almost certainly wrong and can cause an outage, data loss or a security problem. It fails the build. |
| `MEDIUM` | It is probably wrong, but there are valid reasons for it. |
| `LOW` | It is worth a look. |

**When you aren't sure, report nothing or use a lower level.** People uninstall tools that raise false alarms.

## Pull request rules

- Never mix two issues in one pull request. Make a new branch for each one.
- A small issue is one pull request. A big project is one pull request for each step.
- Write it yourself and be ready to explain every line. If you used an AI tool, you still need to understand and test it.
- Never copy code from your employer or from a project whose licence doesn't allow it.
- Never put real passwords, keys or customer data in tests.
- Write `Closes #ISSUE-NUMBER` in the description. For a big project, write `Part of #ISSUE-NUMBER`, and use `Closes`
  only in the last one.
- `verify` must pass on your computer and on GitHub.

If the services file conflicts with another pull request, keep both lines.
