package dev.spectrecore.api.activity;

import java.util.List;
import java.util.Objects;

public record ActivityReloadResult(
        boolean successful, ActivityCatalogSnapshot snapshot, List<String> errors) {
    public ActivityReloadResult {
        Objects.requireNonNull(snapshot, "snapshot");
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (successful && !errors.isEmpty()) {
            throw new IllegalArgumentException("Successful activity reload cannot contain errors");
        }
    }
}
