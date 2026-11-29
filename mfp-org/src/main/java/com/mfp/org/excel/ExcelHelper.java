package com.mfp.org.excel;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.*;

/**
 * Excel 模板与解析（员工导入 / 批量换工号，FR-EMP-04/07）
 */
@Slf4j
@Component
public class ExcelHelper {

    public static final String[] IMPORT_EMP_HEADERS =
            {"姓名(必填)", "出生年月(yyyy-MM-dd)", "地址", "手机号码", "邮箱", "部门(名称)", "岗位(名称)", "入职日期(yyyy-MM-dd)"};
    public static final String[] CHANGE_NO_HEADERS =
            {"旧工号(必填)", "新工号(留空自动取号)", "换号原因(必填)", "备注"};

    /** 生成模板 */
    public byte[] template(String[] headers) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("导入模板");
            CellStyle headStyle = wb.createCellStyle();
            org.apache.poi.ss.usermodel.Font font = wb.createFont();
            font.setBold(true);
            headStyle.setFont(font);
            Row head = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell c = head.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(headStyle);
                sheet.setColumnWidth(i, 20 * 256);
            }
            wb.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("生成模板失败", e);
        }
    }

    /** 解析上传文件为行 Map（header → value），跳过空行 */
    public List<Map<String, String>> parse(InputStream in) {
        List<Map<String, String>> rows = new ArrayList<>();
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheetAt(0);
            Row head = sheet.getRow(0);
            if (head == null) return rows;
            List<String> headers = new ArrayList<>();
            for (Cell c : head) {
                headers.add(cellString(c).replaceAll("\\(.*?\\)", "").trim());
            }
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                Map<String, String> map = new LinkedHashMap<>();
                boolean empty = true;
                for (int i = 0; i < headers.size(); i++) {
                    String v = i < row.getLastCellNum() && row.getCell(i) != null
                            ? cellString(row.getCell(i)) : "";
                    if (!v.isBlank()) empty = false;
                    map.put(headers.get(i), v);
                }
                if (!empty) {
                    map.put("_row", String.valueOf(r + 1));
                    rows.add(map);
                }
            }
            return rows;
        } catch (Exception e) {
            throw new IllegalArgumentException("Excel 解析失败：" + e.getMessage());
        }
    }

    private String cellString(Cell cell) {
        if (cell == null) return "";
        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                if (DateUtil.isCellDateFormatted(cell)) {
                    return cell.getLocalDateTimeCellValue().toLocalDate().toString();
                }
                double d = cell.getNumericCellValue();
                if (d == Math.rint(d)) return String.valueOf((long) d);
                return String.valueOf(d);
            }
            return cell.getStringCellValue().trim();
        } catch (Exception e) {
            return "";
        }
    }
}
