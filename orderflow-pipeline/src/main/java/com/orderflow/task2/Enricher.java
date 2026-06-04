package com.orderflow.task2;

import com.orderflow.task2.model.EnrichedRequest;
import com.orderflow.task2.model.Request;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 3 of the pipeline — enriches each parsed {@link Request} with
 * a pipeline stage ({@code VALIDATED} or {@code REJECTED}) and, when rejected,
 * a human-readable {@code rejectionReason}.
 *
 * <p>Delegates all business-rule checks to {@link Validator}.
 */
public class Enricher {

    private final Validator validator = new Validator();

    /**
     * Enriches all requests in the given list. Every input request receives
     * a corresponding {@link EnrichedRequest} — nothing is dropped here;
     * filtering happens in the Exporter based on {@code stage}.
     *
     * @param requests parsed requests from {@link Parser}
     * @return list of enriched requests, same size and order as input
     */
    public List<EnrichedRequest> enrich(List<Request> requests) {
        List<EnrichedRequest> result = new ArrayList<>(requests.size());

        int validated = 0, rejected = 0;
        for (Request req : requests) {
            EnrichedRequest er = toEnriched(req);
            Validator.ValidationResult vr = validator.validate(req);

            if (vr.valid()) {
                er.setStage("VALIDATED");
                validated++;
            } else {
                er.setStage("REJECTED");
                er.setRejectionReason(vr.reason());
                rejected++;
            }
            result.add(er);
        }

        System.out.printf("  [Enricher] %d validated, %d rejected%n", validated, rejected);
        return result;
    }

    /** Copies all base fields from a {@link Request} into a new {@link EnrichedRequest}. */
    private EnrichedRequest toEnriched(Request req) {
        EnrichedRequest er = new EnrichedRequest();
        er.setRequestId(req.getRequestId());
        er.setCreatedAt(req.getCreatedAt());
        er.setCustomerId(req.getCustomerId());
        er.setAction(req.getAction());
        er.setPayload(req.getPayload());
        er.setLineNumber(req.getLineNumber());
        return er;
    }
}
