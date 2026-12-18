package service;

import model.PreviewResult;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exportador nativo de archivos Excel (.xlsx / Office Open XML) sin librerias externas.
 * Compatible con Java 8 y tablas anchas (hasta 16.384 columnas).
 */
public final class XlsxExporter {
    private static final int MAX_EXCEL_COLUMNS = 16384;
    private static final int MAX_EXCEL_ROWS = 1048576;
    private static final int MAX_CELL_CHARS = 32767;
    private static final int MAX_INTEGER_DIGITS_EXCEL = 15;
    private static final long MAX_SAFE_LONG_EXCEL = 999999999999999L;

    // En el sistema de fechas 1900 de Excel, 1899-12-30 compensa el bug de 1900 bisiesto
    // (asi 1900-03-01 corresponde exactamente al numero de serie 61).
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);
    private static final LocalDate MIN_EXCEL_DATE = LocalDate.of(1900, 3, 1);
    private static final LocalDate MAX_EXCEL_DATE = LocalDate.of(9999, 12, 31);

    private static final DateTimeFormatter ISO_UTC =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter FALLBACK_DATETIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String DEFAULT_SHEET_NAME = "Vista previa";

    // Indices de estilos en xl/styles.xml
    private static final int STYLE_HEADER = 1;
    private static final int STYLE_TEXT_EVEN = 2;
    private static final int STYLE_TEXT_ODD = 3;
    private static final int STYLE_INT_EVEN = 4;
    private static final int STYLE_INT_ODD = 5;
    private static final int STYLE_DEC_EVEN = 6;
    private static final int STYLE_DEC_ODD = 7;
    private static final int STYLE_DATE_EVEN = 8;
    private static final int STYLE_DATE_ODD = 9;
    private static final int STYLE_DATETIME_EVEN = 10;
    private static final int STYLE_DATETIME_ODD = 11;
    private static final int STYLE_TIME_EVEN = 12;
    private static final int STYLE_TIME_ODD = 13;

    private XlsxExporter() {
    }

    public static void export(PreviewResult preview, Path outputPath) throws IOException {
        export(preview, outputPath, DEFAULT_SHEET_NAME);
    }

    public static void export(PreviewResult preview, Path outputPath, String sheetName) throws IOException {
        if (preview == null) {
            throw new IllegalArgumentException("No hay datos de vista previa para exportar.");
        }
        List<String> columns = preview.getColumns();
        List<Object[]> rows = preview.getRows();

        if (columns == null || columns.isEmpty()) {
            throw new IllegalArgumentException("La vista previa no contiene columnas.");
        }
        if (columns.size() > MAX_EXCEL_COLUMNS) {
            throw new IllegalArgumentException(
                    "La consulta devuelve " + columns.size() + " columnas y Excel (.xlsx) admite hasta " + MAX_EXCEL_COLUMNS + "."
            );
        }
        if (rows.size() + 1 > MAX_EXCEL_ROWS) {
            throw new IllegalArgumentException(
                    "La vista previa excede el limite de filas de Excel (.xlsx): " + MAX_EXCEL_ROWS + "."
            );
        }

        String safeSheetName = sanitizeSheetName(sheetName);
        Path parent = outputPath.toAbsolutePath().getParent();
        if (parent != null && !Files.exists(parent)) {
            Files.createDirectories(parent);
        }

        try (OutputStream fos = Files.newOutputStream(outputPath);
             BufferedOutputStream bos = new BufferedOutputStream(fos, 65536);
             ZipOutputStream zos = new ZipOutputStream(bos, StandardCharsets.UTF_8)) {

            writeEntry(zos, "[Content_Types].xml", buildContentTypesXml());
            writeEntry(zos, "_rels/.rels", buildRootRelsXml());
            writeEntry(zos, "docProps/core.xml", buildCorePropsXml());
            writeEntry(zos, "docProps/app.xml", buildAppPropsXml(safeSheetName));
            writeEntry(zos, "xl/workbook.xml", buildWorkbookXml(safeSheetName));
            writeEntry(zos, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml());
            writeEntry(zos, "xl/styles.xml", buildStylesXml());

            zos.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            Writer writer = new OutputStreamWriter(zos, StandardCharsets.UTF_8);
            writeWorksheetXml(writer, columns, rows);
            writer.flush();
            zos.closeEntry();
        }
    }

    private static void writeEntry(ZipOutputStream zos, String name, String xml) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(xml.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private static void writeWorksheetXml(Writer w, List<String> columns, List<Object[]> rows) throws IOException {
        int colCount = columns.size();
        int rowCount = rows.size();
        int lastRow = rowCount + 1;

        String[] colLetters = new String[colCount];
        int[] colWidths = new int[colCount];
        for (int c = 0; c < colCount; c++) {
            colLetters[c] = toColumnLetters(c);
            String header = columns.get(c) == null ? "" : columns.get(c);
            colWidths[c] = Math.max(header.length(), 7);
        }

        // Calcula anchos razonables leyendo los datos de la vista previa (max 500 filas)
        for (Object[] row : rows) {
            if (row == null) {
                continue;
            }
            int limit = Math.min(colCount, row.length);
            for (int c = 0; c < limit; c++) {
                int len = estimateDisplayLength(row[c]);
                if (len > colWidths[c]) {
                    colWidths[c] = Math.min(len, 38);
                }
            }
        }

        String dimensionRef = "A1:" + colLetters[colCount - 1] + lastRow;

        w.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        w.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
        w.write("<dimension ref=\"");
        w.write(dimensionRef);
        w.write("\"/>");

        // Fila 1 congelada para facilitar la lectura de tablas anchas
        w.write("<sheetViews><sheetView workbookViewId=\"0\">");
        w.write("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>");
        w.write("<selection pane=\"bottomLeft\" activeCell=\"A2\" sqref=\"A2\"/>");
        w.write("</sheetView></sheetViews>");

        w.write("<sheetFormatPr defaultRowHeight=\"16\"/>");

        w.write("<cols>");
        for (int c = 0; c < colCount; c++) {
            double width = Math.min(42.0, Math.max(10.0, colWidths[c] + 3.0));
            int colNum = c + 1;
            w.write("<col min=\"");
            w.write(Integer.toString(colNum));
            w.write("\" max=\"");
            w.write(Integer.toString(colNum));
            w.write("\" width=\"");
            w.write(Double.toString(width));
            w.write("\" customWidth=\"1\"/>");
        }
        w.write("</cols>");

        w.write("<sheetData>");

        // Fila de encabezados (fila 1)
        w.write("<row r=\"1\" ht=\"22\" customHeight=\"1\">");
        for (int c = 0; c < colCount; c++) {
            String cellRef = colLetters[c] + "1";
            writeInlineStringCell(w, cellRef, STYLE_HEADER, columns.get(c) == null ? "" : columns.get(c));
        }
        w.write("</row>");

        // Filas de datos (fila 2..N+1)
        for (int r = 0; r < rowCount; r++) {
            int excelRow = r + 2;
            String rowNumStr = Integer.toString(excelRow);
            boolean oddZebra = (r % 2) == 1;
            Object[] row = rows.get(r);

            w.write("<row r=\"");
            w.write(rowNumStr);
            w.write("\" ht=\"17\">");

            for (int c = 0; c < colCount; c++) {
                String cellRef = colLetters[c] + rowNumStr;
                Object val = (row != null && c < row.length) ? row[c] : null;
                writeDataCell(w, cellRef, val, oddZebra);
            }
            w.write("</row>");
        }

        w.write("</sheetData>");
        w.write("<autoFilter ref=\"");
        w.write(dimensionRef);
        w.write("\"/>");
        w.write("<pageMargins left=\"0.7\" right=\"0.7\" top=\"0.75\" bottom=\"0.75\" header=\"0.3\" footer=\"0.3\"/>");
        w.write("</worksheet>");
    }

    private static void writeDataCell(Writer w, String cellRef, Object value, boolean oddZebra) throws IOException {
        if (value == null) {
            writeEmptyCell(w, cellRef, oddZebra ? STYLE_TEXT_ODD : STYLE_TEXT_EVEN);
            return;
        }

        if (value instanceof String) {
            writeInlineStringCell(w, cellRef, oddZebra ? STYLE_TEXT_ODD : STYLE_TEXT_EVEN, (String) value);
            return;
        }

        if (value instanceof Boolean) {
            w.write("<c r=\"");
            w.write(cellRef);
            w.write("\" s=\"");
            w.write(Integer.toString(oddZebra ? STYLE_TEXT_ODD : STYLE_TEXT_EVEN));
            w.write("\" t=\"b\"><v>");
            w.write(((Boolean) value) ? "1" : "0");
            w.write("</v></c>");
            return;
        }

        if (value instanceof BigDecimal) {
            writeBigDecimalCell(w, cellRef, (BigDecimal) value, oddZebra);
            return;
        }

        if (value instanceof BigInteger) {
            BigInteger bi = (BigInteger) value;
            String text = bi.toString();
            if (bi.abs().toString().length() <= MAX_INTEGER_DIGITS_EXCEL) {
                writeNumericCell(w, cellRef, oddZebra ? STYLE_INT_ODD : STYLE_INT_EVEN, text);
            } else {
                writeInlineStringCell(w, cellRef, oddZebra ? STYLE_TEXT_ODD : STYLE_TEXT_EVEN, text);
            }
            return;
        }

        if (value instanceof Long || value instanceof Integer || value instanceof Short || value instanceof Byte) {
            long num = ((Number) value).longValue();
            String text = Long.toString(num);
            if (num <= MAX_SAFE_LONG_EXCEL && num >= -MAX_SAFE_LONG_EXCEL) {
                writeNumericCell(w, cellRef, oddZebra ? STYLE_INT_ODD : STYLE_INT_EVEN, text);
            } else {
                writeInlineStringCell(w, cellRef, oddZebra ? STYLE_TEXT_ODD : STYLE_TEXT_EVEN, text);
            }
            return;
        }

        if (value instanceof Double || value instanceof Float) {
            double d = ((Number) value).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                writeInlineStringCell(w, cellRef, oddZebra ? STYLE_TEXT_ODD : STYLE_TEXT_EVEN, Double.toString(d));
            } else {
                writeNumericCell(w, cellRef, oddZebra ? STYLE_DEC_ODD : STYLE_DEC_EVEN, Double.toString(d));
            }
            return;
        }

        if (value instanceof Date) {
            LocalDate ld = ((Date) value).toLocalDate();
            if (isValidExcelDate(ld)) {
                long serial = ChronoUnit.DAYS.between(EXCEL_EPOCH, ld);
                writeNumericCell(w, cellRef, oddZebra ? STYLE_DATE_ODD : STYLE_DATE_EVEN, Long.toString(serial));
            } else {
                writeInlineStringCell(w, cellRef, oddZebra ? STYLE_TEXT_ODD : STYLE_TEXT_EVEN, ld.toString());
            }
            return;
        }

        if (value instanceof Timestamp) {
            LocalDateTime ldt = ((Timestamp) value).toLocalDateTime();
            writeLocalDateTimeCell(w, cellRef, ldt, oddZebra);
            return;
        }

        if (value instanceof Time) {
            LocalTime lt = ((Time) value).toLocalTime();
            double fraction = lt.toSecondOfDay() / 86400.0;
            writeNumericCell(w, cellRef, oddZebra ? STYLE_TIME_ODD : STYLE_TIME_EVEN, Double.toString(fraction));
            return;
        }

        if (value instanceof java.util.Date) {
            LocalDateTime ldt = Instant.ofEpochMilli(((java.util.Date) value).getTime())
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime();
            writeLocalDateTimeCell(w, cellRef, ldt, oddZebra);
            return;
        }

        writeInlineStringCell(w, cellRef, oddZebra ? STYLE_TEXT_ODD : STYLE_TEXT_EVEN, String.valueOf(value));
    }

    private static void writeBigDecimalCell(Writer w, String cellRef, BigDecimal bd, boolean oddZebra) throws IOException {
        if (bd.signum() == 0) {
            writeNumericCell(w, cellRef, oddZebra ? STYLE_INT_ODD : STYLE_INT_EVEN, "0");
            return;
        }

        BigDecimal stripped = bd.stripTrailingZeros();
        String plain = stripped.toPlainString();
        int digitCount = countDigits(plain);

        // Excel solo mantiene 15 digitos de precision numerica; por encima se guarda como texto exacto.
        if (digitCount > MAX_INTEGER_DIGITS_EXCEL) {
            writeInlineStringCell(w, cellRef, oddZebra ? STYLE_TEXT_ODD : STYLE_TEXT_EVEN, bd.toPlainString());
            return;
        }

        if (stripped.scale() <= 0) {
            writeNumericCell(w, cellRef, oddZebra ? STYLE_INT_ODD : STYLE_INT_EVEN, plain);
        } else {
            writeNumericCell(w, cellRef, oddZebra ? STYLE_DEC_ODD : STYLE_DEC_EVEN, plain);
        }
    }

    private static void writeLocalDateTimeCell(Writer w, String cellRef, LocalDateTime ldt, boolean oddZebra) throws IOException {
        LocalDate ld = ldt.toLocalDate();
        if (isValidExcelDate(ld)) {
            long days = ChronoUnit.DAYS.between(EXCEL_EPOCH, ld);
            double fraction = (ldt.toLocalTime().toSecondOfDay() + (ldt.getNano() / 1_000_000_000.0)) / 86400.0;
            writeNumericCell(w, cellRef, oddZebra ? STYLE_DATETIME_ODD : STYLE_DATETIME_EVEN, Double.toString(days + fraction));
        } else {
            String fallback = ldt.format(FALLBACK_DATETIME);
            writeInlineStringCell(w, cellRef, oddZebra ? STYLE_TEXT_ODD : STYLE_TEXT_EVEN, fallback);
        }
    }

    private static void writeEmptyCell(Writer w, String cellRef, int styleIndex) throws IOException {
        w.write("<c r=\"");
        w.write(cellRef);
        w.write("\" s=\"");
        w.write(Integer.toString(styleIndex));
        w.write("\"/>");
    }

    private static void writeNumericCell(Writer w, String cellRef, int styleIndex, String numericValue) throws IOException {
        w.write("<c r=\"");
        w.write(cellRef);
        w.write("\" s=\"");
        w.write(Integer.toString(styleIndex));
        w.write("\"><v>");
        w.write(numericValue);
        w.write("</v></c>");
    }

    private static void writeInlineStringCell(Writer w, String cellRef, int styleIndex, String rawText) throws IOException {
        String clean = sanitizeXmlText(rawText);
        if (clean.length() > MAX_CELL_CHARS) {
            clean = clean.substring(0, MAX_CELL_CHARS);
        }
        boolean preserveSpace = needsPreserveSpace(clean);

        w.write("<c r=\"");
        w.write(cellRef);
        w.write("\" s=\"");
        w.write(Integer.toString(styleIndex));
        w.write("\" t=\"inlineStr\"><is><t");
        if (preserveSpace) {
            w.write(" xml:space=\"preserve\"");
        }
        w.write('>');
        writeEscapedXml(w, clean);
        w.write("</t></is></c>");
    }

    private static boolean needsPreserveSpace(String s) {
        if (s.isEmpty()) {
            return false;
        }
        char first = s.charAt(0);
        char last = s.charAt(s.length() - 1);
        if (Character.isWhitespace(first) || Character.isWhitespace(last)) {
            return true;
        }
        return s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0 || s.indexOf('\t') >= 0;
    }

    private static void writeEscapedXml(Writer w, String s) throws IOException {
        int len = s.length();
        for (int i = 0; i < len; i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '&':
                    w.write("&amp;");
                    break;
                case '<':
                    w.write("&lt;");
                    break;
                case '>':
                    w.write("&gt;");
                    break;
                case '"':
                    w.write("&quot;");
                    break;
                case '\'':
                    w.write("&apos;");
                    break;
                default:
                    w.write(ch);
                    break;
            }
        }
    }

    /**
     * Elimina caracteres de control invalidos en XML 1.0 (frecuentes en columnas CHAR de IBM i)
     * para evitar el aviso de corrupcion/reparacion al abrir el archivo en Excel.
     */
    private static String sanitizeXmlText(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder sb = null;
        int len = input.length();
        int i = 0;
        while (i < len) {
            int cp = input.codePointAt(i);
            int charCount = Character.charCount(cp);
            boolean valid = cp == 0x09 || cp == 0x0A || cp == 0x0D
                    || (cp >= 0x20 && cp <= 0xD7FF)
                    || (cp >= 0xE000 && cp <= 0xFFFD)
                    || (cp >= 0x10000 && cp <= 0x10FFFF);
            if (valid) {
                if (sb != null) {
                    sb.appendCodePoint(cp);
                }
            } else if (sb == null) {
                sb = new StringBuilder(len);
                sb.append(input, 0, i);
            }
            i += charCount;
        }
        return sb == null ? input : sb.toString();
    }

    private static boolean isValidExcelDate(LocalDate ld) {
        return ld != null && !ld.isBefore(MIN_EXCEL_DATE) && !ld.isAfter(MAX_EXCEL_DATE);
    }

    private static int countDigits(String s) {
        int count = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                count++;
            }
        }
        return count;
    }

    private static int estimateDisplayLength(Object val) {
        if (val == null) {
            return 0;
        }
        if (val instanceof Timestamp || (val instanceof java.util.Date && !(val instanceof Date) && !(val instanceof Time))) {
            return 19;
        }
        if (val instanceof Date) {
            return 10;
        }
        if (val instanceof Time) {
            return 8;
        }
        String s = String.valueOf(val);
        return s.length();
    }

    private static String toColumnLetters(int zeroBasedIndex) {
        StringBuilder sb = new StringBuilder(4);
        int n = zeroBasedIndex + 1;
        while (n > 0) {
            int rem = (n - 1) % 26;
            sb.append((char) ('A' + rem));
            n = (n - 1) / 26;
        }
        return sb.reverse().toString();
    }

    private static String sanitizeSheetName(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return DEFAULT_SHEET_NAME;
        }
        String cleaned = raw.trim().replaceAll("[\\\\/?*\\[\\]:]", " ");
        while (cleaned.startsWith("'")) {
            cleaned = cleaned.substring(1).trim();
        }
        while (cleaned.endsWith("'")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        }
        if (cleaned.isEmpty()) {
            return DEFAULT_SHEET_NAME;
        }
        return cleaned.length() > 31 ? cleaned.substring(0, 31) : cleaned;
    }

    private static String escapeXmlAttribute(String raw) {
        String clean = sanitizeXmlText(raw);
        StringBuilder sb = new StringBuilder(clean.length());
        for (int i = 0; i < clean.length(); i++) {
            char ch = clean.charAt(i);
            switch (ch) {
                case '&':
                    sb.append("&amp;");
                    break;
                case '<':
                    sb.append("&lt;");
                    break;
                case '>':
                    sb.append("&gt;");
                    break;
                case '"':
                    sb.append("&quot;");
                    break;
                case '\'':
                    sb.append("&apos;");
                    break;
                default:
                    sb.append(ch);
                    break;
            }
        }
        return sb.toString();
    }

    private static String buildContentTypesXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                + "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>"
                + "<Override PartName=\"/docProps/app.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/>"
                + "</Types>";
    }

    private static String buildRootRelsXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>"
                + "<Relationship Id=\"rId3\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties\" Target=\"docProps/app.xml\"/>"
                + "</Relationships>";
    }

    private static String buildCorePropsXml() {
        String nowIso = ISO_UTC.format(Instant.now());
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" "
                + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" "
                + "xmlns:dcterms=\"http://purl.org/dc/terms/\" "
                + "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<dc:title>Vista previa AS400 Data Migrator</dc:title>"
                + "<dc:creator>AS400 Data Migrator</dc:creator>"
                + "<dcterms:created xsi:type=\"dcterms:W3CDTF\">" + nowIso + "</dcterms:created>"
                + "<dcterms:modified xsi:type=\"dcterms:W3CDTF\">" + nowIso + "</dcterms:modified>"
                + "</cp:coreProperties>";
    }

    private static String buildAppPropsXml(String sheetName) {
        String escaped = escapeXmlAttribute(sheetName);
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Properties xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/extended-properties\" "
                + "xmlns:vt=\"http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes\">"
                + "<Application>AS400 Data Migrator</Application>"
                + "<HeadingPairs><vt:vector size=\"2\" baseType=\"variant\">"
                + "<vt:variant><vt:lpstr>Worksheets</vt:lpstr></vt:variant>"
                + "<vt:variant><vt:i4>1</vt:i4></vt:variant>"
                + "</vt:vector></HeadingPairs>"
                + "<TitlesOfParts><vt:vector size=\"1\" baseType=\"lpstr\">"
                + "<vt:lpstr>" + escaped + "</vt:lpstr>"
                + "</vt:vector></TitlesOfParts>"
                + "</Properties>";
    }

    private static String buildWorkbookXml(String sheetName) {
        String escaped = escapeXmlAttribute(sheetName);
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                + "<workbookPr date1904=\"false\"/>"
                + "<sheets><sheet name=\"" + escaped + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets>"
                + "</workbook>";
    }

    private static String buildWorkbookRelsXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>";
    }

    private static String buildStylesXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<numFmts count=\"3\">"
                + "<numFmt numFmtId=\"164\" formatCode=\"yyyy-mm-dd\"/>"
                + "<numFmt numFmtId=\"165\" formatCode=\"yyyy-mm-dd hh:mm:ss\"/>"
                + "<numFmt numFmtId=\"166\" formatCode=\"hh:mm:ss\"/>"
                + "</numFmts>"
                + "<fonts count=\"2\">"
                + "<font><sz val=\"10\"/><color rgb=\"FF1E293B\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"10\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>"
                + "</fonts>"
                + "<fills count=\"4\">"
                + "<fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF162A45\"/><bgColor indexed=\"64\"/></patternFill></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFF8FAFC\"/><bgColor indexed=\"64\"/></patternFill></fill>"
                + "</fills>"
                + "<borders count=\"3\">"
                + "<border><left/><right/><top/><bottom/><diagonal/></border>"
                + "<border>"
                + "<left style=\"thin\"><color rgb=\"FF2A4162\"/></left>"
                + "<right style=\"thin\"><color rgb=\"FF2A4162\"/></right>"
                + "<top style=\"thin\"><color rgb=\"FF162A45\"/></top>"
                + "<bottom style=\"thin\"><color rgb=\"FF0F172A\"/></bottom>"
                + "<diagonal/>"
                + "</border>"
                + "<border>"
                + "<left style=\"thin\"><color rgb=\"FFE2E8F0\"/></left>"
                + "<right style=\"thin\"><color rgb=\"FFE2E8F0\"/></right>"
                + "<top style=\"thin\"><color rgb=\"FFE2E8F0\"/></top>"
                + "<bottom style=\"thin\"><color rgb=\"FFE2E8F0\"/></bottom>"
                + "<diagonal/>"
                + "</border>"
                + "</borders>"
                + "<cellStyleXfs count=\"1\">"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/>"
                + "</cellStyleXfs>"
                + "<cellXfs count=\"14\">"
                // 0: default
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
                // 1: header
                + "<xf numFmtId=\"49\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"
                // 2-3: text (even/odd)
                + "<xf numFmtId=\"49\" fontId=\"0\" fillId=\"0\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"49\" fontId=\"0\" fillId=\"3\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\"/></xf>"
                // 4-5: integer (0)
                + "<xf numFmtId=\"1\" fontId=\"0\" fillId=\"0\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"1\" fontId=\"0\" fillId=\"3\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                // 6-7: decimal (General)
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"3\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\"/></xf>"
                // 8-9: date (yyyy-mm-dd)
                + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"3\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                // 10-11: datetime (yyyy-mm-dd hh:mm:ss)
                + "<xf numFmtId=\"165\" fontId=\"0\" fillId=\"0\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"165\" fontId=\"0\" fillId=\"3\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                // 12-13: time (hh:mm:ss)
                + "<xf numFmtId=\"166\" fontId=\"0\" fillId=\"0\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"166\" fontId=\"0\" fillId=\"3\" borderId=\"2\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "</cellXfs>"
                + "<cellStyles count=\"1\">"
                + "<cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/>"
                + "</cellStyles>"
                + "<dxfs count=\"0\"/>"
                + "<tableStyles count=\"0\" defaultTableStyle=\"TableStyleMedium2\" defaultPivotStyle=\"PivotStyleLight16\"/>"
                + "</styleSheet>";
    }
}
