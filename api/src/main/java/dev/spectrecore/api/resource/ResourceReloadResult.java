package dev.spectrecore.api.resource;

import java.util.List;
import java.util.Objects;

public record ResourceReloadResult(
        boolean successful, ResourceCatalogSnapshot snapshot, List<String> errors) {
    public ResourceReloadResult {
        Objects.requireNonNull(snapshot, "snapshot");
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (successful && !errors.isEmpty()) {
            throw new IllegalArgumentException("Successful resource reload cannot contain errors");
        }
    }
}
