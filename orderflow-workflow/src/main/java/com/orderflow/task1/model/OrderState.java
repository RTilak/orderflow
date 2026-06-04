package com.orderflow.task1.model;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Tracks the current state and full event history of a single order.
 * Built up incrementally as the EventProcessor replays the CSV.
 */
public class OrderState {

    private String orderId;
    private String currentState;     // most recent valid state
    private Instant firstEventTime;  // timestamp of first CSV row for this order
    private Instant lastEventTime;   // timestamp of most recent CSV row
    private Instant terminalTime;    // set when a terminal state is reached

    /** Valid transitions that were successfully applied. */
    private final List<OrderEvent> appliedEvents = new ArrayList<>();

    /** Total CSV rows seen for this order (valid + invalid). */
    private int totalEventCount = 0;

    // -----------------------------------------------------------------------
    // Derived metrics
    // -----------------------------------------------------------------------

    /**
     * Duration from first event to terminal event (or last event if still in progress).
     * Returns 0 if timestamps are not yet set.
     */
    public long getDurationMinutes() {
        if (firstEventTime == null) return 0;
        Instant end = (terminalTime != null) ? terminalTime : lastEventTime;
        if (end == null) return 0;
        return Duration.between(firstEventTime, end).toMinutes();
    }

    /** True if the order has not yet reached a terminal state. */
    public boolean isInProgress() {
        return terminalTime == null;
    }

    /** Number of successfully applied state-machine transitions. */
    public int getAppliedEventCount() {
        return appliedEvents.size();
    }

    // -----------------------------------------------------------------------
    // Mutation helpers
    // -----------------------------------------------------------------------

    public void addAppliedEvent(OrderEvent event) {
        appliedEvents.add(event);
    }

    public void incrementTotalEventCount() {
        totalEventCount++;
    }

    // -----------------------------------------------------------------------
    // Getters / setters
    // -----------------------------------------------------------------------

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }

    public String getCurrentState() { return currentState; }
    public void setCurrentState(String currentState) { this.currentState = currentState; }

    public Instant getFirstEventTime() { return firstEventTime; }
    public void setFirstEventTime(Instant firstEventTime) { this.firstEventTime = firstEventTime; }

    public Instant getLastEventTime() { return lastEventTime; }
    public void setLastEventTime(Instant lastEventTime) { this.lastEventTime = lastEventTime; }

    public Instant getTerminalTime() { return terminalTime; }
    public void setTerminalTime(Instant terminalTime) { this.terminalTime = terminalTime; }

    public List<OrderEvent> getAppliedEvents() { return appliedEvents; }

    public int getTotalEventCount() { return totalEventCount; }
}
