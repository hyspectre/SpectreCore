package dev.spectrecore.dungeon;

import dev.spectrecore.api.dungeon.DungeonDefinition;
import dev.spectrecore.api.dungeon.DungeonRegionDefinition;
import dev.spectrecore.api.dungeon.DungeonObjectiveDefinition;
import dev.spectrecore.api.dungeon.DungeonStageDefinition;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Parses bounded, event-driven dungeon stage definitions from content packs. */
public final class DungeonDefinitionParser {
    private static final NamespacedId DUNGEON_TYPE = NamespacedId.parse("spectre:dungeon");
    private static final Set<String> FIELDS = Set.of(
            "id", "type", "schema-version", "minimum-party-size",
            "maximum-party-size", "maximum-duration-seconds", "region", "stages");

    public DungeonDefinition parse(ContentDefinition definition) {
        if (!DUNGEON_TYPE.equals(definition.type())) {
            throw new ContentPackException("Not a dungeon definition: " + definition.id());
        }
        if (definition.schemaVersion() != 2) {
            throw new ContentPackException("Unsupported dungeon schema version (expected 2): " + definition.schemaVersion());
        }
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(16);
        options.setCodePointLimit(250_000);
        Object parsed;
        try {
            parsed = new Yaml(new SafeConstructor(options)).load(definition.rawDocument());
        } catch (RuntimeException failure) {
            throw new ContentPackException("Invalid dungeon YAML: " + definition.id(), failure);
        }
        if (!(parsed instanceof Map<?, ?> fields)) {
            throw new ContentPackException("Dungeon definition must be a YAML mapping: " + definition.id());
        }
        validateFields(fields, FIELDS, "dungeon");
        int minimumParty = (int) integer(fields.get("minimum-party-size"), 1, 1, 32);
        int maximumParty = (int) integer(fields.get("maximum-party-size"), 4, 1, 32);
        long durationSeconds = integer(fields.get("maximum-duration-seconds"), 3600, 1, 86_400);
        Object regionValue = fields.get("region");
        if (!(regionValue instanceof Map<?, ?> regionFields)) {
            throw new ContentPackException("Dungeon region must define a WorldGuard world and region ID: "
                    + definition.id());
        }
        validateFields(regionFields, Set.of("world", "id"), "dungeon region");
        DungeonRegionDefinition region;
        try {
            region = new DungeonRegionDefinition(
                    boundedText(regionFields.get("world"), "region world"),
                    boundedText(regionFields.get("id"), "WorldGuard region ID"));
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid WorldGuard dungeon region: " + definition.id(), failure);
        }
        Object stagesValue = fields.get("stages");
        if (!(stagesValue instanceof List<?> stageEntries)
                || stageEntries.isEmpty() || stageEntries.size() > 32) {
            throw new ContentPackException("Dungeon stages must contain 1 to 32 entries: " + definition.id());
        }

        List<DungeonStageDefinition> stages = new ArrayList<>();
        for (Object stageValue : stageEntries) {
            if (!(stageValue instanceof Map<?, ?> stage)) {
                throw new ContentPackException("Dungeon stage must be a mapping: " + definition.id());
            }
            validateFields(stage, Set.of("id", "objectives"), "dungeon stage");
            NamespacedId stageId = id(stage.get("id"), "stage id");
            Object objectivesValue = stage.get("objectives");
            if (!(objectivesValue instanceof List<?> objectiveEntries)
                    || objectiveEntries.isEmpty() || objectiveEntries.size() > 64) {
                throw new ContentPackException("Dungeon stage objectives must contain 1 to 64 entries");
            }
            List<DungeonObjectiveDefinition> objectives = new ArrayList<>();
            for (Object objectiveValue : objectiveEntries) {
                if (!(objectiveValue instanceof Map<?, ?> objective)) {
                    throw new ContentPackException("Dungeon objective must be a mapping");
                }
                validateFields(objective, Set.of("id", "event", "target", "required"), "dungeon objective");
                objectives.add(new DungeonObjectiveDefinition(
                        id(objective.get("id"), "objective id"),
                        id(objective.get("event"), "event"),
                        id(objective.get("target"), "target"),
                        integer(objective.get("required"), 0, 1, 1_000_000_000_000L)));
            }
            stages.add(new DungeonStageDefinition(stageId, objectives));
        }
        try {
            return new DungeonDefinition(
                    definition.id(), minimumParty, maximumParty,
                    Duration.ofSeconds(durationSeconds), stages, region);
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid dungeon definition: " + definition.id(), failure);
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

    private String boundedText(Object value, String field) {
        if (!(value instanceof String text) || text.isBlank() || text.length() > 128
                || !text.equals(text.trim())) {
            throw new ContentPackException("Invalid " + field + "; expected 1 to 128 non-blank characters");
        }
        return text;
    }

    private long integer(Object value, long fallback, long minimum, long maximum) {
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof Number number)
                || number.longValue() < minimum
                || number.longValue() > maximum
                || number.doubleValue() != number.longValue()) {
            throw new ContentPackException("Invalid dungeon integer setting");
        }
        return number.longValue();
    }
}
