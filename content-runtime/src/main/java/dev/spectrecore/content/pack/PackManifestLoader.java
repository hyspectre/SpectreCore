package dev.spectrecore.content.pack;

import dev.spectrecore.api.id.NamespacedId;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Secure YAML parser for content-pack manifest metadata. */
public final class PackManifestLoader {
    private static final Set<String> ALLOWED_FIELDS = Set.of(
            "id", "version", "minimum-engine-version", "dependencies",
            "required-capabilities", "optional-capabilities");

    public PackManifest load(InputStream input) {
        Objects.requireNonNull(input, "input");
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(32);
        options.setCodePointLimit(1_000_000);

        Object document;
        try {
            document = new Yaml(new SafeConstructor(options)).load(input);
        } catch (RuntimeException failure) {
            throw new ContentPackException("Invalid YAML in pack manifest", failure);
        }
        if (!(document instanceof Map<?, ?> raw)) {
            throw new ContentPackException("Pack manifest root must be a mapping");
        }

        Map<String, Object> fields = new LinkedHashMap<>();
        raw.forEach((key, value) -> {
            if (!(key instanceof String field)) {
                throw new ContentPackException("Manifest keys must be strings");
            }
            if (!ALLOWED_FIELDS.contains(field)) {
                throw new ContentPackException("Unknown manifest field: " + field);
            }
            fields.put(field, value);
        });

        try {
            NamespacedId id = NamespacedId.parse(requiredString(fields, "id"));
            PackVersion version = PackVersion.parse(requiredString(fields, "version"));
            PackVersion minimumEngine =
                    PackVersion.parse(requiredString(fields, "minimum-engine-version"));
            Map<NamespacedId, VersionRange> dependencies = parseDependencies(fields.get("dependencies"));
            Set<NamespacedId> requiredCapabilities =
                    parseIds(fields.get("required-capabilities"), "required-capabilities");
            Set<NamespacedId> optionalCapabilities =
                    parseIds(fields.get("optional-capabilities"), "optional-capabilities");
            return new PackManifest(id, version, minimumEngine,
                    dependencies, requiredCapabilities, optionalCapabilities);
        } catch (ContentPackException failure) {
            throw failure;
        } catch (IllegalArgumentException | NullPointerException failure) {
            throw new ContentPackException("Invalid pack manifest definition: "
                    + failure.getMessage(), failure);
        }
    }

    private String requiredString(Map<String, Object> fields, String key) {
        Object value = fields.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new ContentPackException("Manifest field '" + key + "' must be a non-blank string");
        }
        return text.trim();
    }

    private Map<NamespacedId, VersionRange> parseDependencies(Object value) {
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> raw)) {
            throw new ContentPackException("'dependencies' must be a mapping");
        }
        Map<NamespacedId, VersionRange> parsed = new TreeMap<>();
        raw.forEach((key, range) -> {
            if (!(key instanceof String id) || !(range instanceof String expression)) {
                throw new ContentPackException("Dependency entries must map pack IDs to version ranges");
            }
            try {
                NamespacedId dependencyId = NamespacedId.parse(id);
                if (parsed.putIfAbsent(dependencyId, VersionRange.parse(expression)) != null) {
                    throw new ContentPackException("Duplicate dependency: " + id);
                }
            } catch (IllegalArgumentException failure) {
                throw new ContentPackException("Invalid dependency '" + id + "': "
                        + failure.getMessage(), failure);
            }
        });
        return parsed;
    }

    private Set<NamespacedId> parseIds(Object value, String field) {
        if (value == null) {
            return Set.of();
        }
        if (!(value instanceof List<?> raw)) {
            throw new ContentPackException("'" + field + "' must be a list");
        }
        TreeSet<NamespacedId> parsed = new TreeSet<>();
        List<String> duplicates = new ArrayList<>();
        for (Object entry : raw) {
            if (!(entry instanceof String text)) {
                throw new ContentPackException("Entries in '" + field + "' must be strings");
            }
            NamespacedId id;
            try {
                id = NamespacedId.parse(text);
            } catch (IllegalArgumentException failure) {
                throw new ContentPackException("Invalid ID in '" + field + "': " + text, failure);
            }
            if (!parsed.add(id)) {
                duplicates.add(text);
            }
        }
        if (!duplicates.isEmpty()) {
            throw new ContentPackException("Duplicate IDs in '" + field + "': " + duplicates);
        }
        return parsed;
    }
}
