package dev.spectrecore.item;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Converts a generic content document into the typed Item Core definition contract. */
public final class ItemDefinitionParser {
    private static final NamespacedId ITEM_TYPE = NamespacedId.parse("spectre:item");
    private static final Set<String> FIELDS = Set.of(
            "id", "type", "schema-version", "display-name",
            "base-material", "max-stack-size", "tags", "properties");

    public ItemDefinition parse(ContentDefinition definition) {
        if (!ITEM_TYPE.equals(definition.type())) {
            throw new ContentPackException("Not an item definition: " + definition.id());
        }
        if (definition.schemaVersion() != 1) {
            throw new ContentPackException("Unsupported item schema version: " + definition.schemaVersion());
        }

        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(16);
        options.setCodePointLimit(1_000_000);

        Object parsed;
        try {
            parsed = new Yaml(new SafeConstructor(options)).load(definition.rawDocument());
        } catch (RuntimeException failure) {
            throw new ContentPackException("Invalid item YAML: " + definition.id(), failure);
        }
        if (!(parsed instanceof Map<?, ?> fields)) {
            throw new ContentPackException("Item definition must be a YAML mapping: " + definition.id());
        }
        for (Object key : fields.keySet()) {
            if (!(key instanceof String field) || !FIELDS.contains(field)) {
                throw new ContentPackException("Unknown item field in " + definition.id() + ": " + key);
            }
        }

        String displayName = string(fields, "display-name", true);
        String material = string(fields, "base-material", false);
        int maxStack = integer(fields, "max-stack-size", 64);
        Set<NamespacedId> tags = ids(fields.get("tags"), "tags", definition.id());
        Map<String, String> properties = properties(fields.get("properties"), definition.id());

        try {
            return new ItemDefinition(
                    definition.id(),
                    displayName,
                    material == null ? Optional.empty() : Optional.of(NamespacedId.parse(material)),
                    maxStack,
                    tags,
                    properties);
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid item definition " + definition.id()
                    + ": " + failure.getMessage(), failure);
        }
    }

    private String string(Map<?, ?> fields, String key, boolean required) {
        Object value = fields.get(key);
        if (value == null && !required) {
            return null;
        }
        if (!(value instanceof String text) || text.isBlank()) {
            throw new ContentPackException("Item field '" + key + "' must be a non-blank string");
        }
        return text.strip();
    }

    private int integer(Map<?, ?> fields, String key, int fallback) {
        Object value = fields.get(key);
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof Number number)
                || number.longValue() < 1
                || number.longValue() > 99
                || number.doubleValue() != number.longValue()) {
            throw new ContentPackException("Item field '" + key + "' must be an integer from 1 to 99");
        }
        return number.intValue();
    }

    private Set<NamespacedId> ids(Object value, String field, NamespacedId definitionId) {
        if (value == null) {
            return Set.of();
        }
        if (!(value instanceof Iterable<?> entries)) {
            throw new ContentPackException("Item field '" + field + "' must be a list: " + definitionId);
        }
        TreeSet<NamespacedId> result = new TreeSet<>();
        for (Object entry : entries) {
            if (!(entry instanceof String text)) {
                throw new ContentPackException("Item tags must be strings: " + definitionId);
            }
            try {
                if (!result.add(NamespacedId.parse(text))) {
                    throw new ContentPackException("Duplicate item tag: " + text);
                }
            } catch (IllegalArgumentException failure) {
                throw new ContentPackException("Invalid item tag: " + text, failure);
            }
        }
        return result;
    }

    private Map<String, String> properties(Object value, NamespacedId definitionId) {
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> entries)) {
            throw new ContentPackException("Item properties must be a mapping: " + definitionId);
        }
        Map<String, String> result = new TreeMap<>();
        entries.forEach((key, property) -> {
            if (!(key instanceof String name) || !(property instanceof String text)) {
                throw new ContentPackException("Item property keys and values must be strings: " + definitionId);
            }
            if (result.putIfAbsent(name, text) != null) {
                throw new ContentPackException("Duplicate item property: " + name);
            }
        });
        return result;
    }
}
