package com.ajinusa.aspire.util;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

/**
 * The text of an uploaded or dropped ADP report (owner, 2026-12-21: the "Daily Attendance Total"
 * comes from ADP as an Excel .xls file). A .csv file is decoded as before (TextDecoding); an Excel
 * file (.xls or .xlsx, Apache POI) is turned into the same CSV text: the FIRST sheet, each cell as
 * Excel shows it (dates "12/17/2026", times "06:26"), so every import keeps reading CSV and needs
 * no change. The file stays in memory only.
 */
public final class ReportFile {

    private ReportFile() {
    }

    /** True for the file names the imports accept: .csv, .xls, .xlsx. */
    public static boolean isAccepted(String fileName) {
        String n = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        return n.endsWith(".csv") || isExcel(n);
    }

    /** True for an Excel file name (.xls or .xlsx). */
    public static boolean isExcel(String fileName) {
        String n = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        return n.endsWith(".xls") || n.endsWith(".xlsx");
    }

    /**
     * The file as CSV text. Excel files are recognised by their name; a file that is not really
     * Excel throws IOException ("not a readable Excel file").
     */
    public static String text(String fileName, byte[] bytes) throws IOException {
        return isExcel(fileName) ? excelToCsv(bytes) : TextDecoding.decode(bytes);
    }

    /** The first sheet of an Excel file as CSV text (blank rows kept as empty lines). */
    static String excelToCsv(byte[] bytes) throws IOException {
        try (Workbook book = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            if (book.getNumberOfSheets() == 0) {
                return "";
            }
            Sheet sheet = book.getSheetAt(0);
            // Cells as Excel shows them, US style (ADP writes US dates); formulas by their result.
            DataFormatter format = new DataFormatter(Locale.US);
            FormulaEvaluator formulas = book.getCreationHelper().createFormulaEvaluator();
            StringBuilder out = new StringBuilder();
            for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row != null) {
                    for (int c = 0; c < row.getLastCellNum(); c++) {
                        if (c > 0) {
                            out.append(',');
                        }
                        Cell cell = row.getCell(c);
                        out.append(csvField(cell == null ? "" : format.formatCellValue(cell, formulas)));
                    }
                }
                out.append("\r\n");
            }
            return out.toString();
        } catch (RuntimeException e) {
            // POI reports a damaged or disguised file with runtime exceptions.
            throw new IOException("not a readable Excel file", e);
        }
    }

    /** One CSV field: quoted when it holds a comma, a quote or a line break. */
    private static String csvField(String value) {
        String v = value == null ? "" : value;
        if (v.indexOf(',') < 0 && v.indexOf('"') < 0 && v.indexOf('\n') < 0 && v.indexOf('\r') < 0) {
            return v;
        }
        return '"' + v.replace("\"", "\"\"") + '"';
    }
}
