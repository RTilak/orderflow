package com.orderflow.task1.model;

/**
 * One entry in the workflow-definition.json transitions array.
 * E.g. { "from": "RECEIVED", "on": "VALIDATE_OK", "to": "VALIDATED" }
 */
public class Transition {
    private String from;
    private String on;
    private String to;

    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }

    public String getOn() { return on; }
    public void setOn(String on) { this.on = on; }

    public String getTo() { return to; }
    public void setTo(String to) { this.to = to; }

    @Override
    public String toString() {
        return from + " --[" + on + "]--> " + to;
    }
}
