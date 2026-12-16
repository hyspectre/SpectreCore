package dev.spectrecore.api.production;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Optional;

public interface RecipeCatalog {
    RecipeCatalogSnapshot snapshot();

    default Optional<RecipeDefinition> find(NamespacedId recipeId) {
        return Optional.ofNullable(snapshot().recipes().get(recipeId));
    }
}
