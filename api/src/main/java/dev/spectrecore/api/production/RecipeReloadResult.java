package dev.spectrecore.api.production;

import java.util.List;
import java.util.Objects;

public record RecipeReloadResult(
        boolean successful, RecipeCatalogSnapshot snapshot, List<String> errors) {
    public RecipeReloadResult {
        Objects.requireNonNull(snapshot, "snapshot");
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (successful && !errors.isEmpty()) {
            throw new IllegalArgumentException("Successful recipe reload cannot contain errors");
        }
    }
}
