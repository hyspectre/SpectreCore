package dev.spectrecore.activity;

import dev.spectrecore.api.activity.ActivityDefinition;
import dev.spectrecore.api.activity.ActivityScoringMode;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

public final class ActivityDefinitionParser {
    private static final NamespacedId ACTIVITY_TYPE = NamespacedId.parse("spectre:activity");
    private static final Set<String> FIELDS = Set.of(
            "id", "type", "schema-version", "minimum-participants",
            "maximum-participants", "maximum-duration-seconds", "scoring-mode");

    public ActivityDefinition parse(ContentDefinition definition) {
        if (!ACTIVITY_TYPE.equals(definition.type()) || definition.schemaVersion() != 1) {
            throw new ContentPackException("Unsupported activity definition: " + definition.id());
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
            throw new ContentPackException("Invalid activity YAML: " + definition.id(), failure);
        }
        if (!(parsed instanceof Map<?, ?> fields)) {
            throw new ContentPackException("Activity definition must be a mapping: " + definition.id());
        }
        fields.keySet().forEach(key -> {
            if (!(key instanceof String field) || !FIELDS.contains(field)) {
                throw new ContentPackException("Unknown activity field: " + key);
            }
        });
        int minimum = (int) integer(fields.get("minimum-participants"), 1, 1, 256);
        int maximum = (int) integer(fields.get("maximum-participants"), 16, 1, 256);
        long duration = integer(fields.get("maximum-duration-seconds"), 900, 1, 86_400);
        Object modeValue = fields.containsKey("scoring-mode") ? fields.get("scoring-mode") : "POINTS";
        if (!(modeValue instanceof String modeText)) {
            throw new ContentPackException("Activity scoring-mode must be a string");
        }
        try {
            return new ActivityDefinition(
                    definition.id(), minimum, maximum, Duration.ofSeconds(duration),
                    ActivityScoringMode.valueOf(modeText.toUpperCase(java.util.Locale.ROOT)));
        } catch (IllegalArgumentException failure) {
            throw new ContentPackException("Invalid activity definition: " + definition.id(), failure);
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
            throw new ContentPackException("Invalid activity integer setting");
        }
        return number.longValue();
    }
}
