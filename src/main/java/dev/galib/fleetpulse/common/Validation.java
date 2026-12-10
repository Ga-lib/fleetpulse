package dev.galib.fleetpulse.common;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.Map;
import java.util.TreeMap;

/** Runs Bean Validation and turns violations into one VALIDATION_FAILED problem listing every field. */
@ApplicationScoped
public class Validation {
    private final Validator validator;

    public Validation(Validator validator) {
        this.validator = validator;
    }

    public void check(Object body) {
        if (body == null) {
            throw new ApiException(400, "VALIDATION_FAILED", "A request body is required.");
        }
        Map<String, String> errors = new TreeMap<>();
        for (ConstraintViolation<Object> v : validator.validate(body)) {
            errors.putIfAbsent(v.getPropertyPath().toString(), v.getMessage());
        }
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
    }
}
