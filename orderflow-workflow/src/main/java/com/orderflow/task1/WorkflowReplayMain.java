package com.orderflow.task1;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orderflow.task1.model.WorkflowDefinition;

import java.nio.file.*;
import java.util.*;

/**
 * Entry point for the {@code orderflow-workflow.jar} fat JAR.
 *
 * <pre>
 * Usage:
 *   java -jar orderflow-workflow.jar \
 *        --events    &lt;path/to/order-events.csv&gt; \
 *        --definition &lt;path/to/workflow-definition.json&gt; \
 *        --out-dir   &lt;output-directory&gt;
 * </pre>
 *
 * <p>All arguments are optional; defaults: events=order-events.csv,
 * definition=workflow-definition.json, out-dir=./out
 *
 * <p>Outputs written to out-dir:
 * <ul>
 *   <li>{@code workflow-audit.jsonl} — one JSON line per applied transition</li>
 *   <li>{@code invalid-events.log}  — rejected / illegal event details</li>
 *   <li>{@code workflow-report.xlsx}— multi-sheet summary report</li>
 *   <li>{@code highlights.md}       — top-5 orders narrative</li>
 * </ul>
 */
public class WorkflowReplayMain {

    public static void main(String[] args) throws Exception {
        Map<String, String> argMap = parseArgs(args);

        Path eventsPath     = Paths.get(argMap.getOrDefault("--events",     "order-events.csv"));
        Path definitionPath = Paths.get(argMap.getOrDefault("--definition", "workflow-definition.json"));
        Path outDir         = Paths.get(argMap.getOrDefault("--out-dir",    "./out"));

        printBanner();
        System.out.println("  events     : " + eventsPath.toAbsolutePath());
        System.out.println("  definition : " + definitionPath.toAbsolutePath());
        System.out.println("  output dir : " + outDir.toAbsolutePath());
        System.out.println();

        // ── Step 1: Load workflow definition ─────────────────────────────────
        if (!Files.exists(definitionPath)) {
            System.err.println("ERROR: workflow definition not found at " + definitionPath);
            System.exit(1);
        }
        ObjectMapper mapper = new ObjectMapper();
        WorkflowDefinition definition = mapper.readValue(definitionPath.toFile(), WorkflowDefinition.class);
        System.out.println("[1/4] Loaded workflow definition — "
            + definition.getStates().size() + " states, "
            + definition.getTransitions().size() + " transitions");

        // ── Step 2: Build state machine ───────────────────────────────────────
        StateMachine stateMachine = new StateMachine(definition);
        System.out.println("[2/4] State machine ready");

        // ── Step 3: Replay events ─────────────────────────────────────────────
        if (!Files.exists(eventsPath)) {
            System.err.println("ERROR: events CSV not found at " + eventsPath);
            System.exit(1);
        }
        EventProcessor processor = new EventProcessor(stateMachine);
        processor.processEvents(eventsPath);

        System.out.printf("[3/4] Event processing complete%n");
        System.out.printf("      Orders tracked  : %d%n", processor.getOrderStates().size());
        System.out.printf("      Audit entries   : %d%n", processor.getAuditEntries().size());
        System.out.printf("      Invalid events  : %d%n", processor.getInvalidEventLogs().size());
        System.out.printf("      Anomalies found : %d%n", processor.getAnomalies().size());

        // ── Step 4: Write all outputs ─────────────────────────────────────────
        processor.writeAuditAndLog(outDir);
        System.out.println("[4/4] Writing reports...");

        ReportGenerator reporter = new ReportGenerator();
        reporter.generate(processor.getOrderStates(), processor.getAnomalies(), outDir);

        System.out.println();
        System.out.println("Done! Output written to: " + outDir.toAbsolutePath());
        System.out.println("  - workflow-audit.jsonl");
        System.out.println("  - invalid-events.log");
        System.out.println("  - workflow-report.xlsx");
        System.out.println("  - highlights.md");
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i + 1 < args.length; i++) {
            if (args[i].startsWith("--")) {
                map.put(args[i], args[i + 1]);
                i++; // skip value
            }
        }
        return map;
    }

    private static void printBanner() {
        System.out.println("╔══════════════════════════════════════════╗");
        System.out.println("║    OrderFlow — Workflow Replay Engine    ║");
        System.out.println("╚══════════════════════════════════════════╝");
    }
}
