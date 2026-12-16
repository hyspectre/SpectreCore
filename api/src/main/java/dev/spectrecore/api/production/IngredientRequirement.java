package dev.spectrecore.api.production;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Objects;

public record IngredientRequirement(NamespacedId itemId, int amount, boolean consumed) {
    public IngredientRequirement {
        Objects.requireNonNull(itemId, "itemId");
        if (amount < 1 || amount > 10_000) {
            throw new IllegalArgumentException("Ingredient amount must be between 1 and 10000");
        }
    }
}
