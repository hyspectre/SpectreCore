package dev.spectrecore.api.production;

import dev.spectrecore.api.id.NamespacedId;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record RecipeDefinition(
        NamespacedId id,
        RecipeCategory category,
        List<IngredientRequirement> ingredients,
        List<RecipeOutput> outputs,
        int maximumCrafts) {
    public RecipeDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(ingredients, "ingredients");
        Objects.requireNonNull(outputs, "outputs");
        ingredients = List.copyOf(ingredients);
        outputs = List.copyOf(outputs);
        if (ingredients.isEmpty() || ingredients.size() > 64
                || outputs.isEmpty() || outputs.size() > 32) {
            throw new IllegalArgumentException("Recipe ingredient/output count is outside supported bounds");
        }
        if (maximumCrafts < 1 || maximumCrafts > 64) {
            throw new IllegalArgumentException("maximumCrafts must be between 1 and 64");
        }
        Set<NamespacedId> ingredientIds = new HashSet<>();
        for (IngredientRequirement ingredient : ingredients) {
            Objects.requireNonNull(ingredient, "ingredient");
            if (!ingredientIds.add(ingredient.itemId())) {
                throw new IllegalArgumentException("Duplicate recipe ingredient: " + ingredient.itemId());
            }
        }
        for (RecipeOutput output : outputs) {
            Objects.requireNonNull(output, "output");
        }
    }
}
