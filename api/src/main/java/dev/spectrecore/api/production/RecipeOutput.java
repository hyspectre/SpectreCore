package dev.spectrecore.api.production;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Objects;

public record RecipeOutput(NamespacedId itemId, int amount) {
    public RecipeOutput {
        Objects.requireNonNull(itemId, "itemId");
        if (amount < 1 || amount > 10_000) {
            throw new IllegalArgumentException("Recipe output amount must be between 1 and 10000");
        }
    }
}
