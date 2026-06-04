package com.orderflow.task1;

import com.orderflow.task1.model.Transition;
import com.orderflow.task1.model.WorkflowDefinition;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable state machine built from a {@link WorkflowDefinition}.
 *
 * <p>Responsibilities:
 * <ul>
 *   <li>Index transitions as {@code from-state → event → to-state} for O(1) lookup.</li>
 *   <li>Identify terminal states (COMPLETED, FAILED, CANCELLED) — no outgoing edges allowed.</li>
 * </ul>
 */
public class StateMachine {

    /** from-state → (event → to-state) */
    private final Map<String, Map<String, String>> transitionTable = new HashMap<>();

    private static final Set<String> TERMINAL_STATES = Set.of("COMPLETED", "FAILED", "CANCELLED");

    public StateMachine(WorkflowDefinition definition) {
        for (Transition t : definition.getTransitions()) {
            transitionTable
                .computeIfAbsent(t.getFrom(), k -> new HashMap<>())
                .put(t.getOn(), t.getTo());
        }
    }

    /**
     * Returns the target state for {@code (currentState, eventType)}, or empty
     * if no such transition exists.
     */
    public Optional<String> getNextState(String currentState, String eventType) {
        Map<String, String> edges = transitionTable.get(currentState);
        if (edges == null) return Optional.empty();
        return Optional.ofNullable(edges.get(eventType));
    }

    /** Returns true if {@code state} is a terminal state (no outgoing transitions). */
    public boolean isTerminal(String state) {
        return TERMINAL_STATES.contains(state);
    }

    /** Returns the full set of terminal state names. */
    public Set<String> getTerminalStates() {
        return TERMINAL_STATES;
    }
}
