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

/// End-to-end tests for using imported types in rules: object construction,
/// static methods and static fields.
class ObjectConstructionE2ETest {

    private static final String IMPORTS = """
            imports {
                Shipment := work.spell.iskibal.e2e.Shipment
                ShipmentStatus := work.spell.iskibal.e2e.ShipmentStatus
                LocalDate := java.time.LocalDate
            }
            """;

    @Nested
    @DisplayName("Constructors")
    class Constructors {

        @Test
        @DisplayName("`Type new` calls the no-argument constructor")
        void noArgumentConstructor() throws Exception {
            CompiledRules rules = evaluate(IMPORTS + """
                    outputs {
                        shipment: Shipment
                    }
                    rule CREATE
                    when true
                    then shipment := Shipment new
                    end
                    """);

            assertThat(rules.<Shipment>getOutput("shipment").getDestination()).isEqualTo("unknown");
        }

        @Test
        @DisplayName("`Type new: a label: b` passes all arguments positionally, converting numbers")
        void constructorWithArguments() throws Exception {
            CompiledRules rules = evaluate(IMPORTS + """
                    outputs {
                        shipment: Shipment
                    }
                    rule CREATE
                    when true
                    then shipment := Shipment new: "Berlin" weight: 25
                    end
                    """);

            Shipment shipment = rules.getOutput("shipment");
            assertThat(shipment.getDestination()).isEqualTo("Berlin");
            assertThat(shipment.getWeight()).isEqualTo(25);
        }

        @Test
        @DisplayName("output initial values can construct objects")
        void outputInitialValue() throws Exception {
            CompiledRules rules = evaluate(IMPORTS + """
                    outputs {
                        shipment: Shipment := Shipment new: "Rome" weight: 3
                    }
                    """);

            assertThat(rules.<Shipment>getOutput("shipment").getDestination()).isEqualTo("Rome");
        }
    }

    @Nested
    @DisplayName("Static methods")
    class StaticMethods {

        @Test
        @DisplayName("unary and keyword messages to a type call static methods")
        void staticMethods() throws Exception {
            CompiledRules rules = evaluate(IMPORTS + """
                    outputs {
                        today: LocalDate
                        deadline: LocalDate
                    }
                    rule DATES
                    when true
                    then
                        today := LocalDate now
                        deadline := LocalDate parse: "2025-12-31"
                    end
                    """);

            assertThat(rules.<LocalDate>getOutput("today")).isNotNull();
            assertThat(rules.<LocalDate>getOutput("deadline")).isEqualTo(LocalDate.of(2025, 12, 31));
        }

        @Test
        @DisplayName("multi-keyword messages fall back to the first keyword for positional Java APIs")
        void positionalJavaApi() throws Exception {
            CompiledRules rules = evaluate(IMPORTS + """
                    outputs {
                        leapDay: LocalDate
                        express: Shipment
                    }
                    rule CREATE
                    when true
                    then
                        leapDay := LocalDate of: 2024 month: 2 day: 29
                        express := Shipment express: "Paris" weight: 5
                    end
                    """);

            assertThat(rules.<LocalDate>getOutput("leapDay")).isEqualTo(LocalDate.of(2024, 2, 29));
            Shipment express = rules.getOutput("express");
            assertThat(express.getDestination()).isEqualTo("Paris");
            assertThat(express.getPriority()).isEqualTo(1);
        }

        @ParameterizedTest(name = "{0} is overdue: {1}")
        @CsvSource({"2024-12-31, false", "2025-01-01, false", "2025-01-02, true"})
        @DisplayName("results of static methods can be compared")
        void comparison(LocalDate deliveryDate, boolean expected) throws Exception {
            CompiledRules rules = evaluate(IMPORTS + """
                    facts {
                        deliveryDate: LocalDate
                    }
                    outputs {
                        overdue: Boolean := false
                    }
                    rule OVERDUE
                    when deliveryDate > (LocalDate of: 2025 month: 1 day: 1)
                    then overdue := true
                    end
                    """, deliveryDate);

            assertThat(rules.<Boolean>getOutput("overdue")).isEqualTo(expected);
        }
    }

    @Nested
    @DisplayName("Static fields")
    class StaticFields {

        private static final String SOURCE = IMPORTS + """
                facts {
                    shipment: Shipment
                }
                outputs {
                    overweight: Boolean := false
                    nothingDestination: String
                }
                rule OVERWEIGHT
                when shipment.weight > Shipment.MAX_WEIGHT
                then overweight := true
                end
                rule DELIVER
                when shipment.status = ShipmentStatus.SHIPPED
                then shipment.status := ShipmentStatus.DELIVERED
                end
                rule NOTHING
                when true
                then nothingDestination := Shipment.NONE.destination
                end
                """;

        @Test
        @DisplayName("constants and enum constants can be read, compared and assigned")
        void constants() throws Exception {
            var shipment = new Shipment("Oslo", 1500);
            shipment.setStatus(ShipmentStatus.SHIPPED);

            CompiledRules rules = evaluate(SOURCE, shipment);

            assertThat(rules.<Boolean>getOutput("overweight")).isTrue();
            assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
            assertThat(rules.<String>getOutput("nothingDestination")).isEqualTo("none");
        }

        @Test
        @DisplayName("non-matching conditions leave the facts untouched")
        void nonMatching() throws Exception {
            var shipment = new Shipment("Oslo", 10);

            CompiledRules rules = evaluate(SOURCE, shipment);

            assertThat(rules.<Boolean>getOutput("overweight")).isFalse();
            assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.PENDING);
        }
    }

    @Nested
    @DisplayName("Java interop for instance messages")
    class InstanceMessages {

        @Test
        @DisplayName("numeric arguments are converted to primitive parameters, preferring wider overloads")
        void argumentConversion() throws Exception {
            var shipment = new Shipment("Oslo", 10);

            CompiledRules rules = evaluate(IMPORTS + """
                    facts {
                        shipment: Shipment
                    }
                    outputs {
                        description: String
                    }
                    rule PRIORITIZE
                    when true
                    then
                        shipment raisePriority: 2
                        description := shipment describe: 3
                    end
                    """, shipment);

            assertThat(shipment.getPriority()).isEqualTo(2);
            assertThat(rules.<String>getOutput("description")).isEqualTo("long:3");
        }
    }

    @Nested
    @DisplayName("Semantic errors")
    class SemanticErrors {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = ';', textBlock = """
                type used as value              ; result := Shipment                       ; cannot be used as a value
                assignment to static field      ; Shipment.MAX_WEIGHT := 3                 ; Cannot assign to static field
                local variable shadowing a type ; let Shipment := 3                        ; shadows imported type
                block parameter shadowing type  ; result := #(1) where: [:Shipment | true] ; shadows imported type
                """)
        void rejected(String name, String statement, String expectedError) {
            String source = IMPORTS + """
                    outputs {
                        result: Object
                    }
                    rule R
                    when true
                    then
                        %s
                    end
                    """.formatted(statement);

            RuleTestResult result = RuleTestBuilder.forSource(source).build();

            assertThat(result).isInstanceOf(RuleTestResult.AnalysisFailure.class);
            assertThat(result.getErrors()).anyMatch(e -> e.contains(expectedError));
        }

        @Test
        @DisplayName("facts must not reuse the name of an import alias")
        void factNamedLikeImport() {
            String source = IMPORTS + """
                    facts {
                        Shipment: Shipment
                    }
                    """;

            RuleTestResult result = RuleTestBuilder.forSource(source).build();

            assertThat(result).isInstanceOf(RuleTestResult.AnalysisFailure.class);
            assertThat(result.getErrors()).anyMatch(e -> e.contains("Import alias conflicts"));
        }
    }

    private static CompiledRules evaluate(String source, Object... facts) throws Exception {
        RuleTestResult result = RuleTestBuilder.forSource(source).withFacts(facts).build();
        assertThat(result.isSuccess()).as(result::toString).isTrue();
        CompiledRules rules = result.rules().orElseThrow();
        rules.evaluate();
        return rules;
    }
}
