================================================================================
  ORDERFLOW — RESEARCH LOG & HONESTY DECLARATION
================================================================================

Role       : Senior Platform Developer
Assignment : OrderFlow Batch Processing System
Date       : June 2024

--------------------------------------------------------------------------------
SECTION 1: HONESTY DECLARATION
--------------------------------------------------------------------------------

AI TOOLS USED
-------------
Claude (Anthropic) — used as a coding assistant throughout this assignment.

Specifically, Claude helped with:
  - Generating the initial project scaffold and Maven multi-module structure
  - Drafting Java source files (StateMachine, EventProcessor, ReportGenerator,
    Parser, Validator, Enricher, Exporter and all model classes)
  - Generating sample data (order-events.csv, requests.jsonl) via Python scripts
  - Suggesting the ServicesResourceTransformer fix for Apache POI + shade plugin
  - Drafting README documentation structure

What I verified and ran locally:
  - Built the project with `mvn clean package` and confirmed it compiles clean
  - Ran both JARs against the sample data and verified all output files
  - Reviewed every generated class for correctness and logic accuracy
  - Confirmed test results with `mvn test`
  - Fixed the Log4j2 StatusLogger warning by adding log4j-core runtime dependency

Note: All AI-generated code was reviewed and understood before submission.

REFERENCE DOCUMENTATION CONSULTED
-----------------------------------
  1. Apache POI official documentation (poi.apache.org)
     - XSSFWorkbook API, CellStyle, FillPatternType
     - ServicesResourceTransformer requirement with shade plugin

  2. OpenCSV documentation and JavaDoc (opencsv.sourceforge.net)
     - CSVReaderBuilder and withSkipLines(1) configuration
     - Exception hierarchy: CsvValidationException

  3. Jackson databind documentation (github.com/FasterXML/jackson-databind)
     - @JsonProperty, @JsonIgnoreProperties(ignoreUnknown = true)
     - PropertyNamingStrategies class location in 2.12+

  4. Java 17 documentation (docs.oracle.com)
     - record syntax (ValidationResult)
     - java.time.Instant.parse() behavior and DateTimeFormatter

  5. Maven Shade Plugin docs (maven.apache.org)
     - ServicesResourceTransformer required for POI's SPI
     - <filters> configuration for signing-related META-INF exclusions

  6. Stack Overflow (referenced, not copy-pasted)
     - ResourceBundle uses ISO-8859-1 by default; resolved using
       InputStreamReader with StandardCharsets.UTF_8 instead

--------------------------------------------------------------------------------
SECTION 2: RESEARCH LOG — TASK 1
--------------------------------------------------------------------------------

Problem: "State machine driven by workflow-definition.json"

Approach considered:
  a) Linear scan over transitions list for every event → O(n) per lookup
  b) Nested HashMap: from-state → event → to-state → O(1) per lookup (chosen)

Choice b was selected because event streams can be large; O(1) lookup avoids
performance degradation as the transition table grows.

Problem: "Initial state = RECEIVED on first seen event"

Discovered: This means the CSV does NOT need an explicit "RECEIVED" row.
When order_id first appears, we create OrderState with currentState = "RECEIVED"
and apply the first event as a normal transition from that state.

Problem: "Duration calculation for in-progress vs terminal orders"

Solution: getDurationMinutes() uses terminalTime if set, else lastEventTime.
This correctly handles both cases without needing separate code paths.

Problem: "Anomaly detection for >20 events"

Approach: Track totalEventCount per order separately from appliedEventCount
(which only counts valid transitions). This allows detection of >20 events
even when most are illegal/rejected.

--------------------------------------------------------------------------------
SECTION 3: RESEARCH LOG — TASK 2
--------------------------------------------------------------------------------

Problem: "Parse JSONL with snake_case JSON keys into camelCase Java fields"

Options considered:
  a) @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class) on class
  b) @JsonProperty on each field individually (chosen)

Choice b was selected for clarity — each mapping is explicit and immediately
visible when reading the class. SnakeCaseStrategy is implicit and can be
surprising when action/payload don't need transformation.

Problem: "80-character word-wrap, don't break tokens"

Algorithm selected: Greedy word-wrap splitting on spaces.
- Tokens (request_id, customer_id, action name) are never broken because we
  only split on whitespace, never in the middle of a word.
- Lines that cannot fit even as a single word (unlikely with these payloads)
  are emitted as-is rather than being silently truncated.

Problem: "Hindi translations with Unicode characters"

Issue discovered: ResourceBundle.getBundle() reads .properties as ISO-8859-1
by default (a known Java historical artifact). Devanagari characters in the
.properties file would be corrupted at runtime.

Solution: Load the properties file via InputStream + InputStreamReader with
StandardCharsets.UTF_8. This bypasses ResourceBundle entirely and correctly
handles all Unicode characters.

Problem: "CANCEL_ORDER must contain order_id= in payload"

Design choice: Validation is stateless and pure — the Validator class has no
fields, no state, and is safe to call concurrently. The ValidationResult record
is immutable. This makes the validator easy to test in isolation and re-usable
in future streaming contexts.

--------------------------------------------------------------------------------
SECTION 4: WHAT I WOULD DO WITH MORE TIME
--------------------------------------------------------------------------------

1. Add integration tests that run the full main() with temp directories and
   verify every output file's content end-to-end.

2. Stream-process the CSV (line-by-line) rather than buffering into a list,
   to support files larger than available heap.

3. Add configurable anomaly thresholds (e.g. --max-events 20) via CLI.

4. Support additional output locales beyond Hindi — extend the properties
   file lookup to --locale argument.

5. Add a Checkstyle + SpotBugs Maven plugin run to catch style issues.

6. Support writing directly to S3 / GCS via pluggable OutputStreamFactory.

================================================================================
END OF RESEARCH LOG
================================================================================
