package com.pos.catalog.importer;

import com.pos.common.error.ApiException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

/**
 * Reads the product Excel template: one row per size/colour. Columns:
 * Article code | Name | Category | Season | Size | Colour | Price | Barcode | SKU | Reorder level.
 */
@Component
public class ExcelProductImporter {

    static final String[] HEADERS = {
            "Article code", "Name", "Category", "Season", "Size", "Colour", "Price", "Barcode", "SKU", "Reorder level"};
    private static final int MAX_ROWS = 20_000;

    public List<ImportRow> read(InputStream in) {
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheetAt(0);
            checkHeader(sheet.getRow(0));
            DataFormatter fmt = new DataFormatter();
            List<ImportRow> rows = new ArrayList<>();
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row r = sheet.getRow(i);
                if (r == null || isBlank(r, fmt)) continue;
                if (rows.size() >= MAX_ROWS) {
                    throw ApiException.badRequest("FILE_TOO_LARGE", "Up to " + MAX_ROWS + " rows per file.");
                }
                rows.add(new ImportRow(i + 1,
                        text(r, 0, fmt), text(r, 1, fmt), text(r, 2, fmt), text(r, 3, fmt), text(r, 4, fmt),
                        text(r, 5, fmt), number(r, 6, fmt), code(r, 7, fmt), code(r, 8, fmt), integer(r, 9, fmt),
                        null, null));
            }
            return rows;
        } catch (IOException | RuntimeException e) {
            if (e instanceof ApiException api) throw api;
            throw ApiException.badRequest("FILE_UNREADABLE", "This file couldn't be read. Use the .xlsx template.");
        }
    }

    public byte[] template() {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet s = wb.createSheet("Products");
            XSSFCellStyle bold = wb.createCellStyle();
            Font f = wb.createFont();
            f.setBold(true);
            bold.setFont(f);
            Row h = s.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                Cell c = h.createCell(i);
                c.setCellValue(HEADERS[i]);
                c.setCellStyle(bold);
                s.setColumnWidth(i, (i == 1 ? 36 : 16) * 256);
            }
            Object[][] sample = {
                    {"UG-BJ-01", "Premium Full-Zip Bomber Jacket", "Jackets", "Winter 2026", "M", "Black", 7000, "", "", 3},
                    {"UG-BJ-01", "Premium Full-Zip Bomber Jacket", "Jackets", "Winter 2026", "L", "Black", 7000, "", "", 3},
            };
            for (int r = 0; r < sample.length; r++) {
                Row row = s.createRow(r + 1);
                for (int c = 0; c < sample[r].length; c++) {
                    Object v = sample[r][c];
                    if (v instanceof Integer n) row.createCell(c).setCellValue(n);
                    else row.createCell(c).setCellValue((String) v);
                }
            }
            s.createFreezePane(0, 1);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void checkHeader(Row h) {
        DataFormatter fmt = new DataFormatter();
        for (int i = 0; i < 7; i++) {
            String got = h == null ? "" : fmt.formatCellValue(h.getCell(i)).trim();
            if (!got.equalsIgnoreCase(HEADERS[i])) {
                throw ApiException.badRequest("WRONG_TEMPLATE",
                        "Column " + (char) ('A' + i) + " should be \"" + HEADERS[i] + "\". Download the template.");
            }
        }
    }

    private static boolean isBlank(Row r, DataFormatter fmt) {
        for (int i = 0; i < HEADERS.length; i++) {
            if (!fmt.formatCellValue(r.getCell(i)).isBlank()) return false;
        }
        return true;
    }

    private static String text(Row r, int i, DataFormatter fmt) {
        String s = fmt.formatCellValue(r.getCell(i)).trim();
        return s.isEmpty() ? null : s;
    }

    /** Barcodes and SKUs typed as numbers must not turn into 2.00E+12. */
    private static String code(Row r, int i, DataFormatter fmt) {
        Cell c = r.getCell(i);
        if (c != null && c.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros().toPlainString();
        }
        return text(r, i, fmt);
    }

    private static BigDecimal number(Row r, int i, DataFormatter fmt) {
        Cell c = r.getCell(i);
        if (c != null && c.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(c.getNumericCellValue());
        }
        String s = text(r, i, fmt);
        if (s == null) return null;
        try {
            return new BigDecimal(s.replace(",", "").replaceAll("(?i)^rs\\.?\\s*", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer integer(Row r, int i, DataFormatter fmt) {
        BigDecimal n = number(r, i, fmt);
        return n == null ? null : n.intValue();
    }
}
