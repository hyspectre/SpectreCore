package dev.spectrecore.production;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.production.IngredientRequirement;
import dev.spectrecore.api.production.RecipeCategory;
import dev.spectrecore.api.production.RecipeDefinition;
import dev.spectrecore.api.production.RecipeOutput;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Parses bounded, declarative production recipes from content-pack YAML. */
public final class RecipeDefinitionParser {
    private static final NamespacedId RECIPE_TYPE = NamespacedId.parse("spectre:recipe");
    private static final Set<String> FIELDS = Set.of(
            "id", "type", "schema-version", "category", "maximum-crafts", "ingredients", "outputs");

    public RecipeDefinition parse(ContentDefinition definition) {
        if (!RECIPE_TYPE.equals(definition.type())) {
            throw new ContentPackException("Not a recipe definition: " + definition.id());
        }
        if (definition.schemaVersion() != 1) {
            throw new ContentPackException("Unsupported recipe schema version: " + definition.schemaVersion());
        }
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(12);
        options.setCodePointLimit(250_000);

        Object parsed;
        try {
            parsed = new Yaml(new SafeConstructor(options)).load(definition.rawDocument());
        } catch (RuntimeException failure) {
            throw new ContentPackException("Invalid recipe YAML: " + definition.id(), failure);
        }
        if (!(parsed instanceof Map<?, ?> fields)) {
            throw new ContentPackException("Recipe definition must be a YAML mapping: " + definition.id());
        }
        for (Object key : fields.keySet()) {
            if (!(key instanceof String field) || !FIELDS.contains(field)) {
                throw new ContentPackException("Unknown recipe field: " + key);
            }
        }

        RecipeCategory category;
        try {
            Object value = fields.get("category");
            if (!(value instanceof String text)) {
                throw new ContentPackException("Recipe category must be a string");
            }
            category = RecipeCategory.valueOf(text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid recipe category: " + fields.get("category"), failure);
        }
        int maximumCrafts = (int) integer(fields.get("maximum-crafts"), 1, 1, 64);
        List<IngredientRequirement> ingredients = parseIngredients(fields.get("ingredients"), definition.id());
        List<RecipeOutput> outputs = parseOutputs(fields.get("outputs"), definition.id());
        try {
            return new RecipeDefinition(definition.id(), category, ingredients, outputs, maximumCrafts);
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid recipe definition: " + definition.id(), failure);
        }
    }

    private List<IngredientRequirement> parseIngredients(Object value, NamespacedId recipeId) {
        if (!(value instanceof List<?> entries) || entries.isEmpty() || entries.size() > 64) {
            throw new ContentPackException("Recipe ingredients must contain 1 to 64 entries: " + recipeId);
        }
        List<IngredientRequirement> result = new ArrayList<>();
        for (Object entryValue : entries) {
            if (!(entryValue instanceof Map<?, ?> entry)) {
                throw new ContentPackException("Recipe ingredient must be a mapping: " + recipeId);
            }
            validateFields(entry, Set.of("item", "amount", "consumed"), "ingredient");
            NamespacedId itemId = itemId(entry.get("item"), recipeId);
            int amount = (int) integer(entry.get("amount"), 1, 1, 10_000);
            Object consumedValue = entry.get("consumed");
            if (consumedValue != null && !(consumedValue instanceof Boolean)) {
                throw new ContentPackException("Ingredient consumed flag must be boolean: " + recipeId);
            }
            boolean consumed = consumedValue == null || (Boolean) consumedValue;
            result.add(new IngredientRequirement(itemId, amount, consumed));
        }
        return result;
    }

    private List<RecipeOutput> parseOutputs(Object value, NamespacedId recipeId) {
        if (!(value instanceof List<?> entries) || entries.isEmpty() || entries.size() > 32) {
            throw new ContentPackException("Recipe outputs must contain 1 to 32 entries: " + recipeId);
        }
        List<RecipeOutput> result = new ArrayList<>();
        for (Object entryValue : entries) {
            if (!(entryValue instanceof Map<?, ?> entry)) {
                throw new ContentPackException("Recipe output must be a mapping: " + recipeId);
            }
            validateFields(entry, Set.of("item", "amount"), "output");
            result.add(new RecipeOutput(
                    itemId(entry.get("item"), recipeId),
                    (int) integer(entry.get("amount"), 1, 1, 10_000)));
        }
        return result;
    }

    private void validateFields(Map<?, ?> fields, Set<String> allowed, String type) {
        for (Object key : fields.keySet()) {
            if (!(key instanceof String field) || !allowed.contains(field)) {
                throw new ContentPackException("Unknown recipe " + type + " field: " + key);
            }
        }
    }

    private NamespacedId itemId(Object value, NamespacedId recipeId) {
        if (!(value instanceof String text)) {
            throw new ContentPackException("Recipe item reference must be a string: " + recipeId);
        }
        try {
            return NamespacedId.parse(text);
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid recipe item ID: " + text, failure);
        }
    }

    private long integer(Object value, long fallback, long minimum, long maximum) {
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof Number number)
                || number.longValue() < minimum
                || number.longValue() > maximum
                || number.doubleValue() != number.longValue()) {
            throw new ContentPackException("Invalid integer recipe setting");
        }
        return number.longValue();
    }
}
