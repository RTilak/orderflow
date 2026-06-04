package com.orderflow.task1;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orderflow.task1.model.AuditEntry;
import com.orderflow.task1.model.OrderEvent;
import com.orderflow.task1.model.OrderState;
import com.opencsv.CSVReader;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.exceptions.CsvValidationException;

import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/**
 * Core processing engine for Task 1.
 *
 * <p>Reads {@code order-events.csv} row by row, maintains per-order state through
 * the {@link StateMachine}, and records:
 * <ul>
 *   <li>Successful transitions → {@code workflow-audit.jsonl}</li>
 *   <li>Rejected / illegal events → {@code invalid-events.log}</li>
 *   <li>Post-processing anomaly detection (>20 events, post-terminal, etc.)</li>
 * </ul>
 *
 * <p>Assumes the CSV is broadly chronological per order. If events arrive
 * out of order, {@code firstEventTime} will reflect the first-seen row,
 * not the chronologically earliest timestamp.
 */
public class EventProcessor {

    private final StateMachine stateMachine;
    private final ObjectMapper mapper = new ObjectMapper();

    // Primary data stores
    private final Map<String, OrderState> orderStates = new LinkedHashMap<>();
    private final List<String> invalidEventLogs = new ArrayList<>();
    private final List<AuditEntry> auditEntries = new ArrayList<>();

    // Anomaly helpers — track raw row counts before state-machine filtering
    private final Map<String, Integer> totalEventCountByOrder = new HashMap<>();
    private final List<String> anomalies = new ArrayList<>();

    public EventProcessor(StateMachine stateMachine) {
        this.stateMachine = stateMachine;
    }

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    /**
     * Processes every row in the given CSV file. Call once; results are
     * accumulated in the getter fields.
     */
    public void processEvents(Path csvPath) throws IOException {
        try (CSVReader reader = new CSVReaderBuilder(new FileReader(csvPath.toFile()))
                .withSkipLines(1) // skip header
                .build()) {
            String[] cols;
            int lineNumber = 1; // header was line 1; data rows start at 2
            while ((cols = reader.readNext()) != null) {
                lineNumber++;
                processRow(cols, lineNumber);
            }
        } catch (CsvValidationException e) {
            throw new IOException("CSV parse error: " + e.getMessage(), e);
        }
        detectAnomalies();
    }

    /**
     * Writes {@code workflow-audit.jsonl} and {@code invalid-events.log} to outDir.
     */
    public void writeAuditAndLog(Path outDir) throws IOException {
        Files.createDirectories(outDir);

        // workflow-audit.jsonl
        Path auditPath = outDir.resolve("workflow-audit.jsonl");
        try (PrintWriter pw = new PrintWriter(
                new OutputStreamWriter(new FileOutputStream(auditPath.toFile()), "UTF-8"))) {
            for (AuditEntry entry : auditEntries) {
                pw.println(mapper.writeValueAsString(entry));
            }
        }

        // invalid-events.log
        Path invalidPath = outDir.resolve("invalid-events.log");
        try (PrintWriter pw = new PrintWriter(
                new OutputStreamWriter(new FileOutputStream(invalidPath.toFile()), "UTF-8"))) {
            if (invalidEventLogs.isEmpty()) {
                pw.println("# No invalid events detected.");
            } else {
                pw.println("# " + invalidEventLogs.size() + " invalid / rejected event(s) found:");
                for (String entry : invalidEventLogs) {
                    pw.println(entry);
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Private helpers
    // -----------------------------------------------------------------------

    private void processRow(String[] cols, int lineNumber) {
        if (cols.length < 5) {
            invalidEventLogs.add("Line " + lineNumber
                + ": insufficient columns — expected 5, got " + cols.length);
            return;
        }

        String orderId    = cols[0].trim();
        String tsRaw      = cols[1].trim();
        String eventType  = cols[2].trim();
        String actor      = cols[3].trim();
        String note       = cols[4].trim();

        if (orderId.isEmpty()) {
            invalidEventLogs.add("Line " + lineNumber + ": empty order_id — row skipped");
            return;
        }

        Instant timestamp;
        try {
            timestamp = Instant.parse(tsRaw);
        } catch (Exception e) {
            invalidEventLogs.add("Line " + lineNumber
                + ": invalid ISO-8601 timestamp '" + tsRaw + "' for order " + orderId);
            return;
        }

        // Track raw row count for anomaly detection
        totalEventCountByOrder.merge(orderId, 1, Integer::sum);

        // Lazily initialise state for first-seen order
        final Instant capturedTs = timestamp;
        OrderState state = orderStates.computeIfAbsent(orderId, id -> {
            OrderState s = new OrderState();
            s.setOrderId(id);
            s.setCurrentState("RECEIVED");
            s.setFirstEventTime(capturedTs);
            return s;
        });

        state.incrementTotalEventCount();
        state.setLastEventTime(timestamp);

        // Guard: no transitions out of terminal states
        if (stateMachine.isTerminal(state.getCurrentState())) {
            invalidEventLogs.add("Line " + lineNumber
                + ": order [" + orderId + "] already in terminal state ["
                + state.getCurrentState() + "] — ignoring event [" + eventType + "]");
            return;
        }

        // Attempt transition
        Optional<String> nextState = stateMachine.getNextState(state.getCurrentState(), eventType);
        if (nextState.isPresent()) {
            String fromState = state.getCurrentState();
            String toState   = nextState.get();

            // Record audit entry
            AuditEntry audit = new AuditEntry();
            audit.setOrderId(orderId);
            audit.setFrom(fromState);
            audit.setTo(toState);
            audit.setEventType(eventType);
            audit.setTimestamp(timestamp.toString());
            auditEntries.add(audit);

            // Update live state
            state.setCurrentState(toState);
            state.addAppliedEvent(new OrderEvent(orderId, timestamp, eventType, actor, note));
            if (stateMachine.isTerminal(toState)) {
                state.setTerminalTime(timestamp);
            }

        } else {
            invalidEventLogs.add("Line " + lineNumber
                + ": illegal transition — order [" + orderId + "] in state ["
                + state.getCurrentState() + "] on event [" + eventType + "]");
        }
    }

    /** Scans processed data for notable anomalies and populates {@link #anomalies}. */
    private void detectAnomalies() {
        // 1. Orders with >20 total events
        totalEventCountByOrder.forEach((orderId, count) -> {
            if (count > 20) {
                anomalies.add("HIGH_EVENT_COUNT — order [" + orderId + "] has " + count
                    + " total CSV rows (threshold: >20). Possible runaway event generation.");
            }
        });

        // 2. Post-terminal events (events on an already-terminal order)
        Map<String, Integer> postTerminalCount = new LinkedHashMap<>();
        for (String log : invalidEventLogs) {
            if (log.contains("already in terminal state")) {
                String orderId = extractOrderIdFromLog(log);
                if (orderId != null) {
                    postTerminalCount.merge(orderId, 1, Integer::sum);
                }
            }
        }
        postTerminalCount.forEach((orderId, count) ->
            anomalies.add("POST_TERMINAL_EVENTS — order [" + orderId + "] received " + count
                + " event(s) after reaching a terminal state. Stale/duplicate events suspected."));

        // 3. Orders with multiple illegal transition attempts
        Map<String, Integer> illegalCount = new LinkedHashMap<>();
        for (String log : invalidEventLogs) {
            if (log.contains("illegal transition")) {
                String orderId = extractOrderIdFromLog(log);
                if (orderId != null) {
                    illegalCount.merge(orderId, 1, Integer::sum);
                }
            }
        }
        illegalCount.forEach((orderId, count) -> {
            if (count >= 2) {
                anomalies.add("REPEATED_ILLEGAL_TRANSITIONS — order [" + orderId + "] attempted "
                    + count + " illegal transition(s). Possible integration bug or event replay.");
            }
        });
    }

    /** Best-effort extraction of order ID from a log line. */
    private String extractOrderIdFromLog(String logLine) {
        // Lines contain patterns like "order [ORD-XXX]"
        int start = logLine.indexOf("order [");
        if (start == -1) return null;
        start += 7;
        int end = logLine.indexOf(']', start);
        if (end == -1) return null;
        return logLine.substring(start, end).trim();
    }

    // -----------------------------------------------------------------------
    // Getters
    // -----------------------------------------------------------------------

    public Map<String, OrderState> getOrderStates()      { return orderStates; }
    public List<String>            getInvalidEventLogs()  { return invalidEventLogs; }
    public List<AuditEntry>        getAuditEntries()      { return auditEntries; }
    public List<String>            getAnomalies()         { return anomalies; }
}
