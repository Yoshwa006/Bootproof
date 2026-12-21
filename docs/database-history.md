# Database history

`project.database()` gives a rule the database as it looks after every Flyway SQL migration has run.

```java
DatabaseHistory database = project.database();

database.table("orders");                 // the table as it is now
database.removedTable("old_orders");      // what renamed or dropped it
database.changes();                       // every change, with its file and line

Table table = database.table("orders").orElseThrow();
table.column("status");                   // type, required, has a default
table.removedColumn("state");             // what renamed or dropped it
table.indexes();                          // indexes, primary keys and unique constraints
table.isUncertain();                      // true when the migrations don't tell the whole story
```

Use `JpaEntity.findAll(project.javaSources())` to get each entity's table and columns.

**Always check `isUncertain()` before you report that something is missing.** A script, stored procedure or manual
change may have created it. `removedColumn` is safe either way, because it points to a real change.

In tests, add a migration with `RuleTester.config("V1__create.sql", "CREATE TABLE ...")`.
