# Bootproof

Finds Spring Boot problems that pass tests but fail in production.

**Status:** project setup only. No rules exist yet.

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

To try the placeholder goal, run `mvnw.cmd install`, then:

```
mvnw.cmd io.github.yoshwa006:bootproof-maven-plugin:0.1.0-SNAPSHOT:check
```

## Licence

Apache 2.0
