package work.spell.iskibal.compiler.common.internal.validators;

import module java.base;

import module iskibal.rule.model;
import work.spell.iskibal.compiler.common.api.SemanticDiagnostic;
import work.spell.iskibal.compiler.common.internal.Scope;
import work.spell.iskibal.compiler.common.internal.Symbol;
import work.spell.iskibal.model.Expression.Assignment;
import work.spell.iskibal.model.Expression.Binary;
import work.spell.iskibal.model.Expression.Block;
import work.spell.iskibal.model.Expression.Identifier;
import work.spell.iskibal.model.Expression.Literal;
import work.spell.iskibal.model.Expression.MessageSend;
import work.spell.iskibal.model.Expression.MessageSend.DefaultMessage;
import work.spell.iskibal.model.Expression.MessageSend.KeywordMessage;
import work.spell.iskibal.model.Expression.MessageSend.UnaryMessage;
import work.spell.iskibal.model.Expression.Navigation;

/// Validates identifier references within a rule module.
public final class ReferenceValidator {

    private final List<SemanticDiagnostic> diagnostics = new ArrayList<>();

    /// Validates identifier references in the module.
    ///
    /// @param module
    ///            the rule module to validate
    /// @return list of diagnostics (empty if no errors)
    public List<SemanticDiagnostic> validate(RuleModule module) {
        diagnostics.clear();

        // Build module-level scope
        Scope moduleScope = buildModuleScope(module);

        // Validate each rule
        for (Rule rule : module.rules()) {
            validateRule(rule, moduleScope, module);
        }

        return List.copyOf(diagnostics);
    }

    private Scope buildModuleScope(RuleModule module) {
        Scope scope = new Scope();

        for (Fact fact : module.facts()) {
            scope.define(Symbol.fact(fact.name(), fact.type()));
        }

        for (Global global : module.globals()) {
            scope.define(Symbol.global(global.name(), global.type()));
        }

        for (Output output : module.outputs()) {
            scope.define(Symbol.output(output.name(), output.type()));
        }

        for (DataTable table : module.dataTables()) {
            scope.define(Symbol.dataTable(table.id()));
        }

        // Defined last: name clashes with the declarations above are reported by
        // the DeclarationValidator
        for (Import imp : module.imports()) {
            scope.define(Symbol.type(imp.alias(), imp.type()));
        }

        return scope;
    }

    private void validateRule(Rule rule, Scope moduleScope, RuleModule module) {
        switch (rule) {
            case Rule.SimpleRule sr -> validateSimpleRule(sr, moduleScope);
            case Rule.TemplateRule tr -> validateTemplateRule(tr, moduleScope);
            case Rule.DecisionTableRule dtr -> validateDecisionTableRule(dtr, moduleScope, module);
        }
    }

    private void validateSimpleRule(Rule.SimpleRule rule, Scope moduleScope) {
        Scope ruleScope = moduleScope.createChild();

        // Validate when section
        for (Statement stmt : rule.when()) {
            validateStatement(stmt, ruleScope);
        }

        // Validate then section
        for (Statement stmt : rule.then()) {
            validateStatement(stmt, ruleScope);
        }

        // Validate else section
        for (Statement stmt : rule.elseStatements()) {
            validateStatement(stmt, ruleScope);
        }
    }

    private void validateTemplateRule(Rule.TemplateRule rule, Scope moduleScope) {
        Scope ruleScope = moduleScope.createChild();

        // Add table columns as symbols
        DataTable table = rule.dataTable();
        if (table != null && !table.rows().isEmpty()) {
            Map<String, Expression> firstRow = table.rows().getFirst().values();
            for (String columnName : firstRow.keySet()) {
                ruleScope.define(Symbol.column(columnName));
            }
        }

        // Validate when section
        for (Statement stmt : rule.when()) {
            validateStatement(stmt, ruleScope);
        }

        // Validate then section
        for (Statement stmt : rule.then()) {
            validateStatement(stmt, ruleScope);
        }
    }

    private void validateDecisionTableRule(Rule.DecisionTableRule rule, Scope moduleScope, RuleModule module) {
        // Decision table rules have aliases that can be referenced
        for (Rule.DecisionTableRule.Row row : rule.rows()) {
            Scope rowScope = moduleScope.createChild();

            // Validate when section
            for (Statement stmt : row.when()) {
                validateStatement(stmt, rowScope);
            }

            // Validate then section
            for (Statement stmt : row.then()) {
                validateStatement(stmt, rowScope);
            }
        }

        // Validate aliases - block parameters are registered when validating the Block
        // expression
        for (Map.Entry<String, Block> entry : rule.aliases().entrySet()) {
            Scope aliasScope = moduleScope.createChild();
            Block block = entry.getValue();
            // Register block parameters first
            for (String param : block.parameters()) {
                aliasScope.define(Symbol.local(param));
            }
            // Then validate block statements
            for (Statement stmt : block.statements()) {
                validateStatement(stmt, aliasScope);
            }
        }
    }

    private void validateStatement(Statement stmt, Scope scope) {
        validateStatement(stmt, scope, false);
    }

    private void validateStatement(Statement stmt, Scope scope, boolean inImplicitParameterBlock) {
        switch (stmt) {
            case Statement.ExpressionStatement es ->
                validateExpression(es.expression(), scope, inImplicitParameterBlock);
            case Statement.LetStatement ls -> {
                // Check if this is a block parameter placeholder (Identifier("param"))
                // Block parameters are represented as LetStatement(name, Identifier("param"))
                boolean isBlockParam = ls.expression() instanceof Identifier id && "param".equals(id.name());
                if (!isBlockParam) {
                    // First validate the expression, then add the local to scope
                    validateExpression(ls.expression(), scope, inImplicitParameterBlock);
                }
                defineLocal(ls.name(), scope);
            }
        }
    }

    private void validateExpression(Expression expr, Scope scope) {
        validateExpression(expr, scope, false);
    }

    private void validateExpression(Expression expr, Scope scope, boolean inImplicitParameterBlock) {
        switch (expr) {
            case Identifier id -> {
                // In implicit parameter blocks, bare identifiers are treated as property
                // accesses on 'it'
                // so they should not be validated as scoped variables
                if (!inImplicitParameterBlock) {
                    validateIdentifier(id, scope);
                }
            }
            case Literal lit -> validateLiteral(lit, scope);
            case MessageSend ms -> {
                validateReceiver(ms.receiver(), scope, inImplicitParameterBlock);
                switch (ms) {
                    case UnaryMessage _ -> {
                        // No arguments to validate
                    }
                    case KeywordMessage km -> {
                        for (KeywordMessage.KeywordPart part : km.parts()) {
                            validateExpression(part.argument(), scope, inImplicitParameterBlock);
                        }
                    }
                    case DefaultMessage _ -> {
                        // No arguments to validate
                    }
                }
            }
            case Binary bin -> {
                // Only the left side of a binary in implicit block is transformed to
                // it.property
                // The right side should be validated normally (it could be a literal or another
                // expression)
                validateExpression(bin.left(), scope, inImplicitParameterBlock);
                validateExpression(bin.right(), scope, false);
            }
            case Assignment assign -> {
                validateAssignmentTarget(assign.target(), scope);
                validateExpression(assign.target(), scope, inImplicitParameterBlock);
                validateExpression(assign.value(), scope, inImplicitParameterBlock);
            }
            case Navigation nav -> validateReceiver(nav.receiver(), scope, inImplicitParameterBlock);
            case Block block -> {
                Scope blockScope = scope.createChild();
                // Register explicit block parameters
                for (String param : block.parameters()) {
                    defineLocal(param, blockScope);
                }
                // Register implicit 'it' parameter for shorthand blocks [| expr]
                if (block.hasImplicitParameter()) {
                    blockScope.define(Symbol.local("it"));
                }
                for (Statement stmt : block.statements()) {
                    validateStatement(stmt, blockScope, block.hasImplicitParameter());
                }
            }
        }
    }

    private void validateIdentifier(Identifier id, Scope scope) {
        String name = id.name();

        // Check for @ prefix (global access)
        if (name.startsWith("@")) {
            String globalName = name.substring(1);
            var symbol = scope.lookup(globalName);
            if (symbol.isEmpty()) {
                diagnostics.add(SemanticDiagnostic.error("Undefined global", name));
            } else if (symbol.get().kind() != Symbol.Kind.GLOBAL) {
                diagnostics
                        .add(SemanticDiagnostic.error("'" + globalName + "' is not a global (remove @ prefix)", name));
            }
        } else {
            // Regular identifier - should not be a global
            var symbol = scope.lookup(name);
            if (symbol.isEmpty()) {
                diagnostics.add(SemanticDiagnostic.error("Undefined identifier", name));
            } else if (symbol.get().kind() == Symbol.Kind.GLOBAL) {
                diagnostics.add(SemanticDiagnostic.error("Global '" + name + "' must be accessed with @ prefix", name));
            } else if (symbol.get().kind() == Symbol.Kind.TYPE) {
                diagnostics.add(SemanticDiagnostic
                        .error("Type '" + name + "' cannot be used as a value; send it a message (e.g. `" + name
                                + " new`) or access a constant (e.g. `" + name + ".CONSTANT`)", name));
            }
        }
    }

    /// Validates the receiver of a message send or navigation. Unlike other
    /// positions, a receiver may be a type reference.
    private void validateReceiver(Expression receiver, Scope scope, boolean inImplicitParameterBlock) {
        if (!inImplicitParameterBlock && isTypeReference(receiver, scope)) {
            return;
        }
        validateExpression(receiver, scope, inImplicitParameterBlock);
    }

    private static boolean isTypeReference(Expression expr, Scope scope) {
        return expr instanceof Identifier id
                && scope.lookup(id.name()).filter(s -> s.kind() == Symbol.Kind.TYPE).isPresent();
    }

    private void validateAssignmentTarget(Expression target, Scope scope) {
        if (target instanceof Navigation nav && nav.names().size() == 1 && isTypeReference(nav.receiver(), scope)) {
            diagnostics.add(SemanticDiagnostic.error("Cannot assign to static field '" + nav.names().getFirst()
                    + "' of type '" + ((Identifier) nav.receiver()).name() + "'", nav.names().getFirst()));
        }
    }

    /// Defines a local variable or block parameter, rejecting names of imported
    /// types so that every identifier resolves unambiguously.
    private void defineLocal(String name, Scope scope) {
        if (isTypeReference(new Identifier(name), scope)) {
            diagnostics.add(SemanticDiagnostic.error("Local variable shadows imported type '" + name + "'", name));
        }
        scope.define(Symbol.local(name));
    }

    private void validateLiteral(Literal lit, Scope scope) {
        switch (lit) {
            case Literal.ListLiteral ll -> {
                for (Expression elem : ll.elements()) {
                    validateExpression(elem, scope);
                }
            }
            case Literal.SetLiteral sl -> {
                for (Expression elem : sl.elements()) {
                    validateExpression(elem, scope);
                }
            }
            case Literal.MapLiteral ml -> {
                for (Map.Entry<Expression, Expression> entry : ml.entries().entrySet()) {
                    validateExpression(entry.getKey(), scope);
                    validateExpression(entry.getValue(), scope);
                }
            }
            default -> {
                // Primitive literals need no validation
            }
        }
    }
}
