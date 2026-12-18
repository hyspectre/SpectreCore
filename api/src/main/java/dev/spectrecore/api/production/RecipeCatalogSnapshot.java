package dev.spectrecore.api.production;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record RecipeCatalogSnapshot(long generation, Map<NamespacedId, RecipeDefinition> recipes) {
    public RecipeCatalogSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(recipes, "recipes");
        TreeMap<NamespacedId, RecipeDefinition> copy = new TreeMap<>();
        recipes.forEach((id, recipe) -> {
            Objects.requireNonNull(id, "recipe id");
            Objects.requireNonNull(recipe, "recipe");
            if (!id.equals(recipe.id())) {
                throw new IllegalArgumentException("Recipe catalog key does not match recipe ID");
            }
            copy.put(id, recipe);
        });
        recipes = Collections.unmodifiableMap(copy);
    }
}
