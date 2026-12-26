package com.bizpos.util;

import java.util.List;
import java.util.Map;

/**
 * Builds CSV text from rows and column definitions.
 * Neutralizes spreadsheet formula injection (= + - @ tab CR).
 */
public final class CsvWriter {

    public record Column(String header, String key) {
    }

    private CsvWriter() {
    }

    private static String cell(Object value) {
        if (value == null) return "";
        String str = String.valueOf(value);
        if (!str.isEmpty()) {
            char first = str.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                str = "'" + str;
            }
        }
        if (str.contains(",") || str.contains("\"") || str.contains("\n") || str.contains("\r")) {
            return "\"" + str.replace("\"", "\"\"") + "\"";
        }
        return str;
    }

    public static String write(List<Map<String, Object>> rows, List<Column> columns) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(cell(columns.get(i).header()));
        }
        sb.append("\r\n");
        for (Map<String, Object> row : rows) {
            for (int i = 0; i < columns.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append(cell(row.get(columns.get(i).key())));
            }
            sb.append("\r\n");
        }
        return sb.toString();
    }
}
