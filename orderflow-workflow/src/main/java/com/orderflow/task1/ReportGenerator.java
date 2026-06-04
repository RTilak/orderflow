package com.orderflow.task1;

import com.orderflow.task1.model.OrderEvent;
import com.orderflow.task1.model.OrderState;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.*;
import java.nio.file.*;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Generates {@code workflow-report.xlsx} and {@code highlights.md} in the output directory.
 *
 * <p>Workbook sheets:
 * <ol>
 *   <li><b>Summary</b> — top 5 orders by workflow duration</li>
 *   <li><b>InProgress</b> — orders not yet in a terminal state</li>
 *   <li><b>COMPLETED</b> — all completed orders</li>
 *   <li><b>FAILED</b> — all failed orders</li>
 *   <li><b>CANCELLED</b> — all cancelled orders</li>
 *   <li><b>Anomalies</b> — top 5 detected anomalies</li>
 * </ol>
 */
public class ReportGenerator {

    private static final DateTimeFormatter FMT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    // -----------------------------------------------------------------------
    // Entry point
    // -----------------------------------------------------------------------

    public void generate(Map<String, OrderState> orderStates,
                         List<String> anomalies,
                         Path outDir) throws IOException {
        Files.createDirectories(outDir);

        try (Workbook wb = new XSSFWorkbook()) {
            CellStyle headerStyle = buildHeaderStyle(wb);

            createSummarySheet(wb, headerStyle, orderStates);
            createInProgressSheet(wb, headerStyle, orderStates);
            createTerminalSheet(wb, headerStyle, orderStates, "COMPLETED");
            createTerminalSheet(wb, headerStyle, orderStates, "FAILED");
            createTerminalSheet(wb, headerStyle, orderStates, "CANCELLED");
            createAnomaliesSheet(wb, headerStyle, anomalies);

            Path xlsxPath = outDir.resolve("workflow-report.xlsx");
            try (FileOutputStream fos = new FileOutputStream(xlsxPath.toFile())) {
                wb.write(fos);
            }
            System.out.println("  [OK] workflow-report.xlsx");
        }

        writeHighlights(orderStates, outDir);
    }

    // -----------------------------------------------------------------------
    // Sheet builders
    // -----------------------------------------------------------------------

    private void createSummarySheet(Workbook wb, CellStyle hs,
                                    Map<String, OrderState> orderStates) {
        Sheet sheet = wb.createSheet("Summary");
        String[] headers = {"order_id", "current_or_final_state", "duration_minutes", "event_count"};
        writeHeaderRow(sheet, hs, headers);

        List<OrderState> top5 = orderStates.values().stream()
            .sorted(Comparator.comparingLong(OrderState::getDurationMinutes).reversed())
            .limit(5)
            .collect(Collectors.toList());

        int rowNum = 1;
        for (OrderState s : top5) {
            Row row = sheet.createRow(rowNum++);
            row.createCell(0).setCellValue(s.getOrderId());
            row.createCell(1).setCellValue(s.getCurrentState());
            row.createCell(2).setCellValue(s.getDurationMinutes());
            row.createCell(3).setCellValue(s.getAppliedEventCount());
        }
        autoSize(sheet, headers.length);
    }

    private void createInProgressSheet(Workbook wb, CellStyle hs,
                                       Map<String, OrderState> orderStates) {
        Sheet sheet = wb.createSheet("InProgress");
        String[] headers = {"order_id", "current_state", "duration_minutes",
                            "event_count", "first_event_utc", "last_event_utc"};
        writeHeaderRow(sheet, hs, headers);

        int rowNum = 1;
        for (OrderState s : orderStates.values()) {
            if (!s.isInProgress()) continue;
            Row row = sheet.createRow(rowNum++);
            row.createCell(0).setCellValue(s.getOrderId());
            row.createCell(1).setCellValue(s.getCurrentState());
            row.createCell(2).setCellValue(s.getDurationMinutes());
            row.createCell(3).setCellValue(s.getAppliedEventCount());
            row.createCell(4).setCellValue(s.getFirstEventTime() != null ? FMT.format(s.getFirstEventTime()) : "");
            row.createCell(5).setCellValue(s.getLastEventTime()  != null ? FMT.format(s.getLastEventTime())  : "");
        }
        autoSize(sheet, headers.length);
    }

    private void createTerminalSheet(Workbook wb, CellStyle hs,
                                     Map<String, OrderState> orderStates,
                                     String terminalState) {
        Sheet sheet = wb.createSheet(terminalState);
        String[] headers = {"order_id", "final_state", "duration_minutes",
                            "event_count", "terminal_time_utc"};
        writeHeaderRow(sheet, hs, headers);

        int rowNum = 1;
        for (OrderState s : orderStates.values()) {
            if (!terminalState.equals(s.getCurrentState())) continue;
            Row row = sheet.createRow(rowNum++);
            row.createCell(0).setCellValue(s.getOrderId());
            row.createCell(1).setCellValue(s.getCurrentState());
            row.createCell(2).setCellValue(s.getDurationMinutes());
            row.createCell(3).setCellValue(s.getAppliedEventCount());
            row.createCell(4).setCellValue(s.getTerminalTime() != null ? FMT.format(s.getTerminalTime()) : "");
        }
        autoSize(sheet, headers.length);
    }

    private void createAnomaliesSheet(Workbook wb, CellStyle hs, List<String> anomalies) {
        Sheet sheet = wb.createSheet("Anomalies");
        String[] headers = {"#", "anomaly_type", "description"};
        writeHeaderRow(sheet, hs, headers);

        List<String> top5 = anomalies.stream().limit(5).collect(Collectors.toList());
        int rowNum = 1;
        for (String anomaly : top5) {
            Row row = sheet.createRow(rowNum);
            row.createCell(0).setCellValue(rowNum);
            // Extract the anomaly type prefix if formatted as "TYPE — description"
            int dashIdx = anomaly.indexOf(" — ");
            if (dashIdx > 0) {
                row.createCell(1).setCellValue(anomaly.substring(0, dashIdx));
                row.createCell(2).setCellValue(anomaly.substring(dashIdx + 3));
            } else {
                row.createCell(1).setCellValue("ANOMALY");
                row.createCell(2).setCellValue(anomaly);
            }
            rowNum++;
        }
        autoSize(sheet, headers.length);
    }

    // -----------------------------------------------------------------------
    // highlights.md
    // -----------------------------------------------------------------------

    private void writeHighlights(Map<String, OrderState> orderStates, Path outDir)
            throws IOException {
        List<OrderState> top5 = orderStates.values().stream()
            .sorted(Comparator.comparingLong(OrderState::getDurationMinutes).reversed())
            .limit(5)
            .collect(Collectors.toList());

        Path highlightsPath = outDir.resolve("highlights.md");
        try (PrintWriter pw = new PrintWriter(
                new OutputStreamWriter(new FileOutputStream(highlightsPath.toFile()), "UTF-8"))) {

            pw.println("# OrderFlow — Workflow Highlights");
            pw.println();
            pw.println("## Top 5 Orders by Workflow Duration");
            pw.println();

            int rank = 1;
            for (OrderState s : top5) {
                pw.println("### " + rank + ". Order `" + s.getOrderId() + "`");
                pw.println("| Metric | Value |");
                pw.println("|--------|-------|");
                pw.println("| State  | `" + s.getCurrentState() + "` |");
                pw.println("| Duration | " + s.getDurationMinutes() + " minutes |");
                pw.println("| Applied events | " + s.getAppliedEventCount() + " |");
                pw.println();
                pw.println("**Critical steps:**");
                pw.println();

                List<OrderEvent> events = s.getAppliedEvents();
                int stepCount = Math.min(3, events.size());
                for (int i = 0; i < stepCount; i++) {
                    OrderEvent e = events.get(i);
                    String title = stepTitle(e, s);
                    String why   = stepWhy(e, s);
                    pw.printf("%d. **[%s]** `%s` at `%s`%n", i + 1,
                        title, e.getEventType(), FMT.format(e.getTimestamp()));
                    pw.println("   - " + why);
                }
                pw.println();
                rank++;
            }
        }
        System.out.println("  [OK] highlights.md");
    }

    private String stepTitle(OrderEvent e, OrderState order) {
        return switch (e.getEventType()) {
            case "VALIDATE_OK"   -> "Passed Validation";
            case "VALIDATE_FAIL" -> "Validation Failed";
            case "START_PROCESS" -> "Processing Kicked Off";
            case "COMPLETE"      -> "Order Fulfilled";
            case "FAIL"          -> "Processing Failure";
            case "CANCEL"        -> "Cancellation Triggered";
            default              -> e.getEventType();
        };
    }

    private String stepWhy(OrderEvent e, OrderState order) {
        return switch (e.getEventType()) {
            case "VALIDATE_OK"   -> "All required fields verified; order cleared to proceed.";
            case "VALIDATE_FAIL" -> "Validation rules rejected the order payload.";
            case "START_PROCESS" -> "Downstream processor picked up the validated order.";
            case "COMPLETE"      -> "All processing stages finished; order delivered successfully.";
            case "FAIL"          -> "A processing stage encountered an unrecoverable error.";
            case "CANCEL"        -> "Cancellation requested by " + e.getActor() + " — order halted.";
            default              -> e.getNote().isEmpty() ? "State transition applied." : e.getNote();
        };
    }

    // -----------------------------------------------------------------------
    // POI helpers
    // -----------------------------------------------------------------------

    private void writeHeaderRow(Sheet sheet, CellStyle style, String[] headers) {
        Row row = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(style);
        }
    }

    private CellStyle buildHeaderStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        return style;
    }

    private void autoSize(Sheet sheet, int numCols) {
        for (int i = 0; i < numCols; i++) {
            sheet.autoSizeColumn(i);
        }
    }
}
