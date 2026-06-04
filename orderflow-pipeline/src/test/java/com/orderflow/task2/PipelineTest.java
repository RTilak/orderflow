package com.orderflow.task2;

import com.orderflow.task2.model.EnrichedRequest;
import com.orderflow.task2.model.Request;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Task 2 — Request Pipeline.
 *
 * <p>Covers:
 * <ul>
 *   <li>Parser — captures malformed JSON and blank lines</li>
 *   <li>Validator — all rule violations produce correct reason messages</li>
 *   <li>Enricher — stage assignment (VALIDATED / REJECTED)</li>
 *   <li>Exporter — 80-char line-wrap correctness</li>
 * </ul>
 */
class PipelineTest {

    private Validator validator;
    private Enricher  enricher;

    @BeforeEach
    void setUp() {
        validator = new Validator();
        enricher  = new Enricher();
    }

    // ── Parser ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Valid JSON line is parsed; malformed JSON line is captured as error")
    void parseErrorCapturedAndValidLineStored(@TempDir Path tmp) throws Exception {
        Path jsonl = writeJsonl(tmp, "requests.jsonl",
            "{\"request_id\":\"REQ-001\",\"created_at\":\"2024-06-01T10:00:00Z\","
                + "\"customer_id\":\"C-1\",\"action\":\"CREATE_ORDER\",\"payload\":\"test\"}",
            "{ malformed json }"
        );
        Path outDir = tmp.resolve("out");

        Parser parser = new Parser();
        parser.parse(jsonl, outDir);

        assertEquals(1, parser.getParsedRequests().size(), "One valid request expected");
        assertEquals(1, parser.getParseErrors().size(),    "One parse error expected");
        assertEquals("REQ-001", parser.getParsedRequests().get(0).getRequestId());
    }

    @Test
    @DisplayName("Blank lines in JSONL are silently ignored")
    void blankLinesIgnored(@TempDir Path tmp) throws Exception {
        Path jsonl = writeJsonl(tmp, "blank.jsonl",
            "",
            "{\"request_id\":\"REQ-B1\",\"created_at\":\"2024-06-01T10:00:00Z\","
                + "\"customer_id\":\"C-B\",\"action\":\"CREATE_ORDER\",\"payload\":\"p\"}",
            "   "
        );
        Parser parser = new Parser();
        parser.parse(jsonl, tmp.resolve("out"));
        assertEquals(1, parser.getParsedRequests().size());
        assertEquals(0, parser.getParseErrors().size());
    }

    @Test
    @DisplayName("Line number is set correctly on parsed request")
    void lineNumberSetOnParsedRequest(@TempDir Path tmp) throws Exception {
        Path jsonl = writeJsonl(tmp, "ln.jsonl",
            "{ bad }",    // line 1 → error
            "{\"request_id\":\"REQ-L2\",\"created_at\":\"2024-06-01T10:00:00Z\","
                + "\"customer_id\":\"C-2\",\"action\":\"CREATE_ORDER\",\"payload\":\"p\"}"
        );
        Parser parser = new Parser();
        parser.parse(jsonl, tmp.resolve("out"));
        assertEquals(2, parser.getParsedRequests().get(0).getLineNumber(),
            "Line number should be 2 (first line was malformed)");
    }

    // ── Validator ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("All valid fields → VALIDATED")
    void validRequestPassesValidation() {
        Request req = makeRequest("REQ-001", "2024-06-01T10:00:00Z", "C-1", "CREATE_ORDER", "test");
        Validator.ValidationResult r = validator.validate(req);
        assertTrue(r.valid());
        assertNull(r.reason());
    }

    @Test
    @DisplayName("Missing request_id → rejected")
    void missingRequestIdRejected() {
        Request req = makeRequest(null, "2024-06-01T10:00:00Z", "C-1", "CREATE_ORDER", "test");
        Validator.ValidationResult r = validator.validate(req);
        assertFalse(r.valid());
        assertTrue(r.reason().contains("request_id"));
    }

    @Test
    @DisplayName("Missing customer_id → rejected")
    void missingCustomerIdRejected() {
        Request req = makeRequest("REQ-002", "2024-06-01T10:00:00Z", null, "CREATE_ORDER", "test");
        Validator.ValidationResult r = validator.validate(req);
        assertFalse(r.valid());
        assertTrue(r.reason().contains("customer_id"));
    }

    @Test
    @DisplayName("Invalid created_at timestamp → rejected")
    void invalidTimestampRejected() {
        Request req = makeRequest("REQ-003", "not-a-date", "C-1", "CREATE_ORDER", "test");
        Validator.ValidationResult r = validator.validate(req);
        assertFalse(r.valid());
        assertTrue(r.reason().contains("created_at"));
    }

    @Test
    @DisplayName("Unknown action → rejected")
    void unknownActionRejected() {
        Request req = makeRequest("REQ-004", "2024-06-01T10:00:00Z", "C-1", "SHIP_ORDER", "test");
        Validator.ValidationResult r = validator.validate(req);
        assertFalse(r.valid());
        assertTrue(r.reason().contains("SHIP_ORDER"));
    }

    @Test
    @DisplayName("CANCEL_ORDER without order_id= in payload → rejected")
    void cancelOrderMissingOrderIdRejected() {
        Request req = makeRequest("REQ-005", "2024-06-01T10:00:00Z", "C-1",
            "CANCEL_ORDER", "cancel everything");
        Validator.ValidationResult r = validator.validate(req);
        assertFalse(r.valid());
        assertTrue(r.reason().contains("order_id="));
    }

    @Test
    @DisplayName("CANCEL_ORDER with order_id= in payload → VALIDATED")
    void cancelOrderWithOrderIdPasses() {
        Request req = makeRequest("REQ-006", "2024-06-01T10:00:00Z", "C-1",
            "CANCEL_ORDER", "order_id=ORD-001");
        Validator.ValidationResult r = validator.validate(req);
        assertTrue(r.valid());
    }

    @Test
    @DisplayName("UPDATE_ADDRESS with all fields → VALIDATED")
    void updateAddressPasses() {
        Request req = makeRequest("REQ-007", "2024-06-01T10:00:00Z", "C-1",
            "UPDATE_ADDRESS", "123 Main St, City");
        assertTrue(validator.validate(req).valid());
    }

    // ── Enricher ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Valid request gets stage = VALIDATED")
    void enricherSetsValidatedStage() {
        Request req = makeRequest("REQ-E1", "2024-06-01T10:00:00Z", "C-1", "CREATE_ORDER", "p");
        List<EnrichedRequest> result = enricher.enrich(List.of(req));
        assertEquals("VALIDATED", result.get(0).getStage());
        assertNull(result.get(0).getRejectionReason());
    }

    @Test
    @DisplayName("Invalid request gets stage = REJECTED with non-null reason")
    void enricherSetsRejectedStageWithReason() {
        Request req = makeRequest(null, "2024-06-01T10:00:00Z", "C-1", "CREATE_ORDER", "p");
        List<EnrichedRequest> result = enricher.enrich(List.of(req));
        assertEquals("REJECTED", result.get(0).getStage());
        assertNotNull(result.get(0).getRejectionReason());
    }

    @Test
    @DisplayName("Output list has same size as input list (nothing dropped in enrichment)")
    void enricherOutputSizeMatchesInput() {
        List<Request> input = List.of(
            makeRequest("REQ-E2", "2024-06-01T10:00:00Z", "C-1", "CREATE_ORDER", "p"),
            makeRequest(null,     "2024-06-01T10:00:00Z", "C-2", "CREATE_ORDER", "p")
        );
        List<EnrichedRequest> result = enricher.enrich(input);
        assertEquals(2, result.size());
    }

    // ── Exporter — wrapText ───────────────────────────────────────────────────

    @Test
    @DisplayName("All wrapped lines are ≤80 characters")
    void wrappedLinesNeverExceed80Chars() {
        String longText =
            "CREATE_ORDER for customer CUSTOMER-12345678: this is a long description that "
          + "needs to be wrapped across multiple lines to satisfy the eighty-character limit.";
        List<String> lines = Exporter.wrapText(longText, 80, Set.of());
        for (String line : lines) {
            assertTrue(line.length() <= 80,
                "Line exceeds 80 chars: '" + line + "' (len=" + line.length() + ")");
        }
    }

    @Test
    @DisplayName("Short text that fits in one line is not wrapped")
    void shortTextNotWrapped() {
        String text = "CREATE_ORDER for customer C-42: done.";
        List<String> lines = Exporter.wrapText(text, 80, Set.of());
        assertEquals(1, lines.size());
        assertEquals(text, lines.get(0));
    }

    @Test
    @DisplayName("Empty / null text returns empty list")
    void nullOrEmptyTextReturnsEmptyList() {
        assertTrue(Exporter.wrapText(null, 80, Set.of()).isEmpty());
        assertTrue(Exporter.wrapText("",   80, Set.of()).isEmpty());
        assertTrue(Exporter.wrapText("  ", 80, Set.of()).isEmpty());
    }

    @Test
    @DisplayName("End-to-end: Parser → Enricher produces correct stage counts")
    void endToEndParserToEnricher(@TempDir Path tmp) throws Exception {
        Path jsonl = writeJsonl(tmp, "e2e.jsonl",
            // valid
            "{\"request_id\":\"E2E-1\",\"created_at\":\"2024-06-01T10:00:00Z\","
                + "\"customer_id\":\"C-1\",\"action\":\"CREATE_ORDER\",\"payload\":\"p1\"}",
            // invalid — missing customer_id
            "{\"request_id\":\"E2E-2\",\"created_at\":\"2024-06-01T10:01:00Z\","
                + "\"action\":\"CREATE_ORDER\",\"payload\":\"p2\"}",
            // valid
            "{\"request_id\":\"E2E-3\",\"created_at\":\"2024-06-01T10:02:00Z\","
                + "\"customer_id\":\"C-3\",\"action\":\"CANCEL_ORDER\",\"payload\":\"order_id=ORD-100\"}"
        );

        Parser parser = new Parser();
        parser.parse(jsonl, tmp.resolve("out"));

        Enricher enricher = new Enricher();
        List<EnrichedRequest> enriched = enricher.enrich(parser.getParsedRequests());

        long validated = enriched.stream().filter(EnrichedRequest::isValidated).count();
        long rejected  = enriched.stream().filter(EnrichedRequest::isRejected).count();
        assertEquals(2, validated, "2 valid requests expected");
        assertEquals(1, rejected,  "1 rejected request expected");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Request makeRequest(String reqId, String createdAt, String customerId,
                                String action, String payload) {
        Request r = new Request();
        r.setRequestId(reqId);
        r.setCreatedAt(createdAt);
        r.setCustomerId(customerId);
        r.setAction(action);
        r.setPayload(payload);
        return r;
    }

    private Path writeJsonl(Path dir, String filename, String... lines) throws IOException {
        Path file = dir.resolve(filename);
        Files.write(file, Arrays.asList(lines), StandardCharsets.UTF_8);
        return file;
    }
}
