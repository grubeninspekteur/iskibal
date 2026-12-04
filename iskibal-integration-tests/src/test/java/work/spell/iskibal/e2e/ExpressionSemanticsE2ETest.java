package work.spell.iskibal.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import module java.base;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import work.spell.iskibal.testing.CompiledRules;
import work.spell.iskibal.testing.RuleTestBuilder;
import work.spell.iskibal.testing.RuleTestResult;

/// End-to-end tests for the runtime semantics of arithmetic, comparison and
/// membership expressions.
class ExpressionSemanticsE2ETest {

    @Nested
    @DisplayName("Division")
    class Division {

        private static final String SOURCE = """
                outputs {
                    third: BigDecimal
                    half: BigDecimal
                }
                rule DIV
                when true
                then
                    third := 1 / 3
                    half := 10 / 4
                end
                """;

        @Test
        @DisplayName("non-terminating division is rounded instead of failing")
        void nonTerminatingDivision() throws Exception {
            CompiledRules rules = evaluate(RuleTestBuilder.forSource(SOURCE));

            assertThat(rules.<BigDecimal>getOutput("third"))
                    .isEqualTo(new BigDecimal("0.3333333333333333333333333333333333"));
            assertThat(rules.<BigDecimal>getOutput("half")).isEqualTo(new BigDecimal("2.5"));
        }

        @Test
        @DisplayName("precision and rounding mode can be configured")
        void configurableMathContext() throws Exception {
            CompiledRules rules = evaluate(
                    RuleTestBuilder.forSource(SOURCE).withMathContext(new MathContext(4, RoundingMode.UP)));

            assertThat(rules.<BigDecimal>getOutput("third")).isEqualTo(new BigDecimal("0.3334"));
        }
    }

    @Nested
    @DisplayName("Comparison")
    class Comparison {

        @ParameterizedTest(name = "{0} < Bob is {1}")
        @CsvSource({"Alice, true", "Bob, false", "Carol, false"})
        @DisplayName("strings are compared lexicographically")
        void strings(String name, boolean expected) throws Exception {
            String source = """
                    facts {
                        customer: work.spell.iskibal.e2e.Customer
                    }
                    outputs {
                        result: Boolean := false
                    }
                    rule CMP
                    when
                        customer.name < "Bob"
                    then
                        result := true
                    end
                    """;
            CompiledRules rules = evaluate(RuleTestBuilder.forSource(source).withFact(new Customer(name, 30)));

            assertThat(rules.<Boolean>getOutput("result")).isEqualTo(expected);
        }

        @ParameterizedTest(name = "expiry {0} is expired: {1}")
        @CsvSource({"2024-12-31, true", "2025-01-01, false", "2025-06-30, false"})
        @DisplayName("dates are compared chronologically")
        void dates(LocalDate expiry, boolean expected) throws Exception {
            String source = """
                    facts {
                        expiry: java.time.LocalDate
                        today: java.time.LocalDate
                    }
                    outputs {
                        expired: Boolean := false
                    }
                    rule EXPIRED
                    when
                        expiry < today
                    then
                        expired := true
                    end
                    """;
            CompiledRules rules = evaluate(
                    RuleTestBuilder.forSource(source).withFacts(expiry, LocalDate.of(2025, 1, 1)));

            assertThat(rules.<Boolean>getOutput("expired")).isEqualTo(expected);
        }

        @Test
        @DisplayName("comparisons with null values do not match instead of failing")
        void nullOperands() throws Exception {
            String source = """
                    outputs {
                        limit: BigDecimal
                        above: Boolean := false
                        below: Boolean := false
                    }
                    rule ABOVE
                    when
                        limit > 1
                    then
                        above := true
                    end
                    rule BELOW
                    when
                        limit <= 1
                    then
                        below := true
                    end
                    """;
            CompiledRules rules = evaluate(RuleTestBuilder.forSource(source));

            assertThat(rules.<Boolean>getOutput("above")).isFalse();
            assertThat(rules.<Boolean>getOutput("below")).isFalse();
        }
    }

    @Nested
    @DisplayName("Membership")
    class Membership {

        @ParameterizedTest(name = "age {0} -> {1}")
        @CsvSource({"17, false", "18, true", "30, true", "65, true", "66, false"})
        @DisplayName("ranges contain int-typed fact values")
        void rangeContainsIntProperty(int age, boolean expected) throws Exception {
            String source = """
                    facts {
                        customer: work.spell.iskibal.e2e.Customer
                    }
                    outputs {
                        workingAge: Boolean := false
                    }
                    rule WORKING_AGE
                    when
                        #{18..65} contains: customer.age
                    then
                        workingAge := true
                    end
                    """;
            CompiledRules rules = evaluate(RuleTestBuilder.forSource(source).withFact(new Customer("Alice", age)));

            assertThat(rules.<Boolean>getOutput("workingAge")).isEqualTo(expected);
        }

        @ParameterizedTest(name = "age {0} -> {1}")
        @CsvSource({"10, true", "21, true", "30, false", "1000000, true"})
        @DisplayName("set literals mixing ranges and elements contain int-typed values")
        void setLiteralContainsIntProperty(int age, boolean expected) throws Exception {
            String source = """
                    facts {
                        customer: work.spell.iskibal.e2e.Customer
                    }
                    outputs {
                        special: Boolean := false
                    }
                    rule SPECIAL
                    when
                        #{1..20, 21, 100000..1000000} contains: customer.age
                    then
                        special := true
                    end
                    """;
            CompiledRules rules = evaluate(RuleTestBuilder.forSource(source).withFact(new Customer("Alice", age)));

            assertThat(rules.<Boolean>getOutput("special")).isEqualTo(expected);
        }

        @Test
        @DisplayName("strings support substring checks")
        void stringContains() throws Exception {
            String source = """
                    facts {
                        customer: work.spell.iskibal.e2e.Customer
                    }
                    outputs {
                        result: Boolean := false
                    }
                    rule SUBSTRING
                    when
                        customer.name contains: "lic"
                    then
                        result := true
                    end
                    """;
            CompiledRules rules = evaluate(RuleTestBuilder.forSource(source).withFact(new Customer("Alice", 30)));

            assertThat(rules.<Boolean>getOutput("result")).isTrue();
        }
    }

    @Nested
    @DisplayName("Implicit parameter blocks")
    class ImplicitParameterBlocks {

        @Test
        @DisplayName("keyword messages are sent to the property of the implicit parameter")
        void keywordMessage() throws Exception {
            String source = """
                    facts {
                        cart: work.spell.iskibal.e2e.ShoppingCart
                    }
                    outputs {
                        count: Integer
                    }
                    rule COUNT
                    when true
                    then
                        count := (cart.items where: [| name startsWith: "A"]) size
                    end
                    """;
            var cart = new ShoppingCart(List.of(new CartItem("Apple", BigDecimal.ONE, true),
                    new CartItem("Avocado", BigDecimal.TWO, true), new CartItem("Banana", BigDecimal.TEN, true)));
            CompiledRules rules = evaluate(RuleTestBuilder.forSource(source).withFact(cart));

            assertThat(rules.<Integer>getOutput("count")).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("Rule declarations")
    class RuleDeclarations {

        @Test
        @DisplayName("rules without description compile")
        void ruleWithoutDescription() throws Exception {
            String source = """
                    outputs {
                        fired: Boolean := false
                    }
                    rule NO_DESCRIPTION
                    when true
                    then
                        fired := true
                    end
                    """;
            CompiledRules rules = evaluate(RuleTestBuilder.forSource(source));

            assertThat(rules.<Boolean>getOutput("fired")).isTrue();
        }

        @Test
        @DisplayName("output initial values are converted to the declared numeric type")
        void numericOutputInitialValues() throws Exception {
            String source = """
                    outputs {
                        count: Integer := 0
                        big: Long := 12
                    }
                    """;
            CompiledRules rules = evaluate(RuleTestBuilder.forSource(source));

            assertThat(rules.<Integer>getOutput("count")).isZero();
            assertThat(rules.<Long>getOutput("big")).isEqualTo(12L);
        }

        @Test
        @DisplayName("decision table rows must not reuse the ID of another rule")
        void decisionTableRowIdClash() {
            String source = """
                    facts {
                        customer: work.spell.iskibal.e2e.Customer
                    }
                    outputs {
                        category: String
                    }
                    rule ADULT
                    when customer.age >= 18
                    then category := "adult"
                    end
                    decision table CATEGORIES {
                    | ID    | WHEN         | THEN        |
                    |       | customer.age | category := |
                    | ----- | ------------ | ----------- |
                    | ADULT | >= 21        | "adult"     |
                    }
                    """;
            var result = RuleTestBuilder.forSource(source).withFact(new Customer("Alice", 30)).build();

            assertThat(result).isInstanceOf(RuleTestResult.AnalysisFailure.class);
            assertThat(result.getErrors()).anyMatch(e -> e.contains("conflicts with another rule ID"));
        }
    }

    private static CompiledRules evaluate(RuleTestBuilder builder) throws Exception {
        RuleTestResult result = builder.build();
        assertThat(result.isSuccess()).as(result::toString).isTrue();
        CompiledRules rules = result.rules().orElseThrow();
        rules.evaluate();
        return rules;
    }
}
