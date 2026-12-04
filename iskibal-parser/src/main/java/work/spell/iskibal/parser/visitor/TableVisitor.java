package work.spell.iskibal.parser.visitor;

import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.misc.Interval;
import module iskibal.rule.model;
import work.spell.iskibal.parser.IskaraLexer;
import work.spell.iskibal.parser.IskaraParser;
import work.spell.iskibal.parser.diagnostic.IskaraDiagnosticListener;

import module java.base;

/// Visitor that handles data table parsing and builds DataTable AST nodes.
public class TableVisitor {

    private final ExpressionVisitor expressionVisitor;
    private final IskaraDiagnosticListener diagnostics;

    public TableVisitor(ExpressionVisitor expressionVisitor, IskaraDiagnosticListener diagnostics) {
        this.expressionVisitor = expressionVisitor;
        this.diagnostics = diagnostics;
    }

    /// Parses a data table definition.
    public DataTable parseDataTable(String id, IskaraParser.TableContentContext ctx) {
        List<List<Cell>> rawRows = parseTableRows(ctx);

        if (rawRows.isEmpty()) {
            return new DataTable.Default(id, List.of());
        }

        // First non-separator row is the header
        List<Cell> headers = null;
        List<DataTable.Row> dataRows = new ArrayList<>();

        for (List<Cell> row : rawRows) {
            if (isSeparatorRow(row)) {
                continue;
            }
            if (headers == null) {
                headers = row;
            } else {
                Map<String, Expression> values = new LinkedHashMap<>();
                for (int i = 0; i < Math.min(headers.size(), row.size()); i++) {
                    Cell cell = row.get(i);
                    String column = headers.get(i).text();
                    Expression expr = cell.text().isEmpty()
                            ? new Expression.Literal.NullLiteral()
                            : parseCell(cell.text(), cell, "data table '" + id + "', column '" + column + "'");
                    values.put(column, expr);
                }
                dataRows.add(new DataTable.Row(values));
            }
        }

        return new DataTable.Default(id, dataRows);
    }

    /// Parses table content into a list of rows, where each row is a list of
    /// cells.
    private List<List<Cell>> parseTableRows(IskaraParser.TableContentContext ctx) {
        List<List<Cell>> rows = new ArrayList<>();

        for (var rowCtx : ctx.tableRow()) {
            List<Cell> cells = new ArrayList<>();
            for (var cellCtx : rowCtx.tableCell()) {
                var contents = cellCtx.tableCellContent();
                if (contents.isEmpty()) {
                    Token position = cellCtx.getStart();
                    cells.add(new Cell("", position.getLine(), position.getCharPositionInLine() + 1));
                    continue;
                }
                // Read the original source: whitespace between tokens is skipped
                // by the lexer, but matters for the cell's expression.
                Token start = contents.getFirst().getStart();
                Token stop = contents.getLast().getStop();
                String text = start.getInputStream().getText(Interval.of(start.getStartIndex(), stop.getStopIndex()))
                        .trim();
                cells.add(new Cell(text, start.getLine(), start.getCharPositionInLine() + 1));
            }
            // Remove trailing empty cells
            while (!cells.isEmpty() && cells.getLast().text().isEmpty()) {
                cells.removeLast();
            }
            if (!cells.isEmpty()) {
                rows.add(cells);
            }
        }

        return rows;
    }

    /// Checks if a row is a separator row (contains only dashes).
    private boolean isSeparatorRow(List<Cell> row) {
        for (Cell cell : row) {
            String text = cell.text();
            if (!text.isEmpty() && !text.matches("-+")) {
                return false;
            }
        }
        return true;
    }

    /// Parses the text of a table cell as a single, complete expression.
    ///
    /// If the text is not a valid expression, an error is reported at the cell's
    /// position and a null literal is returned so that parsing can continue.
    ///
    /// @param text
    ///            the expression source; for decision tables this is the column
    ///            expression combined with the cell value
    /// @param cell
    ///            the cell the text stems from, used for the error location
    /// @param location
    ///            human-readable description of where the cell is, e.g.
    ///            `decision table 'X', row 'Y'`
    /// @return the parsed expression
    public Expression parseCell(String text, Cell cell, String location) {
        var errors = new CountingErrorListener();
        IskaraLexer lexer = new IskaraLexer(CharStreams.fromString(text));
        lexer.removeErrorListeners();
        lexer.addErrorListener(errors);
        CommonTokenStream tokens = new CommonTokenStream(lexer);
        IskaraParser parser = new IskaraParser(tokens);
        parser.removeErrorListeners();
        parser.addErrorListener(errors);

        IskaraParser.ExpressionContext exprCtx = parser.expression();
        if (errors.count == 0 && tokens.LA(1) == Token.EOF) {
            try {
                return expressionVisitor.visit(exprCtx);
            } catch (RuntimeException e) {
                // reported below
            }
        }

        StringBuilder message = new StringBuilder("Invalid cell `").append(cell.text()).append("` in ").append(location)
                .append(": not a valid expression");
        if (!cell.text().equals(text)) {
            message.append(" when combined with the column header (`").append(text).append("`)");
        }
        if (!cell.text().contains("\"")) {
            message.append(". Text values must be quoted, e.g. \"").append(cell.text()).append("\"");
        }
        diagnostics.addError(message.toString(), cell.line(), cell.column());
        return new Expression.Literal.NullLiteral();
    }

    /// Counts syntax errors reported by the lexer or parser.
    private static final class CountingErrorListener extends BaseErrorListener {
        int count;

        @Override
        public void syntaxError(Recognizer<?, ?> recognizer, Object offendingSymbol, int line, int charPositionInLine,
                String msg, RecognitionException e) {
            count++;
        }
    }

    /// Parses decision table structure from table content. Returns a map of column
    /// headers to their types (WHEN or THEN).
    public DecisionTableStructure parseDecisionTableStructure(IskaraParser.TableContentContext ctx) {
        List<List<Cell>> rawRows = parseTableRows(ctx);

        if (rawRows.size() < 2) {
            return new DecisionTableStructure(List.of(), List.of(), List.of());
        }

        // First row: ID, WHEN..., THEN...
        List<Cell> headerRow = rawRows.get(0);
        // Second row: column expressions/aliases
        List<Cell> exprRow = rawRows.get(1);

        List<ColumnDef> whenColumns = new ArrayList<>();
        List<ColumnDef> thenColumns = new ArrayList<>();
        int idColumnIndex = -1;

        boolean inWhen = false;
        boolean inThen = false;

        for (int i = 0; i < headerRow.size(); i++) {
            String header = headerRow.get(i).text().toUpperCase();
            String expr = i < exprRow.size() ? exprRow.get(i).text() : "";

            if (header.equals("ID") || header.isEmpty() && idColumnIndex < 0) {
                idColumnIndex = i;
            } else if (header.equals("WHEN")) {
                inWhen = true;
                inThen = false;
                whenColumns.add(new ColumnDef(i, expr));
            } else if (header.equals("THEN")) {
                inWhen = false;
                inThen = true;
                thenColumns.add(new ColumnDef(i, expr));
            } else if (inWhen) {
                whenColumns.add(new ColumnDef(i, expr));
            } else if (inThen) {
                thenColumns.add(new ColumnDef(i, expr));
            }
        }

        // Parse rule rows (skip header and expression rows, and any separator rows)
        List<DecisionRow> ruleRows = new ArrayList<>();
        for (int rowIdx = 2; rowIdx < rawRows.size(); rowIdx++) {
            List<Cell> row = rawRows.get(rowIdx);
            if (isSeparatorRow(row)) {
                continue;
            }

            String ruleId = idColumnIndex >= 0 && idColumnIndex < row.size()
                    ? row.get(idColumnIndex).text()
                    : "RULE_" + (ruleRows.size() + 1);
            Cell first = row.getFirst();

            List<Cell> whenCells = whenColumns.stream().map(col -> cellAt(row, col, first)).toList();
            List<Cell> thenCells = thenColumns.stream().map(col -> cellAt(row, col, first)).toList();

            ruleRows.add(new DecisionRow(ruleId, whenCells, thenCells));
        }

        return new DecisionTableStructure(whenColumns, thenColumns, ruleRows);
    }

    private static Cell cellAt(List<Cell> row, ColumnDef column, Cell fallbackPosition) {
        return column.index < row.size()
                ? row.get(column.index)
                : new Cell("", fallbackPosition.line(), fallbackPosition.column());
    }

    /// A trimmed table cell and the position of its content in the source.
    public record Cell(String text, int line, int column) {
    }

    /// Column definition for decision tables.
    public record ColumnDef(int index, String expression) {
    }

    /// A single row from a decision table.
    public record DecisionRow(String id, List<Cell> whenCells, List<Cell> thenCells) {
    }

    /// Parsed decision table structure.
    public record DecisionTableStructure(List<ColumnDef> whenColumns, List<ColumnDef> thenColumns,
            List<DecisionRow> rows) {
    }
}
