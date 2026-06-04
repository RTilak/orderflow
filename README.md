# OrderFlow — Batch Processing System

> Senior Platform Developer Take-Home Assignment  
> Submitted: June 2024

---

## Table of Contents

1. [Project Overview](#1-project-overview)
2. [Architecture](#2-architecture)
3. [Prerequisites](#3-prerequisites)
4. [Project Structure](#4-project-structure)
5. [Build Instructions](#5-build-instructions)
6. [Task 1 — Workflow Replay Engine](#6-task-1--workflow-replay-engine)
7. [Task 2 — Request Pipeline Engine](#7-task-2--request-pipeline-engine)
8. [Sample Data](#8-sample-data)
9. [Output Files Reference](#9-output-files-reference)
10. [Design Decisions](#10-design-decisions)
11. [Running Tests](#11-running-tests)
12. [Troubleshooting](#12-troubleshooting)

---

## 1. Project Overview

OrderFlow is a Java 17 batch-processing system with two independent engines:

| Engine | JAR | Description |
|--------|-----|-------------|
| **Workflow Replay** | `orderflow-workflow.jar` | Reads an order-event CSV, replays transitions through a configurable state machine, and produces Excel reports + audit logs |
| **Request Pipeline** | `orderflow-pipeline.jar` | Reads a JSONL request feed, validates and enriches each request, and exports a formatted timeline with Hindi translations |

---

## 2. Architecture

```
orderflow-parent (Maven multi-module)
├── orderflow-workflow          Task 1 — state machine replay
│   ├── StateMachine            O(1) transition lookup via HashMap
│   ├── EventProcessor          CSV reader → state tracking → audit/invalid logs
│   ├── ReportGenerator         Apache POI → workflow-report.xlsx + highlights.md
│   └── WorkflowReplayMain      CLI entry point
└── orderflow-pipeline          Task 2 — JSONL pipeline
    ├── Parser                  JSONL deserialiser (Jackson), captures parse errors
    ├── Validator               Business-rule checks (stateless, pure)
    ├── Enricher                Stamps VALIDATED / REJECTED + reason
    ├── Exporter                80-char word-wrap, Hindi i18n, POI Excel
    └── PipelineMain            CLI entry point
```

### State Machine (Task 1)

```
          VALIDATE_OK          START_PROCESS        COMPLETE
RECEIVED ──────────► VALIDATED ──────────► PROCESSING ──────────► COMPLETED
    │                   │                      │
    │ VALIDATE_FAIL      │ CANCEL               │ FAIL
    ▼                   ▼                      ▼
  FAILED            CANCELLED               FAILED
    │
    │ CANCEL (from RECEIVED)
    ▼
  CANCELLED
```

Terminal states — `COMPLETED`, `FAILED`, `CANCELLED` — accept no further transitions.

---

## 3. Prerequisites

| Requirement | Version |
|-------------|---------|
| Java JDK | 17 or later |
| Apache Maven | 3.8 or later |
| Internet access | First build downloads ~30 MB of dependencies |

Verify your setup:
```bash
java  -version   # must say 17+
mvn   -version   # must say 3.8+
```

---

## 4. Project Structure

```
orderflow/
├── pom.xml                              ← parent POM (multi-module)
├── workflow-definition.json             ← state machine config (Task 1)
├── README.md                            ← this file
├── README.txt                           ← research log + honesty declaration
│
├── sample-data/
│   ├── order-events.csv                 ← 102 event rows, 30 orders (Task 1)
│   └── requests.jsonl                   ← 54 request lines (Task 2)
│
├── orderflow-workflow/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/orderflow/task1/
│       │   ├── model/                   (WorkflowDefinition, Transition,
│       │   │                             OrderEvent, OrderState, AuditEntry)
│       │   ├── StateMachine.java
│       │   ├── EventProcessor.java
│       │   ├── ReportGenerator.java
│       │   └── WorkflowReplayMain.java
│       └── test/java/com/orderflow/task1/
│           └── WorkflowTest.java        ← 8 JUnit 5 tests
│
└── orderflow-pipeline/
    ├── pom.xml
    └── src/
        ├── main/
        │   ├── java/com/orderflow/task2/
        │   │   ├── model/               (Request, EnrichedRequest)
        │   │   ├── Parser.java
        │   │   ├── Validator.java
        │   │   ├── Enricher.java
        │   │   ├── Exporter.java
        │   │   └── PipelineMain.java
        │   └── resources/i18n/
        │       └── messages_hi.properties   ← Hindi translations (UTF-8)
        └── test/java/com/orderflow/task2/
            └── PipelineTest.java        ← 11 JUnit 5 tests
```

---

## 5. Build Instructions

### Build everything (from the project root)

```bash
cd orderflow
mvn clean package -DskipTests
```

Both fat JARs are produced:
```
orderflow-workflow/target/orderflow-workflow.jar
orderflow-pipeline/target/orderflow-pipeline.jar
```

### Build with tests

```bash
mvn clean package
```

### Build a single module

```bash
mvn clean package -pl orderflow-workflow -am
mvn clean package -pl orderflow-pipeline -am
```

---

## 6. Task 1 — Workflow Replay Engine

### Command

```bash
java -jar orderflow-workflow/target/orderflow-workflow.jar \
     --events     sample-data/order-events.csv \
     --definition workflow-definition.json \
     --out-dir    ./out/task1
```

### Arguments

| Argument | Default | Description |
|----------|---------|-------------|
| `--events` | `order-events.csv` | Path to the CSV event file |
| `--definition` | `workflow-definition.json` | Path to the workflow definition JSON |
| `--out-dir` | `./out` | Directory for all output files |

### CSV Format (`order-events.csv`)

```
order_id,timestamp,event_type,actor,note
ORD-001,2024-06-01T08:00:00Z,VALIDATE_OK,system,Auto-validated by rule engine
ORD-001,2024-06-01T08:05:00Z,START_PROCESS,proc-1,Processing initiated
ORD-001,2024-06-01T08:15:00Z,COMPLETE,proc-1,Order fulfilled successfully
```

- **`order_id`** — unique order identifier
- **`timestamp`** — ISO-8601 UTC instant
- **`event_type`** — must match a transition `on` value in the definition
- **`actor`** — system or human actor triggering the event
- **`note`** — free-text description

### Workflow Definition Format (`workflow-definition.json`)

```json
{
  "states": ["RECEIVED", "VALIDATED", "PROCESSING", "COMPLETED", "FAILED", "CANCELLED"],
  "transitions": [
    { "from": "RECEIVED",   "on": "VALIDATE_OK",  "to": "VALIDATED" },
    { "from": "VALIDATED",  "on": "START_PROCESS", "to": "PROCESSING" },
    { "from": "PROCESSING", "on": "COMPLETE",      "to": "COMPLETED" }
  ]
}
```

Every order begins in `RECEIVED` state automatically on first event seen.

### Outputs

| File | Description |
|------|-------------|
| `workflow-audit.jsonl` | One JSON object per valid transition (orderId, from, to, eventType, timestamp) |
| `invalid-events.log` | Rejected events: illegal transitions, post-terminal, bad timestamps |
| `workflow-report.xlsx` | Multi-sheet Excel: Summary, InProgress, COMPLETED, FAILED, CANCELLED, Anomalies |
| `highlights.md` | Top-5 orders by duration with critical steps narrative |

### Sample Output — `workflow-audit.jsonl`

```json
{"orderId":"ORD-001","from":"RECEIVED","to":"VALIDATED","eventType":"VALIDATE_OK","timestamp":"2024-06-01T08:00:00Z"}
{"orderId":"ORD-001","from":"VALIDATED","to":"PROCESSING","eventType":"START_PROCESS","timestamp":"2024-06-01T08:05:00Z"}
{"orderId":"ORD-001","from":"PROCESSING","to":"COMPLETED","eventType":"COMPLETE","timestamp":"2024-06-01T08:15:00Z"}
```

### Anomaly Detection

The engine flags three anomaly types in the **Anomalies** sheet and `highlights.md`:

| Type | Trigger | Example |
|------|---------|---------|
| `HIGH_EVENT_COUNT` | Order has >20 total CSV rows | ORD-011 (22 rows) |
| `POST_TERMINAL_EVENTS` | Events received after terminal state | ORD-012 (3 post-COMPLETE events) |
| `REPEATED_ILLEGAL_TRANSITIONS` | ≥2 illegal transition attempts | ORD-011 (11 illegal events) |

---

## 7. Task 2 — Request Pipeline Engine

### Command

```bash
java -jar orderflow-pipeline/target/orderflow-pipeline.jar \
     --input   sample-data/requests.jsonl \
     --out-dir ./out/task2
```

### Arguments

| Argument | Default | Description |
|----------|---------|-------------|
| `--input` | `requests.jsonl` | Path to the JSONL request file |
| `--out-dir` | `./out` | Directory for all output files |

### JSONL Format (`requests.jsonl`)

Each line is a self-contained JSON object:

```json
{"request_id": "REQ-001", "created_at": "2024-06-01T08:02:00Z", "customer_id": "C-1", "action": "CREATE_ORDER", "payload": "item_count=1 product_id=PROD-101"}
{"request_id": "REQ-031", "created_at": "2024-06-01T10:00:00Z", "customer_id": "C-11", "action": "CANCEL_ORDER", "payload": "order_id=ORD-011 reason=customer_request"}
{"request_id": "REQ-041", "created_at": "2024-06-01T12:02:00Z", "customer_id": "C-41", "action": "UPDATE_ADDRESS", "payload": "12 MG Road Bengaluru 560001"}
```

### Validation Rules

| Rule | Detail |
|------|--------|
| `request_id` | Must be non-blank |
| `customer_id` | Must be non-blank |
| `created_at` | Must be a valid ISO-8601 instant |
| `action` | Must be one of: `CREATE_ORDER`, `CANCEL_ORDER`, `UPDATE_ADDRESS` |
| `CANCEL_ORDER` payload | Must contain the substring `order_id=` |

### Pipeline Stages

```
JSONL file
    │
    ▼
[Parser]   — line-by-line Jackson deserialise
    │         malformed lines → parse-errors.log
    ▼
[Enricher] — runs Validator on each Request
    │         stamps stage = VALIDATED | REJECTED
    │         + rejectionReason when REJECTED
    ▼
[Exporter] — VALIDATED only → request-timeline.txt
              ALL           → pipeline-summary.xlsx
              REJECTED only → rejections.md
```

### Outputs

| File | Description |
|------|-------------|
| `parse-errors.log` | Lines that failed JSON parsing |
| `request-timeline.txt` | Formatted blocks, ≤80 chars/line, English + Hindi |
| `pipeline-summary.xlsx` | Overview sheet + one detail sheet per action type |
| `rejections.md` | Top-3 rejections per action type with reason |

### Sample Output — `request-timeline.txt`

```
1
REQ-001 | 2024-06-01T08:02:00Z
2024-06-01T08:02:00Z --> 2024-06-01T08:02:05Z
CREATE_ORDER for customer C-1: order payload received and queued for
fulfilment.
ग्राहक C-1 के लिए नया ऑर्डर बनाने का अनुरोध प्राप्त हुआ। प्रसंस्करण शुरू किया गया।

2
REQ-002 | 2024-06-01T08:04:00Z
...
```

### Hindi i18n

Translations are loaded from `i18n/messages_hi.properties` (UTF-8, bundled inside the JAR). To add a language:
1. Create `messages_<locale>.properties` in the same package
2. Update `Exporter.loadHindiProps()` to select the file by locale

---

## 8. Sample Data

### `order-events.csv` (102 rows, 30 orders)

Covers all scenarios required by the spec:

| Scenario | Orders | Rows |
|----------|--------|------|
| Normal happy-path (COMPLETED) | ORD-001,002,006,013,017,018,021,024,026,027,030 | ~33 |
| Failure (FAILED) | ORD-003,009,015,022,028 | ~15 |
| Cancelled | ORD-004,005,014,019,023,029 | ~11 |
| In-progress | ORD-007,008,016,025 | ~6 |
| Anomaly: >20 events | ORD-011 | 22 |
| Anomaly: post-terminal | ORD-010,012,015 | ~8 |
| Anomaly: illegal transitions | ORD-011,020 | ~7 |

**Top 5 expected by duration** (appear in Summary sheet):

| Rank | Order | Duration |
|------|-------|----------|
| 1 | ORD-017 | 1440 min (24hr) |
| 2 | ORD-030 | 1080 min (18hr) |
| 3 | ORD-018 | 720 min (12hr) |
| 4 | ORD-013 | 480 min (8hr) |
| 5 | ORD-024 | 360 min (6hr) |

### `requests.jsonl` (54 lines)

| Type | Count |
|------|-------|
| Valid `CREATE_ORDER` | 30 |
| Valid `CANCEL_ORDER` | 10 |
| Valid `UPDATE_ADDRESS` | 8 |
| Invalid `CREATE_ORDER` (missing fields) | 2 |
| Invalid `CANCEL_ORDER` (missing `order_id=`) | 1 |
| Invalid `CANCEL_ORDER` (bad timestamp) | 1 |
| Invalid action (`SHIP_ORDER`) | 1 |
| Malformed JSON | 1 |

---

## 9. Output Files Reference

### Task 1 Outputs

```
out/task1/
├── workflow-audit.jsonl     — every applied transition
├── invalid-events.log       — rejected + illegal events
├── workflow-report.xlsx     — 6-sheet Excel report
│   ├── Summary              (top 5 by duration)
│   ├── InProgress           (not yet terminal)
│   ├── COMPLETED
│   ├── FAILED
│   ├── CANCELLED
│   └── Anomalies            (top 5 anomalies)
└── highlights.md            — narrative for top-5 orders
```

### Task 2 Outputs

```
out/task2/
├── parse-errors.log         — lines that failed JSON parsing
├── request-timeline.txt     — formatted blocks (80-char wrap, Hindi)
├── pipeline-summary.xlsx    — Overview + per-action detail sheets
└── rejections.md            — top-3 rejections per action type
```

---

## 10. Design Decisions

### Why `HashMap<String, Map<String, String>>` for the state machine?
Constant-time O(1) transition lookup. For large event feeds (millions of rows), a nested-map avoids repeated linear scans over the transition list.

### Why opencsv instead of manual CSV parsing?
Handles quoted fields, embedded commas, and character encoding out-of-the-box. `CSVReaderBuilder.withSkipLines(1)` skips the header cleanly without manual `readNext()`.

### Why Apache POI's `XSSFWorkbook` (.xlsx) over `.xls`?
`.xlsx` is the Office Open XML format and the default for Excel 2007+. It has no 65,536-row limit and is broadly supported by Google Sheets and LibreOffice.

### Why `@JsonProperty` over `@JsonNaming`?
Explicit per-field mapping is more readable and immune to changes in Jackson's naming strategy defaults across versions.

### Why `Properties` + `InputStreamReader(UTF-8)` for Hindi?
Java's default `ResourceBundle.getBundle()` reads `.properties` files as ISO-8859-1, which corrupts multi-byte Unicode. Loading via `InputStreamReader` with an explicit `UTF_8` charset preserves Devanagari characters correctly.

### Why `record` for `ValidationResult`?
Java 17 records are concise, immutable value types — ideal for a result that is created once and only read. `record ValidationResult(boolean valid, String reason)` replaces ~20 lines of boilerplate.

### Why maven-shade-plugin over maven-assembly-plugin?
Shade handles service-loader file merging (`ServicesResourceTransformer`) required by Apache POI's `WorkbookProvider` SPI. Without this, the XLSX writer silently fails at runtime.

---

## 11. Running Tests

```bash
# All tests (both modules)
mvn test

# Task 1 tests only
mvn test -pl orderflow-workflow

# Task 2 tests only
mvn test -pl orderflow-pipeline

# Single test class
mvn test -pl orderflow-workflow -Dtest=WorkflowTest
mvn test -pl orderflow-pipeline -Dtest=PipelineTest
```

### Test Coverage Summary

**WorkflowTest** (8 tests):
- Valid transition resolution
- Full happy-path chain (RECEIVED → VALIDATED → PROCESSING → COMPLETED)
- Illegal transition returns empty Optional
- Unknown event type returns empty Optional
- All terminal states recognised
- Post-terminal event logged + state unchanged
- Duration calculated correctly (60 min)
- High-event-count anomaly detection (>20 events)

**PipelineTest** (11 tests):
- Parse error captured; valid line stored
- Blank lines silently ignored
- Line number set correctly on parsed request
- Missing `request_id` rejected
- Missing `customer_id` rejected
- Invalid `created_at` rejected
- Unknown action rejected
- `CANCEL_ORDER` without `order_id=` rejected
- `CANCEL_ORDER` with `order_id=` passes
- `UPDATE_ADDRESS` passes
- Wrapped lines never exceed 80 characters
- Empty/null text returns empty list
- End-to-end: Parser → Enricher stage counts correct

---

## 12. Troubleshooting

**`Error: Unable to access jarfile`**
Run `mvn clean package` first — JARs must be built before running.

**`ERROR: events CSV not found`**
Pass the correct `--events` path; paths are relative to the working directory where you run `java -jar`.

**Hindi characters appear as `?????` in the text file**
Open `request-timeline.txt` with a UTF-8-aware editor (VS Code, Notepad++ with UTF-8 encoding). The file is written in UTF-8.

**`java.lang.UnsupportedClassVersionError`**
Your JRE is older than 17. Run `java -version` and update to JDK 17+.

**`OutOfMemoryError` on very large CSVs**
Increase heap: `java -Xmx512m -jar orderflow-workflow.jar ...`

**POI `ClassNotFoundException` at runtime**
Rebuild with `mvn clean package`; the shade plugin must run to merge SPI descriptors.
