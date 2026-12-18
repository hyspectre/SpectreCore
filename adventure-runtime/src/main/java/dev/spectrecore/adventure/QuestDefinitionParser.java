package dev.spectrecore.adventure;

import dev.spectrecore.api.adventure.QuestDefinition;
import dev.spectrecore.api.adventure.QuestObjectiveDefinition;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Parses event-driven quest objective definitions from content packs. */
public final class QuestDefinitionParser {
    private static final NamespacedId QUEST_TYPE = NamespacedId.parse("spectre:quest");
    private static final Set<String> FIELDS =
            Set.of("id", "type", "schema-version", "objectives");

    public QuestDefinition parse(ContentDefinition definition) {
        if (!QUEST_TYPE.equals(definition.type())) {
            throw new ContentPackException("Not a quest definition: " + definition.id());
        }
        if (definition.schemaVersion() != 1) {
            throw new ContentPackException("Unsupported quest schema version: " + definition.schemaVersion());
        }
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(12);
        options.setCodePointLimit(200_000);
        Object parsed;
        try {
            parsed = new Yaml(new SafeConstructor(options)).load(definition.rawDocument());
        } catch (RuntimeException failure) {
            throw new ContentPackException("Invalid quest YAML: " + definition.id(), failure);
        }
        if (!(parsed instanceof Map<?, ?> fields)) {
            throw new ContentPackException("Quest definition must be a YAML mapping: " + definition.id());
        }
        validateFields(fields, FIELDS, "quest");
        Object objectivesValue = fields.get("objectives");
        if (!(objectivesValue instanceof List<?> entries) || entries.isEmpty() || entries.size() > 64) {
            throw new ContentPackException("Quest objectives must contain 1 to 64 entries: " + definition.id());
        }
        List<QuestObjectiveDefinition> objectives = new ArrayList<>();
        for (Object entryValue : entries) {
            if (!(entryValue instanceof Map<?, ?> entry)) {
                throw new ContentPackException("Quest objective must be a mapping: " + definition.id());
            }
            validateFields(entry, Set.of("id", "event", "target", "required"), "quest objective");
            objectives.add(new QuestObjectiveDefinition(
                    id(entry.get("id"), "objective id"),
                    id(entry.get("event"), "event"),
                    id(entry.get("target"), "target"),
                    integer(entry.get("required"))));
        }
        try {
            return new QuestDefinition(definition.id(), objectives);
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid quest definition: " + definition.id(), failure);
        }
    }

    private void validateFields(Map<?, ?> fields, Set<String> allowed, String type) {
        for (Object key : fields.keySet()) {
            if (!(key instanceof String field) || !allowed.contains(field)) {
                throw new ContentPackException("Unknown " + type + " field: " + key);
            }
        }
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

    private long integer(Object value) {
        if (!(value instanceof Number number)
                || number.longValue() < 1
                || number.longValue() > 1_000_000_000_000L
                || number.doubleValue() != number.longValue()) {
            throw new ContentPackException("Quest objective required amount must be a positive integer");
        }
        return number.longValue();
    }
}
