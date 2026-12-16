package dev.spectrecore.resource;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.loot.LootEntry;
import dev.spectrecore.api.loot.LootTableDefinition;
import dev.spectrecore.api.resource.ResourceDefinition;
import dev.spectrecore.api.resource.ResourceKind;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Parses generic content documents into typed gathering-resource definitions. */
public final class ResourceDefinitionParser {
    private static final NamespacedId RESOURCE_TYPE = NamespacedId.parse("spectre:resource");
    private static final Set<String> FIELDS = Set.of(
            "id", "type", "schema-version", "kind", "cooldown-ms",
            "required-tool-tags", "loot-table", "targets");

    public ResourceDefinition parse(ContentDefinition definition) {
        if (!RESOURCE_TYPE.equals(definition.type())) {
            throw new ContentPackException("Not a resource definition: " + definition.id());
        }
        if (definition.schemaVersion() != 1) {
            throw new ContentPackException("Unsupported resource schema version: "
                    + definition.schemaVersion());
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
            throw new ContentPackException("Invalid resource YAML: " + definition.id(), failure);
        }
        if (!(parsed instanceof Map<?, ?> fields)) {
            throw new ContentPackException("Resource definition must be a mapping: " + definition.id());
        }
        for (Object key : fields.keySet()) {
            if (!(key instanceof String field) || !FIELDS.contains(field)) {
                throw new ContentPackException("Unknown resource field: " + key);
            }
        }

        ResourceKind kind;
        try {
            kind = ResourceKind.valueOf(requiredString(fields, "kind").toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid resource kind: " + fields.get("kind"), failure);
        }
        long cooldownMillis = integer(fields.get("cooldown-ms"), 0, 0, Duration.ofDays(30).toMillis());
        Set<NamespacedId> toolTags = parseTags(fields.get("required-tool-tags"));
        LootTableDefinition lootTable = parseLootTable(fields.get("loot-table"), definition.id());
        return new ResourceDefinition(
                definition.id(), kind, Duration.ofMillis(cooldownMillis), toolTags, lootTable,
                parseTags(fields.get("targets")));
    }

    private String requiredString(Map<?, ?> fields, String key) {
        Object value = fields.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new ContentPackException("Resource field '" + key + "' must be a non-blank string");
        }
        return text.strip();
    }

    private long integer(Object value, long fallback, long minimum, long maximum) {
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof Number number)
                || number.longValue() < minimum
                || number.longValue() > maximum
                || number.doubleValue() != number.longValue()) {
            throw new ContentPackException("Invalid integer resource setting");
        }
        return number.longValue();
    }

    private Set<NamespacedId> parseTags(Object value) {
        if (value == null) {
            return Set.of();
        }
        if (!(value instanceof List<?> entries)) {
            throw new ContentPackException("'required-tool-tags' must be a list");
        }
        TreeSet<NamespacedId> tags = new TreeSet<>();
        for (Object entry : entries) {
            if (!(entry instanceof String text)) {
                throw new ContentPackException("Required tool tags must be strings");
            }
            try {
                if (!tags.add(NamespacedId.parse(text))) {
                    throw new ContentPackException("Duplicate required tool tag: " + text);
                }
            } catch (IllegalArgumentException failure) {
                throw new ContentPackException("Invalid required tool tag: " + text, failure);
            }
        }
        return tags;
    }

    private LootTableDefinition parseLootTable(Object value, NamespacedId resourceId) {
        if (!(value instanceof Map<?, ?> table)) {
            throw new ContentPackException("Resource requires a loot-table mapping: " + resourceId);
        }
        Object idValue = table.get("id");
        if (!(idValue instanceof String tableId)) {
            throw new ContentPackException("Loot table requires an ID: " + resourceId);
        }
        int rolls = Math.toIntExact(integer(table.get("rolls"), 1, 1, 100));
        Object entriesValue = table.get("entries");
        if (!(entriesValue instanceof List<?> entries)) {
            throw new ContentPackException("Loot table entries must be a list: " + resourceId);
        }
        List<LootEntry> lootEntries = new ArrayList<>();
        for (Object entryValue : entries) {
            if (!(entryValue instanceof Map<?, ?> entry)) {
                throw new ContentPackException("Loot table entry must be a mapping: " + resourceId);
            }
            Object itemValue = entry.get("item");
            if (!(itemValue instanceof String itemId)) {
                throw new ContentPackException("Loot entry requires an item ID: " + resourceId);
            }
            NamespacedId item;
            try {
                item = NamespacedId.parse(itemId);
            } catch (IllegalArgumentException failure) {
                throw new ContentPackException("Invalid loot item ID: " + itemId, failure);
            }
            long weight = integer(entry.get("weight"), -1, 1, Long.MAX_VALUE);
            int minimum = Math.toIntExact(integer(entry.get("min"), 1, 1, 10_000));
            int maximum = Math.toIntExact(integer(entry.get("max"), minimum, minimum, 10_000));
            lootEntries.add(new LootEntry(item, weight, minimum, maximum));
        }
        try {
            return new LootTableDefinition(NamespacedId.parse(tableId), rolls, lootEntries);
        } catch (IllegalArgumentException | ArithmeticException failure) {
            throw new ContentPackException("Invalid resource loot table: " + resourceId, failure);
        }
    }
}
