package dev.spectrecore.progression;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.progression.ProgressionTrackDefinition;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Parses cumulative level thresholds from generic content documents. */
public final class ProgressionDefinitionParser {
    private static final NamespacedId TRACK_TYPE =
            NamespacedId.parse("spectre:progression_track");
    private static final Set<String> FIELDS =
            Set.of("id", "type", "schema-version", "levels");

    public ProgressionTrackDefinition parse(ContentDefinition definition) {
        if (!TRACK_TYPE.equals(definition.type())) {
            throw new ContentPackException("Not a progression track: " + definition.id());
        }
        if (definition.schemaVersion() != 1) {
            throw new ContentPackException("Unsupported progression schema version: "
                    + definition.schemaVersion());
        }

        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(8);
        options.setCodePointLimit(100_000);

        Object parsed;
        try {
            parsed = new Yaml(new SafeConstructor(options)).load(definition.rawDocument());
        } catch (RuntimeException failure) {
            throw new ContentPackException("Invalid progression YAML: " + definition.id(), failure);
        }
        if (!(parsed instanceof Map<?, ?> fields)) {
            throw new ContentPackException("Progression track must be a YAML mapping: " + definition.id());
        }
        for (Object key : fields.keySet()) {
            if (!(key instanceof String field) || !FIELDS.contains(field)) {
                throw new ContentPackException("Unknown progression track field: " + key);
            }
        }
        Object levelsValue = fields.get("levels");
        if (!(levelsValue instanceof List<?> rawLevels)) {
            throw new ContentPackException("Progression track requires a levels list: " + definition.id());
        }
        List<Long> thresholds = new ArrayList<>(rawLevels.size());
        for (Object entry : rawLevels) {
            if (!(entry instanceof Number number)
                    || number.longValue() < 0
                    || number.doubleValue() != number.longValue()) {
                throw new ContentPackException("Progression thresholds must be non-negative integers: "
                        + definition.id());
            }
            thresholds.add(number.longValue());
        }
        try {
            return new ProgressionTrackDefinition(definition.id(), thresholds);
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid progression track " + definition.id(), failure);
        }
    }
}
