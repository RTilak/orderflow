package com.orderflow.task2;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orderflow.task2.model.Request;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Stage 1 of the pipeline — parses {@code requests.jsonl} line by line.
 *
 * <p>Each non-empty line is decoded as a {@link Request}. Malformed JSON lines
 * are recorded in {@code parse-errors.log} and skipped; they do not halt the run.
 */
public class Parser {

    private final ObjectMapper mapper = new ObjectMapper();
    private final List<Request> parsedRequests = new ArrayList<>();
    private final List<String>  parseErrors    = new ArrayList<>();

    /**
     * Reads {@code jsonlPath}, populates {@link #parsedRequests} and
     * {@link #parseErrors}, and writes {@code parse-errors.log} to {@code outDir}.
     */
    public void parse(Path jsonlPath, Path outDir) throws IOException {
        Files.createDirectories(outDir);

        List<String> lines = Files.readAllLines(jsonlPath, StandardCharsets.UTF_8);
        for (int i = 0; i < lines.size(); i++) {
            int lineNumber = i + 1;
            String line = lines.get(i).trim();
            if (line.isEmpty()) continue;   // blank lines are ignored silently

            try {
                Request req = mapper.readValue(line, Request.class);
                req.setLineNumber(lineNumber);
                parsedRequests.add(req);
            } catch (Exception e) {
                String msg = "Line " + lineNumber + ": JSON parse error — " + e.getMessage();
                parseErrors.add(msg);
                System.err.println("[PARSER] " + msg);
            }
        }

        // Write parse-errors.log
        Path errPath = outDir.resolve("parse-errors.log");
        try (PrintWriter pw = new PrintWriter(
                new OutputStreamWriter(new FileOutputStream(errPath.toFile()), StandardCharsets.UTF_8))) {
            if (parseErrors.isEmpty()) {
                pw.println("# No parse errors.");
            } else {
                pw.println("# " + parseErrors.size() + " parse error(s):");
                parseErrors.forEach(pw::println);
            }
        }

        System.out.printf("  [Parser] %d requests parsed, %d error(s)%n",
            parsedRequests.size(), parseErrors.size());
    }

    public List<Request> getParsedRequests() { return parsedRequests; }
    public List<String>  getParseErrors()    { return parseErrors;    }
}
