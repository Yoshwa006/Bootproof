package io.github.yoshwa006.bootproof.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.yoshwa006.bootproof.core.Finding;
import io.github.yoshwa006.bootproof.core.Severity;
import io.github.yoshwa006.bootproof.testkit.RuleTester;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FloatingPointMoneyRuleTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "double totalAmount;",
        "Float unitPrice;",
        "double price;",
        "double salary;",
        "float accountBalance;",
        "Double paymentFee;",
        "double taxAmount, discountPercent;"
    })
    void reportsFloatingPointMoney(String field) {
        List<Finding> findings = scan(field);

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).ruleId()).isEqualTo("BP-087");
        assertThat(findings.get(0).severity()).isEqualTo(Severity.MEDIUM);
        assertThat(findings.get(0).line()).isEqualTo(2);
        assertThat(findings.get(0).fix()).contains("BigDecimal");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "java.math.BigDecimal totalAmount;",
        "double discountPercent;",
        "long amountInPaise;",
        "int priceCount;",
        "double coffeeTemperature;",
        "double exchangeRate;",
        "float weight;",
        "double score;"
    })
    void acceptsExactTypesAndNonMoney(String field) {
        assertThat(scan(field)).isEmpty();
    }

    @Test
    void reportsRecordComponents() {
        List<Finding> findings = RuleTester.of(new FloatingPointMoneyRule())
                .java("Invoice.java", "record Invoice(double totalAmount, long amountInPaise) {}")
                .scan();

        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).message()).contains("totalAmount");
    }

    private static List<Finding> scan(String field) {
        return RuleTester.of(new FloatingPointMoneyRule())
                .java("Invoice.java", "class Invoice {\n" + field + "\n}")
                .scan();
    }
}
