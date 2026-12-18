package dev.spectrecore.equipment;

import dev.spectrecore.api.attribute.AttributeModifier;
import dev.spectrecore.api.attribute.AttributeOperation;
import dev.spectrecore.api.equipment.ReforgeDefinition;
import dev.spectrecore.api.equipment.ReforgeStoneDefinition;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Parses reforge and reforge-stone definitions from content packs. */
public final class EquipmentDefinitionParser {
    private static final NamespacedId REFORGE_TYPE = NamespacedId.parse("spectre:reforge");
    private static final NamespacedId STONE_TYPE = NamespacedId.parse("spectre:reforge_stone");

    public ReforgeDefinition parseReforge(ContentDefinition definition) {
        Map<?, ?> fields = parseMap(definition, REFORGE_TYPE);
        validateFields(fields, Set.of("id", "type", "schema-version", "required-item-tags", "modifiers"));
        List<NamespacedId> tags = idList(fields.get("required-item-tags"), 32, "required-item-tags");
        List<AttributeModifier> modifiers = parseModifiers(fields.get("modifiers"));
        try {
            return new ReforgeDefinition(definition.id(), Set.copyOf(tags), modifiers);
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid reforge definition: " + definition.id(), failure);
        }
    }

    public ReforgeStoneDefinition parseStone(ContentDefinition definition) {
        Map<?, ?> fields = parseMap(definition, STONE_TYPE);
        validateFields(fields, Set.of("id", "type", "schema-version", "item", "reforge"));
        return new ReforgeStoneDefinition(
                id(fields.get("item"), "item"),
                id(fields.get("reforge"), "reforge"));
    }

    private Map<?, ?> parseMap(ContentDefinition definition, NamespacedId expectedType) {
        if (!expectedType.equals(definition.type())) {
            throw new ContentPackException("Unexpected equipment definition type: " + definition.type());
        }
        if (definition.schemaVersion() != 1) {
            throw new ContentPackException("Unsupported equipment schema version: " + definition.schemaVersion());
        }
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(12);
        options.setCodePointLimit(100_000);
        Object parsed;
        try {
            parsed = new Yaml(new SafeConstructor(options)).load(definition.rawDocument());
        } catch (RuntimeException failure) {
            throw new ContentPackException("Invalid equipment YAML: " + definition.id(), failure);
        }
        if (!(parsed instanceof Map<?, ?> fields)) {
            throw new ContentPackException("Equipment definition must be a YAML mapping: " + definition.id());
        }
        return fields;
    }

    private void validateFields(Map<?, ?> fields, Set<String> allowed) {
        for (Object key : fields.keySet()) {
            if (!(key instanceof String field) || !allowed.contains(field)) {
                throw new ContentPackException("Unknown equipment field: " + key);
            }
        }
    }

    private List<NamespacedId> idList(Object value, int maximum, String field) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> entries) || entries.size() > maximum) {
            throw new ContentPackException(field + " must be a list with at most " + maximum + " entries");
        }
        List<NamespacedId> result = new ArrayList<>();
        for (Object entry : entries) {
            result.add(id(entry, field));
        }
        if (new HashSet<>(result).size() != result.size()) {
            throw new ContentPackException(field + " contains duplicate IDs");
        }
        return result;
    }

    private List<AttributeModifier> parseModifiers(Object value) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> entries) || entries.size() > 64) {
            throw new ContentPackException("Reforge modifiers must contain at most 64 entries");
        }
        List<AttributeModifier> result = new ArrayList<>();
        for (Object entryValue : entries) {
            if (!(entryValue instanceof Map<?, ?> entry)) {
                throw new ContentPackException("Reforge modifier must be a mapping");
            }
            validateFields(entry, Set.of("id", "attribute", "operation", "amount", "priority"));
            AttributeOperation operation;
            try {
                Object rawOperation = entry.get("operation");
                if (!(rawOperation instanceof String text)) {
                    throw new IllegalArgumentException("operation must be a string");
                }
                operation = AttributeOperation.valueOf(text.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException failure) {
                throw new ContentPackException("Invalid reforge modifier operation", failure);
            }
            Object rawAmount = entry.get("amount");
            if (!(rawAmount instanceof Number number) || !Double.isFinite(number.doubleValue())) {
                throw new ContentPackException("Reforge modifier amount must be finite");
            }
            int priority = (int) integer(entry.get("priority"), 0, -1_000_000, 1_000_000);
            try {
                result.add(new AttributeModifier(
                        id(entry.get("id"), "modifier id"),
                        id(entry.get("attribute"), "attribute"),
                        operation,
                        number.doubleValue(),
                        priority));
            } catch (IllegalArgumentException failure) {
                throw new ContentPackException("Invalid reforge modifier", failure);
            }
        }
        return List.copyOf(result);
    }

    private long integer(Object value, long fallback, long minimum, long maximum) {
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof Number number)
                || number.longValue() < minimum
                || number.longValue() > maximum
                || number.doubleValue() != number.longValue()) {
            throw new ContentPackException("Invalid integer equipment setting");
        }
        return number.longValue();
    }

    private NamespacedId id(Object value, String field) {
        if (!(value instanceof String text)) {
            throw new ContentPackException(field + " must be a namespaced ID");
        }
        try {
            return NamespacedId.parse(text);
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid " + field + " ID: " + text, failure);
        }
    }
}
