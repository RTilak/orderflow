package com.orderflow.task2.model;

/**
 * A {@link Request} enriched with pipeline stage metadata after validation.
 *
 * <p>{@code stage} is either {@code "VALIDATED"} or {@code "REJECTED"}.
 * When {@code stage = "REJECTED"}, {@code rejectionReason} explains why.
 */
public class EnrichedRequest extends Request {

    /** Pipeline stage: VALIDATED | REJECTED */
    private String stage;

    /** Human-readable rejection explanation. Null when stage = VALIDATED. */
    private String rejectionReason;

    public boolean isValidated() { return "VALIDATED".equals(stage); }
    public boolean isRejected()  { return "REJECTED".equals(stage); }

    public String getStage()           { return stage; }
    public void   setStage(String s)   { this.stage = s; }

    public String getRejectionReason()       { return rejectionReason; }
    public void   setRejectionReason(String r) { this.rejectionReason = r; }

    @Override
    public String toString() {
        return "EnrichedRequest{id=" + getRequestId()
             + ", stage=" + stage
             + (rejectionReason != null ? ", reason=" + rejectionReason : "")
             + "}";
    }
}
