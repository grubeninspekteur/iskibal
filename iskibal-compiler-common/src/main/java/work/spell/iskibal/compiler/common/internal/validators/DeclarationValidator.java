package work.spell.iskibal.compiler.common.internal.validators;

import module java.base;

import module iskibal.rule.model;
import work.spell.iskibal.compiler.common.api.SemanticDiagnostic;

/// Validates uniqueness of declarations within a rule module.
public final class DeclarationValidator {

    private final List<SemanticDiagnostic> diagnostics = new ArrayList<>();

    /// Validates declaration uniqueness in the module.
    ///
    /// @param module
    ///            the rule module to validate
    /// @return list of diagnostics (empty if no errors)
    public List<SemanticDiagnostic> validate(RuleModule module) {
        diagnostics.clear();

        Set<String> names = new HashSet<>();

        // Check facts for duplicates
        for (Fact fact : module.facts()) {
            if (!names.add(fact.name())) {
                diagnostics.add(SemanticDiagnostic.error("Duplicate fact declaration", fact.name()));
            }
        }

        // Check globals for duplicates (can share name with fact)
        Set<String> globalNames = new HashSet<>();
        for (Global global : module.globals()) {
            if (!globalNames.add(global.name())) {
                diagnostics.add(SemanticDiagnostic.error("Duplicate global declaration", global.name()));
            }
        }

        // Check outputs for duplicates
        for (Output output : module.outputs()) {
            if (!names.add(output.name())) {
                diagnostics.add(SemanticDiagnostic.error("Duplicate output declaration (conflicts with fact or output)",
                        output.name()));
            }
        }

        // Check data table IDs for duplicates
        Set<String> tableIds = new HashSet<>();
        for (DataTable table : module.dataTables()) {
            if (!tableIds.add(table.id())) {
                diagnostics.add(SemanticDiagnostic.error("Duplicate data table ID", table.id()));
            }
        }

        // Import aliases name types; they must not be reused as value names
        Set<String> importAliases = new HashSet<>();
        for (Import imp : module.imports()) {
            if (!importAliases.add(imp.alias())) {
                diagnostics.add(SemanticDiagnostic.error("Duplicate import alias", imp.alias()));
            } else if (names.contains(imp.alias()) || globalNames.contains(imp.alias())
                    || tableIds.contains(imp.alias())) {
                diagnostics.add(SemanticDiagnostic
                        .error("Import alias conflicts with a fact, global, output or data table name", imp.alias()));
            }
        }

        // Rule IDs must be unique across the entire module, including the rules
        // created by decision table rows.
        Set<String> ruleIds = new HashSet<>();
        for (Rule rule : module.rules()) {
            if (!ruleIds.add(rule.id())) {
                diagnostics.add(SemanticDiagnostic.error("Duplicate rule ID", rule.id()));
            }
        }
        for (Rule rule : module.rules()) {
            if (rule instanceof Rule.DecisionTableRule dtr) {
                Set<String> rowIds = new HashSet<>();
                for (Rule.DecisionTableRule.Row row : dtr.rows()) {
                    if (!rowIds.add(row.id())) {
                        diagnostics.add(SemanticDiagnostic
                                .error("Duplicate row ID in decision table rule '" + dtr.id() + "'", row.id()));
                    } else if (!row.id().equals(dtr.id()) && !ruleIds.add(row.id())) {
                        diagnostics.add(SemanticDiagnostic.error(
                                "Decision table '" + dtr.id() + "' row ID conflicts with another rule ID", row.id()));
                    }
                }
            }
        }

        return List.copyOf(diagnostics);
    }
}
