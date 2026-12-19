package io.github.structuralexplainability.formalmodelkit.core;

import java.util.ArrayList;
import java.util.List;

/** Plain-text table with left-aligned columns sized to their content. */
public final class Table {

    private final List<String> header;
    private final List<List<String>> rows = new ArrayList<>();

    /**
     * Creates a table.
     *
     * @param header column headings
     */
    public Table(String... header) {
        this.header = List.of(header);
    }

    /**
     * Adds a row.
     *
     * @param cells one cell per column
     * @return this table
     */
    public Table row(String... cells) {
        if (cells.length != header.size()) {
            throw new IllegalArgumentException("expected " + header.size() + " cells, got " + cells.length);
        }
        rows.add(List.of(cells));
        return this;
    }

    /**
     * Renders the table, each line prefixed by an indent.
     *
     * @param indent prefix for each line
     * @return the rendered lines, each ending in a newline
     */
    public String render(String indent) {
        int[] widths = new int[header.size()];
        for (int c = 0; c < widths.length; c++) {
            widths[c] = header.get(c).length();
            for (List<String> r : rows) {
                widths[c] = Math.max(widths[c], r.get(c).length());
            }
        }
        StringBuilder sb = new StringBuilder();
        line(sb, indent, header, widths);
        for (List<String> r : rows) {
            line(sb, indent, r, widths);
        }
        return sb.toString();
    }

    private static void line(StringBuilder sb, String indent, List<String> cells, int[] widths) {
        StringBuilder l = new StringBuilder(indent);
        for (int c = 0; c < cells.size(); c++) {
            String cell = cells.get(c);
            l.append(cell);
            if (c < cells.size() - 1) {
                l.append(" ".repeat(widths[c] - cell.length() + 2));
            }
        }
        sb.append(l.toString().stripTrailing()).append('\n');
    }
}
