package dev.spectrecore.api.progression;

import java.util.Objects;

public record ProgressionResult(ProgressionStatus status, ProgressionSnapshot progression) {
    public ProgressionResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(progression, "progression");
    }
}
