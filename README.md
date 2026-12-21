# Bootproof

Finds Spring Boot problems that pass tests but fail in production.

**Status:** early development. Not on Maven Central yet.

## Rules

| ID | Finds |
|---|---|
| `BP-039` | `RestTemplate`, `RestClient` or `WebClient` created with no timeout |
| `BP-068` | Sensitive actuator endpoints exposed over HTTP |
| `BP-069` | Passwords or keys written in Spring config |

## Options

| Option | Default | Meaning |
|---|---|---|
| `-Dbootproof.failOn` | `HIGH` | Lowest severity that fails the build: `LOW`, `MEDIUM`, `HIGH` or `NEVER` |
| `-Dbootproof.skip` | `false` | Skips the scan |

## Add a rule

1. Implement `Rule` in `bootproof-rules`.
2. Add its class name to `META-INF/services/io.github.yoshwa006.bootproof.core.Rule`.
3. Test good and bad code with `RuleTester`.

## Modules

| Module | Job |
|---|---|
| `bootproof-core` | Project model, file readers and rule engine |
| `bootproof-rules` | One class per rule |
| `bootproof-testkit` | Helpers for testing rules |
| `bootproof-maven-plugin` | Runs the scanner in a Maven build |

## Build

You need JDK 17 or newer (25 LTS recommended). You don't need to install Maven: the wrapper downloads it.

```
mvnw.cmd verify      Windows
sh ./mvnw verify     macOS and Linux
```

To see it catch problems, run `mvnw.cmd install`, then:

```
mvnw.cmd -f samples/broken-app/pom.xml io.github.yoshwa006:bootproof-maven-plugin:0.1.0-SNAPSHOT:check
```

## Licence

Apache 2.0
