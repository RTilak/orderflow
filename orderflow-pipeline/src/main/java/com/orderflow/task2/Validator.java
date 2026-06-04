package com.orderflow.task2;

import com.orderflow.task2.model.Request;

import java.time.Instant;
import java.util.Set;

/**
 * Stage 2 of the pipeline — validates each {@link Request} against
 * field-presence and business rules.
 *
 * <p>Validation rules:
 * <ol>
 *   <li>{@code request_id} must be non-null and non-blank</li>
 *   <li>{@code customer_id} must be non-null and non-blank</li>
 *   <li>{@code created_at} must be a valid ISO-8601 instant</li>
 *   <li>{@code action} must belong to the allowed set:
 *       CREATE_ORDER, CANCEL_ORDER, UPDATE_ADDRESS</li>
 *   <li>For CANCEL_ORDER: {@code payload} must contain the substring {@code "order_id="}</li>
 * </ol>
 */
public class Validator {

    private static final Set<String> ALLOWED_ACTIONS =
        Set.of("CREATE_ORDER", "CANCEL_ORDER", "UPDATE_ADDRESS");

    /**
     * Immutable validation result.
     *
     * @param valid  true iff all rules pass
     * @param reason human-readable explanation when valid == false; null otherwise
     */
    public record ValidationResult(boolean valid, String reason) {
        /** Convenience factory for a passing result. */
        static ValidationResult ok()              { return new ValidationResult(true, null); }
        /** Convenience factory for a failing result. */
        static ValidationResult fail(String why)  { return new ValidationResult(false, why); }
    }

    /**
     * Validates {@code request} and returns a {@link ValidationResult}.
     * The method is pure and stateless — safe to call concurrently.
     */
    public ValidationResult validate(Request request) {

        // 1. request_id
        if (isBlank(request.getRequestId())) {
            return ValidationResult.fail("request_id is missing or blank");
        }

        // 2. customer_id
        if (isBlank(request.getCustomerId())) {
            return ValidationResult.fail("customer_id is missing or blank");
        }

        // 3. created_at — must parse as ISO-8601
        if (isBlank(request.getCreatedAt())) {
            return ValidationResult.fail("created_at is missing");
        }
        try {
            Instant.parse(request.getCreatedAt());
        } catch (Exception e) {
            return ValidationResult.fail(
                "created_at is not a valid ISO-8601 timestamp: '" + request.getCreatedAt() + "'");
        }

        // 4. action — must be in the allowed set
        if (isBlank(request.getAction())) {
            return ValidationResult.fail("action is missing or blank");
        }
        if (!ALLOWED_ACTIONS.contains(request.getAction())) {
            return ValidationResult.fail(
                "action '" + request.getAction() + "' is not in allowed set " + ALLOWED_ACTIONS);
        }

        // 5. CANCEL_ORDER requires order_id= in payload
        if ("CANCEL_ORDER".equals(request.getAction())) {
            String payload = request.getPayload();
            if (payload == null || !payload.contains("order_id=")) {
                return ValidationResult.fail(
                    "CANCEL_ORDER requires payload to contain 'order_id=<id>'; got: '"
                    + payload + "'");
            }
        }

        return ValidationResult.ok();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
