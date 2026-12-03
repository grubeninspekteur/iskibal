package work.spell.iskibal.compiler.java;

import static org.assertj.core.api.Assertions.assertThat;

import module java.base;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import module iskibal.rule.model;
import work.spell.iskibal.compiler.java.api.CompilationResult;
import work.spell.iskibal.compiler.java.api.JavaCompiler;
import work.spell.iskibal.compiler.java.api.JavaCompilerOptions;
import work.spell.iskibal.compiler.java.internal.JavaCompilerImpl;
import work.spell.iskibal.model.Expression.Assignment;
import work.spell.iskibal.model.Expression.Binary;
import work.spell.iskibal.model.Expression.Identifier;
import work.spell.iskibal.model.Expression.Literal;
import work.spell.iskibal.model.Expression.MessageSend;
import work.spell.iskibal.model.Expression.Navigation;

class JavaCompilerTest {

    private JavaCompiler compiler;
    private JavaCompilerOptions options;

    @BeforeEach
    void setUp() {
        compiler = new JavaCompilerImpl();
        options = JavaCompilerOptions.of("com.example.rules", "GeneratedRules", true);
    }

    @Nested
    @DisplayName("Type references without type information")
    class TypeReferences {

        @Test
        @DisplayName("generates constructor calls, static calls and static field access")
        void typeReferences() {
            var shipment = new Identifier("Shipment");
            var module = new RuleModule.Default(List.of(new Import.Definition("Shipment", "org.acme.Shipment")),
                    List.of(), List.of(), List.of(new Output.Definition("result", "Object", null, null)), List.of(),
                    List.of(new Rule.SimpleRule("R1", null, List.of(),
                            List.of(assign(new MessageSend.UnaryMessage(shipment, "new")),
                                    assign(new MessageSend.KeywordMessage(shipment,
                                            List.of(new MessageSend.KeywordMessage.KeywordPart("new",
                                                    new Literal.StringLiteral("Berlin")),
                                                    new MessageSend.KeywordMessage.KeywordPart("weight",
                                                            new Literal.NumberLiteral(BigDecimal.TEN))))),
                                    assign(new MessageSend.UnaryMessage(shipment, "defaultShipment")),
                                    assign(new MessageSend.KeywordMessage(shipment,
                                            List.of(new MessageSend.KeywordMessage.KeywordPart("to",
                                                    new Literal.StringLiteral("Paris")),
                                                    new MessageSend.KeywordMessage.KeywordPart("express",
                                                            new Literal.BooleanLiteral(true))))),
                                    assign(new Navigation(shipment, List.of("NONE", "destination")))),
                            List.of())));

            CompilationResult result = compiler.compile(module, JavaCompilerOptions.of("", "Rules", false));

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getSourceFiles().orElseThrow().values().iterator().next())
                    .contains("this.result = new org.acme.Shipment();")
                    .contains("this.result = new org.acme.Shipment(\"Berlin\", new java.math.BigDecimal(\"10\"));")
                    .contains("this.result = org.acme.Shipment.defaultShipment();")
                    .contains("this.result = org.acme.Shipment.toExpress(\"Paris\", true);")
                    .contains("this.result = org.acme.Shipment.NONE.getDestination();");
        }

        private static Statement assign(Expression value) {
            return new Statement.ExpressionStatement(new Assignment(new Identifier("result"), value));
        }
    }

    @Nested
    @DisplayName("Simple Rule Compilation")
    class SimpleRuleCompilation {

        @Test
        @DisplayName("Compiles simple rule with when/then sections")
        void compilesSimpleRule() {
            var module = new RuleModule.Default(
                    List.of(), List.of(new Fact.Definition("item", "Item",
                            "An item")),
                    List.of(),
                    List.of(new Output.Definition(
                            "discount", "BigDecimal", new Literal.NumberLiteral(BigDecimal.ZERO), "Discount")),
                    List.of(),
                    List.of(new Rule.SimpleRule("WIG1", "Wiggly doll discount",
                            List.of(new Statement.ExpressionStatement(
                                    new Binary(new Navigation(new Identifier("item"), List.of("type")),
                                            Binary.Operator.EQUALS, new Literal.StringLiteral("WigglyDoll")))),
                            List.of(new Statement.ExpressionStatement(new Assignment(new Identifier("discount"),
                                    new Literal.NumberLiteral(new BigDecimal("10"))))),
                            List.of())));

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isTrue();
            String source = result.getSourceFiles().orElseThrow().get("com/example/rules/GeneratedRules.java");
            assertThat(source).contains("package com.example.rules;");
            assertThat(source).contains("public class GeneratedRules");
            assertThat(source).contains("private final Item item;");
            assertThat(source).contains("private BigDecimal discount;");
            assertThat(source).contains("private void rule_WIG1()");
            assertThat(source).contains("equalsNumericAware(item.getType(), \"WigglyDoll\")");
        }

        @Test
        @DisplayName("Compiles rule with else section")
        void compilesRuleWithElse() {
            var module = new RuleModule.Default(List.of(), List.of(new Fact.Definition("item", "Item", "")), List.of(),
                    List.of(new Output.Definition("result", "String", new Literal.StringLiteral("default"), "")),
                    List.of(),
                    List.of(new Rule.SimpleRule("R1", "Rule with else",
                            List.of(new Statement.ExpressionStatement(new Binary(new Identifier("item"),
                                    Binary.Operator.NOT_EQUALS, new Literal.NullLiteral()))),
                            List.of(new Statement.ExpressionStatement(
                                    new Assignment(new Identifier("result"), new Literal.StringLiteral("found")))),
                            List.of(new Statement.ExpressionStatement(new Assignment(new Identifier("result"),
                                    new Literal.StringLiteral("not found")))))));

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isTrue();
            String source = result.getSourceFiles().orElseThrow().values().iterator().next();
            assertThat(source).contains("} else {");
            assertThat(source).contains("\"not found\"");
        }
    }

    @Nested
    @DisplayName("Expression Generation")
    class ExpressionGeneration {

        @Test
        @DisplayName("Generates BigDecimal arithmetic operations")
        void generatesBigDecimalArithmetic() {
            var module = new RuleModule.Default(List.of(), List.of(), List.of(), List
                    .of(new Output.Definition("result", "BigDecimal", new Literal.NumberLiteral(BigDecimal.ZERO), "")),
                    List.of(),
                    List.of(new Rule.SimpleRule("CALC", "Calculate", List.of(),
                            List.of(new Statement.ExpressionStatement(new Assignment(new Identifier("result"),
                                    new Binary(new Literal.NumberLiteral(BigDecimal.TEN), Binary.Operator.PLUS,
                                            new Literal.NumberLiteral(new BigDecimal("5")))))),
                            List.of())));

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isTrue();
            String source = result.getSourceFiles().orElseThrow().values().iterator().next();
            assertThat(source).contains("addNumeric(");
        }

        @Test
        @DisplayName("Generates global access with this prefix")
        void generatesGlobalAccess() {
            var module = new RuleModule.Default(List.of(), List.of(),
                    List.of(new Global.Definition("clock", "Clock", "")),
                    List.of(new Output.Definition("result", "String", new Literal.StringLiteral(""), "")), List.of(),
                    List.of(new Rule.SimpleRule("R1", "",
                            List.of(new Statement.ExpressionStatement(new Binary(new Identifier("@clock"),
                                    Binary.Operator.NOT_EQUALS, new Literal.NullLiteral()))),
                            List.of(new Statement.ExpressionStatement(
                                    new Assignment(new Identifier("result"), new Literal.StringLiteral("ok")))),
                            List.of())));

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isTrue();
            String source = result.getSourceFiles().orElseThrow().values().iterator().next();
            assertThat(source).contains("this.clock");
        }

        @Test
        @DisplayName("Generates navigation chain with null-safe getters")
        void generatesNavigationChain() {
            var module = new RuleModule.Default(List.of(), List.of(new Fact.Definition("order", "Order", "")),
                    List.of(),
                    List.of(new Output.Definition("amount", "BigDecimal", new Literal.NumberLiteral(BigDecimal.ZERO),
                            "")),
                    List.of(),
                    List.of(new Rule.SimpleRule("R1", "", List.of(),
                            List.of(new Statement.ExpressionStatement(new Assignment(new Identifier("amount"),
                                    new Navigation(new Identifier("order"), List.of("customer", "balance"))))),
                            List.of())));

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isTrue();
            String source = result.getSourceFiles().orElseThrow().values().iterator().next();
            // With generateNullChecks=true, navigation chains use Optional for null safety
            assertThat(source).contains("java.util.Optional.ofNullable(order)");
            assertThat(source).contains(".map(v -> v.getCustomer())");
            assertThat(source).contains(".map(v -> v.getBalance())");
            assertThat(source).contains(".orElse(null)");
        }
    }

    @Nested
    @DisplayName("Template Rule Compilation")
    class TemplateRuleCompilation {

        @Test
        @DisplayName("Generates method per data table row")
        void generatesMethodPerRow() {
            var table = new DataTable.Default("rates",
                    List.of(new DataTable.Row(Map.of("category", new Literal.StringLiteral("A"), "rate",
                            new Literal.NumberLiteral(new BigDecimal("0.1")))),
                            new DataTable.Row(Map.of("category", new Literal.StringLiteral("B"), "rate",
                                    new Literal.NumberLiteral(new BigDecimal("0.2"))))));

            var module = new RuleModule.Default(List.of(), List.of(new Fact.Definition("item", "Item", "")), List.of(),
                    List.of(new Output.Definition("discount", "BigDecimal", new Literal.NumberLiteral(BigDecimal.ZERO),
                            "")),
                    List.of(table),
                    List.of(new Rule.TemplateRule("RATE", "Apply rate", table,
                            List.of(new Statement.ExpressionStatement(
                                    new Binary(new Navigation(new Identifier("item"), List.of("category")),
                                            Binary.Operator.EQUALS, new Identifier("category")))),
                            List.of(new Statement.ExpressionStatement(
                                    new Assignment(new Identifier("discount"), new Identifier("rate")))))));

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isTrue();
            String source = result.getSourceFiles().orElseThrow().values().iterator().next();
            assertThat(source).contains("rule_RATE_0()");
            assertThat(source).contains("rule_RATE_1()");
            assertThat(source).contains("var category = \"A\"");
            assertThat(source).contains("var category = \"B\"");
        }
    }

    @Nested
    @DisplayName("Compilation Failures")
    class CompilationFailures {

        @Test
        @DisplayName("Fails on duplicate facts")
        void failsOnDuplicateFacts() {
            var module = new RuleModule.Default(List.of(),
                    List.of(new Fact.Definition("item", "Item", ""), new Fact.Definition("item", "Item", "")),
                    List.of(), List.of(), List.of(), List.of());

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrors()).anyMatch(e -> e.contains("Duplicate"));
        }

        @Test
        @DisplayName("Fails on undefined identifier")
        void failsOnUndefinedIdentifier() {
            var module = new RuleModule.Default(List.of(), List.of(), List.of(), List.of(), List.of(),
                    List.of(new Rule.SimpleRule("R1", "",
                            List.of(new Statement.ExpressionStatement(new Identifier("unknown"))), List.of(),
                            List.of())));

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrors()).anyMatch(e -> e.contains("Undefined"));
        }
    }

    @Nested
    @DisplayName("Diagnostics Mode")
    class DiagnosticsMode {

        @Test
        @DisplayName("Generates RuleListener field and constructor parameter when diagnostics enabled")
        void generatesListenerFieldAndParam() {
            var module = new RuleModule.Default(List.of(), List.of(new Fact.Definition("item", "Item", "")), List.of(),
                    List.of(new Output.Definition("discount", "BigDecimal", new Literal.NumberLiteral(BigDecimal.ZERO),
                            "")),
                    List.of(),
                    List.of(new Rule.SimpleRule("R1", "My rule",
                            List.of(new Statement.ExpressionStatement(new Binary(new Identifier("item"),
                                    Binary.Operator.NOT_EQUALS, new Literal.NullLiteral()))),
                            List.of(new Statement.ExpressionStatement(new Assignment(new Identifier("discount"),
                                    new Literal.NumberLiteral(BigDecimal.TEN)))),
                            List.of())));

            var diagnosticsOptions = JavaCompilerOptions.withDiagnostics("com.example.rules", "GeneratedRules");
            CompilationResult result = compiler.compile(module, diagnosticsOptions);

            assertThat(result.isSuccess()).isTrue();
            String source = result.getSourceFiles().orElseThrow().values().iterator().next();
            assertThat(source).contains("import work.spell.iskibal.runtime.RuleEvent;");
            assertThat(source).contains("import work.spell.iskibal.runtime.RuleListener;");
            assertThat(source).contains("private final RuleListener __ruleListener;");
            assertThat(source).contains("RuleListener __ruleListener");
            assertThat(source).contains("this.__ruleListener.onEvent(new RuleEvent.RuleFired(\"R1\", \"My rule\"))");
        }

        @Test
        @DisplayName("Does not generate listener code without diagnostics enabled")
        void noListenerCodeWithoutDiagnostics() {
            var module = new RuleModule.Default(List.of(), List.of(), List.of(), List
                    .of(new Output.Definition("result", "BigDecimal", new Literal.NumberLiteral(BigDecimal.ZERO), "")),
                    List.of(),
                    List.of(new Rule.SimpleRule("R1", "Rule", List.of(), List.of(new Statement.ExpressionStatement(
                            new Assignment(new Identifier("result"), new Literal.NumberLiteral(BigDecimal.ONE)))),
                            List.of())));

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isTrue();
            String source = result.getSourceFiles().orElseThrow().values().iterator().next();
            assertThat(source).doesNotContain("RuleListener");
            assertThat(source).doesNotContain("__ruleListener");
        }
    }

    @Nested
    @DisplayName("Output Generation")
    class OutputGeneration {

        @Test
        @DisplayName("Generates output getters")
        void generatesOutputGetters() {
            var module = new RuleModule.Default(List.of(), List.of(), List.of(),
                    List.of(new Output.Definition("discount", "BigDecimal", new Literal.NumberLiteral(BigDecimal.ZERO),
                            ""), new Output.Definition("message", "String", new Literal.StringLiteral(""), "")),
                    List.of(), List.of());

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isTrue();
            String source = result.getSourceFiles().orElseThrow().values().iterator().next();
            assertThat(source).contains("public BigDecimal getDiscount()");
            assertThat(source).contains("public String getMessage()");
        }

        @Test
        @DisplayName("Generates evaluate method calling all rules")
        void generatesEvaluateMethod() {
            var module = new RuleModule.Default(List.of(), List.of(), List.of(), List.of(), List.of(),
                    List.of(new Rule.SimpleRule("R1", "", List.of(), List.of(), List.of()),
                            new Rule.SimpleRule("R2", "", List.of(), List.of(), List.of())));

            CompilationResult result = compiler.compile(module, options);

            assertThat(result.isSuccess()).isTrue();
            String source = result.getSourceFiles().orElseThrow().values().iterator().next();
            assertThat(source).contains("public void evaluate()");
            assertThat(source).contains("rule_R1();");
            assertThat(source).contains("rule_R2();");
        }
    }
}
