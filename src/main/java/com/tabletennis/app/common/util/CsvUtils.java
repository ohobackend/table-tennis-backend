package com.tabletennis.app.common.util;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class CsvUtils {
    private static final byte[] UTF8_BOM = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final Charset MS949 = Charset.forName("MS949");

    private CsvUtils() {}

    public record CsvRow(int rowNumber, List<String> cells) {
        public boolean isBlank() {
            return cells.stream().allMatch(c -> c == null || c.trim().isEmpty());
        }
    }

    public static boolean isExcelBinary(byte[] bytes) {
        if (bytes == null || bytes.length < 4) {
            return false;
        }
        // XLSX (ZIP magic: PK\x03\x04)
        boolean isZip = bytes[0] == 0x50 && bytes[1] == 0x4B && bytes[2] == 0x03 && bytes[3] == 0x04;
        // XLS (OLE2 magic: D0 CF 11 E0)
        boolean isOle2 = (bytes[0] & 0xFF) == 0xD0 && (bytes[1] & 0xFF) == 0xCF
            && (bytes[2] & 0xFF) == 0x11 && (bytes[3] & 0xFF) == 0xE0;
        return isZip || isOle2;
    }

    public static String decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        if (bytes.length >= 3
            && bytes[0] == UTF8_BOM[0]
            && bytes[1] == UTF8_BOM[1]
            && bytes[2] == UTF8_BOM[2]) {
            return new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, MS949);
        }
    }

    public static List<CsvRow> parse(String content) {
        List<CsvRow> rows = new ArrayList<>();
        if (content == null || content.isEmpty()) {
            return rows;
        }
        String text = content.charAt(0) == '\uFEFF' ? content.substring(1) : content;
        List<String> currentCells = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        int currentLine = 1;
        int rowStartLine = 1;
        int len = text.length();

        for (int i = 0; i < len; i++) {
            char ch = text.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    if (ch == '\r') {
                        if (i + 1 < len && text.charAt(i + 1) == '\n') {
                            i++;
                        }
                        field.append('\n');
                        currentLine++;
                    } else if (ch == '\n') {
                        field.append('\n');
                        currentLine++;
                    } else {
                        field.append(ch);
                    }
                }
            } else {
                if (ch == '"' && field.isEmpty()) {
                    inQuotes = true;
                } else if (ch == ',') {
                    currentCells.add(field.toString());
                    field.setLength(0);
                } else if (ch == '\r' || ch == '\n') {
                    if (ch == '\r' && i + 1 < len && text.charAt(i + 1) == '\n') {
                        i++;
                    }
                    currentCells.add(field.toString());
                    field.setLength(0);
                    rows.add(new CsvRow(rowStartLine, currentCells));
                    currentCells = new ArrayList<>();
                    currentLine++;
                    rowStartLine = currentLine;
                } else {
                    field.append(ch);
                }
            }
        }

        if (!currentCells.isEmpty() || !field.isEmpty()) {
            currentCells.add(field.toString());
            rows.add(new CsvRow(rowStartLine, currentCells));
        }

        return rows;
    }

    public static byte[] toCsvBytesWithBom(List<String> headers, List<List<String>> rows) {
        StringBuilder sb = new StringBuilder();
        appendRow(sb, headers);
        for (List<String> row : rows) {
            appendRow(sb, row);
        }
        byte[] body = sb.toString().getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream(UTF8_BOM.length + body.length);
        out.writeBytes(UTF8_BOM);
        out.writeBytes(body);
        return out.toByteArray();
    }

    private static void appendRow(StringBuilder sb, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escape(cells.get(i)));
        }
        sb.append("\r\n");
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ',' || c == '"' || c == '\r' || c == '\n') {
                needsQuotes = true;
                break;
            }
        }
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
