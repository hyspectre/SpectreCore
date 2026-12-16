package dev.spectrecore.api.progression;

import java.util.List;
import java.util.Objects;

public record ProgressionReloadResult(
        boolean successful, ProgressionCatalogSnapshot snapshot, List<String> errors) {
    public ProgressionReloadResult {
        Objects.requireNonNull(snapshot, "snapshot");
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (successful && !errors.isEmpty()) {
            throw new IllegalArgumentException("Successful progression reload cannot contain errors");
        }
    }
}
