package com.orderflow.task2;

import com.orderflow.task2.model.EnrichedRequest;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.MessageFormat;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Stage 4 (final) of the pipeline — exports all enriched requests to:
 *
 * <ul>
 *   <li>{@code request-timeline.txt} — one block per VALIDATED request,
 *       English summary (≤80 chars/line, ≤3 lines) + Hindi translation</li>
 *   <li>{@code pipeline-summary.xlsx} — count sheet per action type</li>
 *   <li>{@code rejections.md}         — top-3 rejections per action type</li>
 * </ul>
 */
public class Exporter {

    /** Maximum characters per wrapped line. */
    public static final int MAX_LINE_WIDTH = 80;

    /** Maximum summary lines per block section. */
    private static final int MAX_SUMMARY_LINES = 3;

    private static final DateTimeFormatter ISO_FMT = DateTimeFormatter.ISO_INSTANT;

    private final Properties hindiProps;

    public Exporter() {
        this.hindiProps = loadHindiProps();
    }

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    public void export(List<EnrichedRequest> requests, Path outDir) throws IOException {
        Files.createDirectories(outDir);
        writeTimeline(requests, outDir);
        writeSummaryExcel(requests, outDir);
        writeRejectionsReport(requests, outDir);
    }

    // -----------------------------------------------------------------------
    // request-timeline.txt
    // -----------------------------------------------------------------------

    private void writeTimeline(List<EnrichedRequest> requests, Path outDir) throws IOException {
        Path path = outDir.resolve("request-timeline.txt");
        try (PrintWriter pw = new PrintWriter(
                new OutputStreamWriter(new FileOutputStream(path.toFile()), StandardCharsets.UTF_8))) {

            int blockNumber = 0;
            for (EnrichedRequest req : requests) {
                if (!req.isValidated()) continue;
                blockNumber++;
                writeBlock(pw, blockNumber, req);
            }
        }
        System.out.println("  [OK] request-timeline.txt");
    }

    private void writeBlock(PrintWriter pw, int blockNumber, EnrichedRequest req) {
        Instant createdAt = Instant.parse(req.getCreatedAt());
        Instant endTime   = createdAt.plusSeconds(5); // nominal processing window

        // ── Block header ────────────────────────────────────────────────────
        pw.println(blockNumber);
        pw.println(req.getRequestId() + " | " + ISO_FMT.format(createdAt));
        pw.println(ISO_FMT.format(createdAt) + " --> " + ISO_FMT.format(endTime));

        // ── English summary (≤80 chars/line, ≤3 lines) ─────────────────────
        String englishText = buildEnglishSummary(req);
        Set<String> noBreak = Set.of(
            req.getRequestId() != null ? req.getRequestId() : "",
            req.getCustomerId() != null ? req.getCustomerId() : "",
            req.getAction()     != null ? req.getAction()     : ""
        );
        List<String> englishLines = wrapText(englishText, MAX_LINE_WIDTH, noBreak);
        englishLines.stream().limit(MAX_SUMMARY_LINES).forEach(pw::println);

        // ── Hindi summary (≤3 lines) ────────────────────────────────────────
        List<String> hindiLines = buildHindiSummary(req);
        hindiLines.stream().limit(MAX_SUMMARY_LINES).forEach(pw::println);

        pw.println(); // blank separator between blocks
    }

    private String buildEnglishSummary(EnrichedRequest req) {
        String cid    = req.getCustomerId();
        String action = req.getAction();
        String payload = req.getPayload() != null ? req.getPayload() : "";
        return switch (action) {
            case "CREATE_ORDER"   ->
                action + " for customer " + cid + ": order payload received and queued for fulfilment.";
            case "CANCEL_ORDER"   ->
                action + " for customer " + cid + ": " + payload + " — cancellation initiated.";
            case "UPDATE_ADDRESS" ->
                action + " for customer " + cid + ": new delivery address validated and stored.";
            default               ->
                action + " for customer " + cid + ": request processed successfully.";
        };
    }

    private List<String> buildHindiSummary(EnrichedRequest req) {
        String action = req.getAction();
        String cid    = req.getCustomerId();
        List<String> lines = new ArrayList<>();
        try {
            // Prefer action-specific template, fall back to DEFAULT
            String key = hindiProps.containsKey(action + ".summary")
                ? action + ".summary"
                : "DEFAULT.summary";
            String template = hindiProps.getProperty(key, "अनुरोध संसाधित किया गया। ग्राहक {0}।");
            String line = MessageFormat.format(template, cid);
            lines.addAll(wrapText(line, MAX_LINE_WIDTH, Set.of()));
        } catch (Exception e) {
            lines.add("अनुरोध संसाधित किया गया।");
        }
        return lines;
    }

    // -----------------------------------------------------------------------
    // Word-wrap (public for testability)
    // -----------------------------------------------------------------------

    /**
     * Greedy word-wrap: splits {@code text} on spaces and wraps lines at
     * {@code maxWidth} characters. Words in {@code noBreakTokens} are never
     * split across lines. Lines that exceed maxWidth due to a single very-long
     * word are emitted as-is (no hard character break in the middle of a word).
     *
     * @param text          text to wrap
     * @param maxWidth      maximum characters per output line
     * @param noBreakTokens tokens that must not be split (currently enforced
     *                      by the greedy split-on-space strategy)
     * @return list of wrapped lines, never null
     */
    public static List<String> wrapText(String text, int maxWidth, Set<String> noBreakTokens) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isBlank()) return result;

        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();

        for (String word : words) {
            if (word.isEmpty()) continue;
            if (line.length() == 0) {
                line.append(word);
            } else if (line.length() + 1 + word.length() <= maxWidth) {
                line.append(' ').append(word);
            } else {
                result.add(line.toString());
                line = new StringBuilder(word);
            }
        }
        if (line.length() > 0) {
            result.add(line.toString());
        }
        return result;
    }

    // -----------------------------------------------------------------------
    // pipeline-summary.xlsx
    // -----------------------------------------------------------------------

    private void writeSummaryExcel(List<EnrichedRequest> requests, Path outDir)
            throws IOException {

        // Group all requests by action type (including REJECTED ones for totals)
        Map<String, List<EnrichedRequest>> byAction = requests.stream()
            .collect(Collectors.groupingBy(r -> r.getAction() != null ? r.getAction() : "UNKNOWN",
                LinkedHashMap::new, Collectors.toList()));

        try (Workbook wb = new XSSFWorkbook()) {
            CellStyle headerStyle = buildHeaderStyle(wb);

            // Overview sheet — all action types summarised
            Sheet overview = wb.createSheet("Overview");
            writeHeaderRow(overview, headerStyle,
                new String[]{"action", "total_requests", "accepted", "rejected"});

            int rowNum = 1;
            for (Map.Entry<String, List<EnrichedRequest>> entry : byAction.entrySet()) {
                String action = entry.getKey();
                List<EnrichedRequest> group = entry.getValue();
                long accepted = group.stream().filter(EnrichedRequest::isValidated).count();
                long rejected = group.stream().filter(EnrichedRequest::isRejected).count();

                Row row = overview.createRow(rowNum++);
                row.createCell(0).setCellValue(action);
                row.createCell(1).setCellValue(group.size());
                row.createCell(2).setCellValue(accepted);
                row.createCell(3).setCellValue(rejected);
            }
            autoSize(overview, 4);

            // One detail sheet per action
            for (Map.Entry<String, List<EnrichedRequest>> entry : byAction.entrySet()) {
                String sheetName = entry.getKey().substring(0, Math.min(31, entry.getKey().length()));
                Sheet detail = wb.createSheet(sheetName);
                writeHeaderRow(detail, headerStyle,
                    new String[]{"request_id", "customer_id", "created_at", "stage", "rejection_reason"});

                int dRow = 1;
                for (EnrichedRequest req : entry.getValue()) {
                    Row row = detail.createRow(dRow++);
                    row.createCell(0).setCellValue(nvl(req.getRequestId()));
                    row.createCell(1).setCellValue(nvl(req.getCustomerId()));
                    row.createCell(2).setCellValue(nvl(req.getCreatedAt()));
                    row.createCell(3).setCellValue(nvl(req.getStage()));
                    row.createCell(4).setCellValue(nvl(req.getRejectionReason()));
                }
                autoSize(detail, 5);
            }

            Path xlsxPath = outDir.resolve("pipeline-summary.xlsx");
            try (FileOutputStream fos = new FileOutputStream(xlsxPath.toFile())) {
                wb.write(fos);
            }
        }
        System.out.println("  [OK] pipeline-summary.xlsx");
    }

    // -----------------------------------------------------------------------
    // rejections.md
    // -----------------------------------------------------------------------

    private void writeRejectionsReport(List<EnrichedRequest> requests, Path outDir)
            throws IOException {
        Map<String, List<EnrichedRequest>> rejectedByAction = requests.stream()
            .filter(EnrichedRequest::isRejected)
            .collect(Collectors.groupingBy(r -> r.getAction() != null ? r.getAction() : "UNKNOWN",
                LinkedHashMap::new, Collectors.toList()));

        Path path = outDir.resolve("rejections.md");
        try (PrintWriter pw = new PrintWriter(
                new OutputStreamWriter(new FileOutputStream(path.toFile()), StandardCharsets.UTF_8))) {
            pw.println("# Pipeline Rejection Report — Top 3 Per Action Type");
            pw.println();

            if (rejectedByAction.isEmpty()) {
                pw.println("_No rejections._");
            } else {
                for (Map.Entry<String, List<EnrichedRequest>> entry : rejectedByAction.entrySet()) {
                    pw.println("## " + entry.getKey());
                    entry.getValue().stream().limit(3).forEach(req -> {
                        pw.println("- **Request ID:** `" + nvl(req.getRequestId()) + "`  ");
                        pw.println("  **Reason:** " + nvl(req.getRejectionReason()));
                    });
                    pw.println();
                }
            }
        }
        System.out.println("  [OK] rejections.md");
    }

    // -----------------------------------------------------------------------
    // Hindi properties loader
    // -----------------------------------------------------------------------

    private Properties loadHindiProps() {
        Properties props = new Properties();
        try (InputStream is = Exporter.class.getClassLoader()
                .getResourceAsStream("i18n/messages_hi.properties")) {
            if (is != null) {
                props.load(new InputStreamReader(is, StandardCharsets.UTF_8));
            } else {
                System.err.println("[Exporter] Warning: messages_hi.properties not found on classpath");
            }
        } catch (IOException e) {
            System.err.println("[Exporter] Warning: failed to load Hindi properties — " + e.getMessage());
        }
        return props;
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
        for (int i = 0; i < numCols; i++) sheet.autoSizeColumn(i);
    }

    private String nvl(String s) { return s != null ? s : ""; }
}
