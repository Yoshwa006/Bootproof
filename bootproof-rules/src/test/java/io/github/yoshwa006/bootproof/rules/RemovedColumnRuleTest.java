package io.github.yoshwa006.bootproof.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.testkit.RuleTester;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RemovedColumnRuleTest {

    private static final String MIGRATIONS = """
            CREATE TABLE orders (id int, order_status text, customer_id int, note text);
            CREATE TABLE customers (id int, note text);
            ALTER TABLE orders RENAME COLUMN order_status TO state;
            ALTER TABLE orders DROP COLUMN note;
            ALTER TABLE orders RENAME COLUMN customer_id TO buyer_id;
            """;

    @ParameterizedTest
    @ValueSource(strings = {
        "String orderStatus;",
        "@Column(name = \"order_status\") String status;",
        "@ManyToOne Customer customer;",
        "@ManyToOne @JoinColumn(name = \"customer_id\") Customer buyer;",
        "String note;"
    })
    void reportsEntityFields(String field) {
        List<Finding> findings = entity(field);

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).line()).isEqualTo(5);
        assertThat(findings.get(0).message()).contains("V1__all.sql", "Order.");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "@Column(name = \"state\") String orderStatus;",
        "@Transient String note;",
        "static String note;",
        "@OneToMany List<Note> note;",
        "@Column(name = Columns.NOTE) String note;",
        "String neverExisted;"
    })
    void acceptsOtherFields(String field) {
        assertThat(entity(field)).isEmpty();
    }

    @Test
    void explainsTheRename() {
        assertThat(entity("String orderStatus;").get(0).message()).isEqualTo("Column 'orders.order_status' was renamed"
                + " to 'state' in V1__all.sql (line 3), but Order.orderStatus still uses it.");
    }

    @Test
    void checksFieldsOfAMappedParentClass() {
        List<Finding> findings = tester()
                .java("Base.java", "import jakarta.persistence.*;\n@MappedSuperclass class Base {\nString note; }")
                .java("Order.java", "import jakarta.persistence.*;\n@Entity @Table(name = \"orders\") class Order extends Base {}")
                .scan();

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).file()).hasFileName("Base.java");
    }

    @Test
    void reportsARemovedTable() {
        List<Finding> findings = RuleTester.of(new RemovedColumnRule())
                .config("V1__a.sql", "create table orders (id int); alter table orders rename to purchases;")
                .java("Order.java", "import jakarta.persistence.*;\n@Entity @Table(name = \"orders\") class Order {}")
                .scan();

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).startsWith("Table 'orders' was renamed to 'purchases'");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "@Query(value = \"select o.order_status from orders o\", nativeQuery = true)",
        "@NativeQuery(\"select * from orders where id = 1 \" + \"and order_status = 'NEW'\")",
        "@Query(nativeQuery = true, value = \"update orders set order_status = 'X'\")"
    })
    void reportsNativeQueries(String annotation) {
        assertThat(query(annotation)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "@Query(\"select o.order_status from orders o\")",
        "@Query(value = \"select state as order_status from orders\", nativeQuery = true)",
        "@Query(value = \"select state order_status from orders order by order_status\", nativeQuery = true)",
        "@Query(value = \"select c.note from orders o join customers c on c.id = o.id\", nativeQuery = true)",
        "@Query(value = \"select x.order_status from orders o join elsewhere x on true\", nativeQuery = true)",
        "@Query(value = \"select 'order_status' from orders\", nativeQuery = true)"
    })
    void acceptsOtherQueries(String annotation) {
        assertThat(query(annotation)).isEmpty();
    }

    @Test
    void checksJdbcCalls() {
        assertThat(tester()
                        .java("Orders.java", "import org.springframework.jdbc.core.JdbcTemplate;\nclass Orders {"
                                + " Object all(JdbcTemplate db) { return db.queryForList(\"select note from orders\"); } }")
                        .scan())
                .hasSize(1);
    }

    private static List<Finding> entity(String field) {
        return tester().java("Order.java", "import jakarta.persistence.*;\n@Entity\n@Table(name = \"orders\")\nclass Order {\n"
                + field + "\n}").scan();
    }

    private static List<Finding> query(String annotation) {
        return tester().java("Orders.java", "interface Orders {\n" + annotation + "\nObject run(); }").scan();
    }

    private static RuleTester tester() {
        return RuleTester.of(new RemovedColumnRule()).config("V1__all.sql", MIGRATIONS);
    }
}
