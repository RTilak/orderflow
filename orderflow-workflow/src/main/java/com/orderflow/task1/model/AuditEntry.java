package com.orderflow.task1.model;

/**
 * One record in out/workflow-audit.jsonl.
 * Written for every successfully applied state-machine transition.
 */
public class AuditEntry {
    private String orderId;
    private String from;
    private String to;
    private String eventType;
    private String timestamp;

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }

    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }

    public String getTo() { return to; }
    public void setTo(String to) { this.to = to; }

    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }

    public String getTimestamp() { return timestamp; }
    public void setTimestamp(String timestamp) { this.timestamp = timestamp; }
}
