package com.orderflow.task1;

import com.orderflow.task1.model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Task 1 — Workflow Replay Engine.
 *
 * <p>Tests cover:
 * <ul>
 *   <li>Valid state-machine transitions</li>
 *   <li>Illegal transition detection</li>
 *   <li>Terminal state guarding</li>
 *   <li>Invalid event counting</li>
 *   <li>Duration calculation</li>
 *   <li>Anomaly detection (>20 events, post-terminal events)</li>
 * </ul>
 */
class WorkflowTest {

    private StateMachine stateMachine;

    @BeforeEach
    void setUp() {
        stateMachine = new StateMachine(buildTestDefinition());
    }

    // ── StateMachine unit tests ───────────────────────────────────────────────

    @Test
    @DisplayName("Valid transition: RECEIVED + VALIDATE_OK → VALIDATED")
    void validTransitionReturnsNextState() {
        Optional<String> next = stateMachine.getNextState("RECEIVED", "VALIDATE_OK");
        assertTrue(next.isPresent(), "Transition should exist");
        assertEquals("VALIDATED", next.get());
    }

    @Test
    @DisplayName("Full happy-path chain: RECEIVED → VALIDATED → PROCESSING → COMPLETED")
    void fullHappyPathChain() {
        String state = "RECEIVED";
        state = stateMachine.getNextState(state, "VALIDATE_OK").orElseThrow();
        assertEquals("VALIDATED", state);
        state = stateMachine.getNextState(state, "START_PROCESS").orElseThrow();
        assertEquals("PROCESSING", state);
        state = stateMachine.getNextState(state, "COMPLETE").orElseThrow();
        assertEquals("COMPLETED", state);
    }

    @Test
    @DisplayName("Illegal transition returns empty Optional")
    void illegalTransitionReturnsEmpty() {
        // RECEIVED cannot jump to COMPLETE
        Optional<String> next = stateMachine.getNextState("RECEIVED", "COMPLETE");
        assertFalse(next.isPresent(), "Illegal transition should return empty");
    }

    @Test
    @DisplayName("Unknown event type returns empty Optional")
    void unknownEventReturnsEmpty() {
        Optional<String> next = stateMachine.getNextState("VALIDATED", "SOME_BOGUS_EVENT");
        assertFalse(next.isPresent());
    }

    @Test
    @DisplayName("All terminal states are recognised")
    void terminalStatesAreRecognised() {
        assertTrue(stateMachine.isTerminal("COMPLETED"));
        assertTrue(stateMachine.isTerminal("FAILED"));
        assertTrue(stateMachine.isTerminal("CANCELLED"));
    }

    @Test
    @DisplayName("Non-terminal states are not flagged as terminal")
    void nonTerminalStatesAreNotTerminal() {
        assertFalse(stateMachine.isTerminal("RECEIVED"));
        assertFalse(stateMachine.isTerminal("VALIDATED"));
        assertFalse(stateMachine.isTerminal("PROCESSING"));
    }

    // ── EventProcessor integration tests ─────────────────────────────────────

    @Test
    @DisplayName("Single valid happy-path CSV produces 3 audit entries and 0 invalid events")
    void happyPathCsvProducesCleanOutput(@TempDir Path tmp) throws Exception {
        Path csv = writeCsv(tmp, "happy.csv",
            "order_id,timestamp,event_type,actor,note",
            "ORD-H1,2024-06-01T08:00:00Z,VALIDATE_OK,system,ok",
            "ORD-H1,2024-06-01T08:10:00Z,START_PROCESS,proc-1,started",
            "ORD-H1,2024-06-01T08:30:00Z,COMPLETE,proc-1,done"
        );

        EventProcessor processor = new EventProcessor(stateMachine);
        processor.processEvents(csv);

        assertEquals(1, processor.getOrderStates().size(), "One order expected");
        assertEquals(3, processor.getAuditEntries().size(), "3 transitions expected");
        assertEquals(0, processor.getInvalidEventLogs().size(), "No invalid events");

        OrderState state = processor.getOrderStates().get("ORD-H1");
        assertNotNull(state);
        assertEquals("COMPLETED", state.getCurrentState());
    }

    @Test
    @DisplayName("Illegal transition is logged and order state is unchanged")
    void illegalTransitionIsLogged(@TempDir Path tmp) throws Exception {
        Path csv = writeCsv(tmp, "illegal.csv",
            "order_id,timestamp,event_type,actor,note",
            "ORD-I1,2024-06-01T08:00:00Z,VALIDATE_OK,system,ok",
            "ORD-I1,2024-06-01T08:05:00Z,COMPLETE,system,illegal-jump"  // VALIDATED → COMPLETE not allowed
        );

        EventProcessor processor = new EventProcessor(stateMachine);
        processor.processEvents(csv);

        assertEquals(1, processor.getInvalidEventLogs().size());
        assertTrue(processor.getInvalidEventLogs().get(0).contains("illegal transition"));
        assertEquals("VALIDATED", processor.getOrderStates().get("ORD-I1").getCurrentState());
    }

    @Test
    @DisplayName("Post-terminal event is logged and state remains terminal")
    void postTerminalEventIsLogged(@TempDir Path tmp) throws Exception {
        Path csv = writeCsv(tmp, "postterminal.csv",
            "order_id,timestamp,event_type,actor,note",
            "ORD-P1,2024-06-01T08:00:00Z,VALIDATE_OK,system,ok",
            "ORD-P1,2024-06-01T08:10:00Z,START_PROCESS,proc-1,started",
            "ORD-P1,2024-06-01T08:20:00Z,COMPLETE,proc-1,done",
            "ORD-P1,2024-06-01T08:25:00Z,FAIL,stale-agent,post-terminal"  // after COMPLETED
        );

        EventProcessor processor = new EventProcessor(stateMachine);
        processor.processEvents(csv);

        assertEquals(1, processor.getInvalidEventLogs().size());
        assertTrue(processor.getInvalidEventLogs().get(0).contains("terminal state"));
        assertEquals("COMPLETED", processor.getOrderStates().get("ORD-P1").getCurrentState());
    }

    @Test
    @DisplayName("Duration is calculated correctly from first to terminal event")
    void durationCalculatedCorrectly(@TempDir Path tmp) throws Exception {
        Path csv = writeCsv(tmp, "duration.csv",
            "order_id,timestamp,event_type,actor,note",
            "ORD-D1,2024-06-01T08:00:00Z,VALIDATE_OK,system,ok",
            "ORD-D1,2024-06-01T08:30:00Z,START_PROCESS,proc-1,started",
            "ORD-D1,2024-06-01T09:00:00Z,COMPLETE,proc-1,done"  // 60 min after first event
        );

        EventProcessor processor = new EventProcessor(stateMachine);
        processor.processEvents(csv);

        OrderState state = processor.getOrderStates().get("ORD-D1");
        assertNotNull(state);
        assertEquals(60L, state.getDurationMinutes(), "Duration should be exactly 60 minutes");
    }

    @Test
    @DisplayName("In-progress order uses lastEventTime for duration")
    void inProgressOrderUsesLastEventTime(@TempDir Path tmp) throws Exception {
        Path csv = writeCsv(tmp, "inprogress.csv",
            "order_id,timestamp,event_type,actor,note",
            "ORD-IP1,2024-06-01T08:00:00Z,VALIDATE_OK,system,ok",
            "ORD-IP1,2024-06-01T09:00:00Z,START_PROCESS,proc-1,started"  // still processing
        );

        EventProcessor processor = new EventProcessor(stateMachine);
        processor.processEvents(csv);

        OrderState state = processor.getOrderStates().get("ORD-IP1");
        assertNotNull(state);
        assertTrue(state.isInProgress());
        assertEquals(60L, state.getDurationMinutes());
    }

    @Test
    @DisplayName("Invalid CSV timestamp is logged as invalid event")
    void invalidTimestampIsLogged(@TempDir Path tmp) throws Exception {
        Path csv = writeCsv(tmp, "badts.csv",
            "order_id,timestamp,event_type,actor,note",
            "ORD-TS1,NOT_A_TIMESTAMP,VALIDATE_OK,system,ok"
        );

        EventProcessor processor = new EventProcessor(stateMachine);
        processor.processEvents(csv);

        assertEquals(1, processor.getInvalidEventLogs().size());
        assertTrue(processor.getInvalidEventLogs().get(0).contains("invalid ISO-8601"));
    }

    @Test
    @DisplayName("Multiple orders are tracked independently")
    void multipleOrdersTrackedIndependently(@TempDir Path tmp) throws Exception {
        Path csv = writeCsv(tmp, "multi.csv",
            "order_id,timestamp,event_type,actor,note",
            "ORD-M1,2024-06-01T08:00:00Z,VALIDATE_OK,system,ok",
            "ORD-M2,2024-06-01T08:01:00Z,VALIDATE_OK,system,ok",
            "ORD-M1,2024-06-01T08:10:00Z,START_PROCESS,proc-1,started",
            "ORD-M1,2024-06-01T08:20:00Z,COMPLETE,proc-1,done",
            "ORD-M2,2024-06-01T08:30:00Z,CANCEL,customer,no-longer-needed"
        );

        EventProcessor processor = new EventProcessor(stateMachine);
        processor.processEvents(csv);

        assertEquals(2, processor.getOrderStates().size());
        assertEquals("COMPLETED",  processor.getOrderStates().get("ORD-M1").getCurrentState());
        assertEquals("CANCELLED",  processor.getOrderStates().get("ORD-M2").getCurrentState());
    }

    @Test
    @DisplayName("Order with >20 total events triggers anomaly detection")
    void highEventCountTriggersAnomaly(@TempDir Path tmp) throws Exception {
        // Build a CSV where the same order has 22 rows (many illegal)
        List<String> lines = new ArrayList<>();
        lines.add("order_id,timestamp,event_type,actor,note");
        String base = "2024-06-01T08:0";
        lines.add("ORD-BIG,2024-06-01T08:00:00Z,VALIDATE_OK,system,ok");
        for (int i = 1; i <= 21; i++) {
            lines.add("ORD-BIG,2024-06-01T08:" + String.format("%02d", i) + ":00Z,VALIDATE_OK,system,retry-" + i);
        }

        Path csv = writeCsv(tmp, "bigorder.csv", lines.toArray(new String[0]));
        EventProcessor processor = new EventProcessor(stateMachine);
        processor.processEvents(csv);

        boolean found = processor.getAnomalies().stream()
            .anyMatch(a -> a.contains("ORD-BIG") && a.contains("HIGH_EVENT_COUNT"));
        assertTrue(found, "Expected HIGH_EVENT_COUNT anomaly for ORD-BIG");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Path writeCsv(Path dir, String filename, String... lines) throws IOException {
        Path file = dir.resolve(filename);
        Files.write(file, Arrays.asList(lines));
        return file;
    }

    private WorkflowDefinition buildTestDefinition() {
        WorkflowDefinition def = new WorkflowDefinition();
        def.setStates(List.of("RECEIVED", "VALIDATED", "PROCESSING",
                               "COMPLETED", "FAILED", "CANCELLED"));
        def.setTransitions(List.of(
            trans("RECEIVED",   "VALIDATE_OK",   "VALIDATED"),
            trans("RECEIVED",   "VALIDATE_FAIL",  "FAILED"),
            trans("RECEIVED",   "CANCEL",          "CANCELLED"),
            trans("VALIDATED",  "START_PROCESS",   "PROCESSING"),
            trans("VALIDATED",  "CANCEL",          "CANCELLED"),
            trans("PROCESSING", "COMPLETE",         "COMPLETED"),
            trans("PROCESSING", "FAIL",             "FAILED"),
            trans("PROCESSING", "CANCEL",           "CANCELLED")
        ));
        return def;
    }

    private Transition trans(String from, String on, String to) {
        Transition t = new Transition();
        t.setFrom(from);
        t.setOn(on);
        t.setTo(to);
        return t;
    }
}
