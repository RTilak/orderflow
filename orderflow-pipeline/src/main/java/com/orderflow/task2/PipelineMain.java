package com.orderflow.task2;

import com.orderflow.task2.model.EnrichedRequest;

import java.nio.file.*;
import java.util.*;

/**
 * Entry point for the {@code orderflow-pipeline.jar} fat JAR.
 *
 * <pre>
 * Usage:
 *   java -jar orderflow-pipeline.jar \
 *        --input   &lt;path/to/requests.jsonl&gt; \
 *        --out-dir &lt;output-directory&gt;
 * </pre>
 *
 * <p>Defaults: input=requests.jsonl, out-dir=./out
 *
 * <p>Pipeline stages:
 * <ol>
 *   <li><b>Parse</b>   — deserialise each JSONL line; malformed lines → parse-errors.log</li>
 *   <li><b>Validate</b>— check required fields and business rules</li>
 *   <li><b>Enrich</b>  — stamp each request with VALIDATED or REJECTED + reason</li>
 *   <li><b>Export</b>  — write request-timeline.txt, pipeline-summary.xlsx, rejections.md</li>
 * </ol>
 */
public class PipelineMain {

    public static void main(String[] args) throws Exception {
        Map<String, String> argMap = parseArgs(args);

        Path inputPath = Paths.get(argMap.getOrDefault("--input",   "requests.jsonl"));
        Path outDir    = Paths.get(argMap.getOrDefault("--out-dir", "./out"));

        printBanner();
        System.out.println("  input   : " + inputPath.toAbsolutePath());
        System.out.println("  out-dir : " + outDir.toAbsolutePath());
        System.out.println();

        if (!Files.exists(inputPath)) {
            System.err.println("ERROR: input file not found at " + inputPath.toAbsolutePath());
            System.exit(1);
        }

        // ── Stage 1: Parse ────────────────────────────────────────────────────
        System.out.println("[1/4] Parsing JSONL...");
        Parser parser = new Parser();
        parser.parse(inputPath, outDir);

        // ── Stage 2 & 3: Validate + Enrich ───────────────────────────────────
        System.out.println("[2/4] Validating and enriching...");
        Enricher enricher = new Enricher();
        List<EnrichedRequest> enriched = enricher.enrich(parser.getParsedRequests());

        // ── Stage 4: Export ───────────────────────────────────────────────────
        System.out.println("[3/4] Exporting outputs...");
        Exporter exporter = new Exporter();
        exporter.export(enriched, outDir);

        // ── Summary ───────────────────────────────────────────────────────────
        long validated = enriched.stream().filter(EnrichedRequest::isValidated).count();
        long rejected  = enriched.stream().filter(EnrichedRequest::isRejected).count();

        System.out.println();
        System.out.println("[4/4] Pipeline complete!");
        System.out.printf("      Parse errors : %d%n", parser.getParseErrors().size());
        System.out.printf("      Validated    : %d%n", validated);
        System.out.printf("      Rejected     : %d%n", rejected);
        System.out.println();
        System.out.println("Output written to: " + outDir.toAbsolutePath());
        System.out.println("  - parse-errors.log");
        System.out.println("  - request-timeline.txt");
        System.out.println("  - pipeline-summary.xlsx");
        System.out.println("  - rejections.md");
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i + 1 < args.length; i++) {
            if (args[i].startsWith("--")) {
                map.put(args[i], args[i + 1]);
                i++;
            }
        }
        return map;
    }

    private static void printBanner() {
        System.out.println("╔══════════════════════════════════════════╗");
        System.out.println("║   OrderFlow — Request Pipeline Engine    ║");
        System.out.println("╚══════════════════════════════════════════╝");
    }
}
