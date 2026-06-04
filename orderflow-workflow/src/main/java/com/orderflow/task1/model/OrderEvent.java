package com.orderflow.task1.model;

import java.time.Instant;

/**
 * One row from order-events.csv: order_id, timestamp, event_type, actor, note.
 * Only holds events that were successfully applied by the state machine.
 */
public class OrderEvent {
    private String orderId;
    private Instant timestamp;
    private String eventType;
    private String actor;
    private String note;

    public OrderEvent() {}

    public OrderEvent(String orderId, Instant timestamp, String eventType,
                      String actor, String note) {
        this.orderId = orderId;
        this.timestamp = timestamp;
        this.eventType = eventType;
        this.actor = actor;
        this.note = note;
    }

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }

    public Instant getTimestamp() { return timestamp; }
    public void setTimestamp(Instant timestamp) { this.timestamp = timestamp; }

    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }

    public String getActor() { return actor; }
    public void setActor(String actor) { this.actor = actor; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
