package dev.spectrecore.api.activity;

import java.util.Objects;
import java.util.Optional;

public record ActivityRunResult(
        ActivityOperationStatus status, Optional<ActivityRunSnapshot> run) {
    public ActivityRunResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(run, "run");
        if (status == ActivityOperationStatus.SUCCESS && run.isEmpty()) {
            throw new IllegalArgumentException("Successful activity operation requires a run snapshot");
        }
    }
}
