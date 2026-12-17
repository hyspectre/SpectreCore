package dev.spectrecore.production;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemCatalogSnapshot;
import dev.spectrecore.api.production.CraftingPlan;
import dev.spectrecore.api.production.CraftingPlanStatus;
import dev.spectrecore.api.production.CraftingService;
import dev.spectrecore.api.production.InventorySnapshot;
import dev.spectrecore.api.production.RecipeCatalog;
import dev.spectrecore.api.production.RecipeCatalogSnapshot;
import dev.spectrecore.api.production.RecipeDefinition;
import dev.spectrecore.api.production.RecipeReloadResult;
import dev.spectrecore.content.ContentSnapshot;
import dev.spectrecore.content.pack.ContentPackException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

/** Content-backed recipe catalog and crafting-plan facade. */
public final class ProductionRuntimeService implements RecipeCatalog {
    private static final NamespacedId RECIPE_TYPE = NamespacedId.parse("spectre:recipe");

    private final RecipeDefinitionParser parser;
    private final CraftingService crafting;
    private final ItemCatalog items;
    private final AtomicReference<RecipeCatalogSnapshot> current =
            new AtomicReference<>(new RecipeCatalogSnapshot(0, Map.of()));

    public ProductionRuntimeService(
            RecipeDefinitionParser parser, CraftingService crafting, ItemCatalog items) {
        this.parser = Objects.requireNonNull(parser, "parser");
        this.crafting = Objects.requireNonNull(crafting, "crafting");
        this.items = Objects.requireNonNull(items, "items");
    }

    @Override
    public RecipeCatalogSnapshot snapshot() {
        return current.get();
    }

    public RecipeReloadResult reload(ContentSnapshot content) {
        Objects.requireNonNull(content, "content");
        RecipeCatalogSnapshot previous = current.get();
        if (content.generation() <= previous.generation()) {
            return new RecipeReloadResult(false, previous,
                    List.of("Recipe catalog cannot move backwards or reload the same generation"));
        }
        ItemCatalogSnapshot itemSnapshot = items.snapshot();
        if (itemSnapshot.generation() != content.generation()) {
            return new RecipeReloadResult(false, previous,
                    List.of("Recipe definitions require the matching item catalog generation"));
        }

        Map<NamespacedId, RecipeDefinition> recipes = new TreeMap<>();
        List<String> errors = new ArrayList<>();
        try {
            content.definitions().values().stream()
                    .filter(definition -> definition.type().equals(RECIPE_TYPE))
                    .forEach(document -> {
                        RecipeDefinition recipe = parser.parse(document);
                        recipe.ingredients().forEach(ingredient -> {
                            if (!itemSnapshot.definitions().containsKey(ingredient.itemId())) {
                                throw new ContentPackException("Recipe " + recipe.id()
                                        + " references unknown ingredient " + ingredient.itemId());
                            }
                        });
                        recipe.outputs().forEach(output -> {
                            if (!itemSnapshot.definitions().containsKey(output.itemId())) {
                                throw new ContentPackException("Recipe " + recipe.id()
                                        + " references unknown output " + output.itemId());
                            }
                        });
                        recipes.put(recipe.id(), recipe);
                    });
        } catch (RuntimeException failure) {
            errors.add(failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
        }
        if (!errors.isEmpty()) {
            return new RecipeReloadResult(false, previous, errors);
        }

        RecipeCatalogSnapshot candidate = new RecipeCatalogSnapshot(content.generation(), recipes);
        if (!current.compareAndSet(previous, candidate)) {
            return new RecipeReloadResult(false, current.get(),
                    List.of("Recipe catalog changed during reload; candidate was not installed"));
        }
        return new RecipeReloadResult(true, candidate, List.of());
    }

    public CraftingPlan plan(NamespacedId recipeId, InventorySnapshot inventory, int crafts) {
        RecipeCatalogSnapshot recipeSnapshot = current.get();
        ItemCatalogSnapshot itemSnapshot = items.snapshot();
        if (itemSnapshot.generation() != recipeSnapshot.generation()) {
            return new CraftingPlan(CraftingPlanStatus.INVALID_RECIPE, crafts,
                    java.util.Optional.empty(), "Item and recipe catalogs are on different generations.");
        }
        RecipeDefinition recipe = recipeSnapshot.recipes().get(recipeId);
        if (recipe == null) {
            return new CraftingPlan(CraftingPlanStatus.INVALID_RECIPE, crafts,
                    java.util.Optional.empty(), "Unknown recipe: " + recipeId);
        }
        // Keep the plan bound to the exact item generation validated above.
        ItemCatalog generationItems = () -> itemSnapshot;
        return crafting.plan(recipe, inventory, crafts, generationItems);
    }
}
