package com.orderflow.task2.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Represents one line from {@code requests.jsonl}.
 *
 * <p>JSON keys use snake_case ({@code request_id}, {@code created_at}, {@code customer_id});
 * we map them to camelCase fields with {@link JsonProperty}.
 * Unknown fields in the JSON are silently ignored.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class Request {

    @JsonProperty("request_id")
    private String requestId;

    @JsonProperty("created_at")
    private String createdAt;

    @JsonProperty("customer_id")
    private String customerId;

    @JsonProperty("action")
    private String action;

    @JsonProperty("payload")
    private String payload;

    /** 1-based line number in the JSONL file — not from JSON, set by the Parser. */
    @JsonIgnore
    private int lineNumber;

    // -----------------------------------------------------------------------
    // Getters / setters
    // -----------------------------------------------------------------------

    public String getRequestId()  { return requestId; }
    public void   setRequestId(String v) { this.requestId = v; }

    public String getCreatedAt()  { return createdAt; }
    public void   setCreatedAt(String v)  { this.createdAt = v; }

    public String getCustomerId() { return customerId; }
    public void   setCustomerId(String v) { this.customerId = v; }

    public String getAction()     { return action; }
    public void   setAction(String v)     { this.action = v; }

    public String getPayload()    { return payload; }
    public void   setPayload(String v)    { this.payload = v; }

    public int  getLineNumber()   { return lineNumber; }
    public void setLineNumber(int n) { this.lineNumber = n; }

    @Override
    public String toString() {
        return "Request{id=" + requestId + ", action=" + action
             + ", customerId=" + customerId + ", line=" + lineNumber + "}";
    }
}
