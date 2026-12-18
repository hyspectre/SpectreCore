package dev.spectrecore.content.pack;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Validated, immutable metadata required to resolve a content pack. */
public record PackManifest(
        NamespacedId id,
        PackVersion version,
        PackVersion minimumEngineVersion,
        Map<NamespacedId, VersionRange> dependencies,
        Set<NamespacedId> requiredCapabilities,
        Set<NamespacedId> optionalCapabilities) {
    public PackManifest {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(minimumEngineVersion, "minimumEngineVersion");
        Objects.requireNonNull(dependencies, "dependencies");
        Objects.requireNonNull(requiredCapabilities, "requiredCapabilities");
        Objects.requireNonNull(optionalCapabilities, "optionalCapabilities");

        TreeMap<NamespacedId, VersionRange> dependencyCopy = new TreeMap<>();
        dependencies.forEach((dependencyId, range) -> {
            Objects.requireNonNull(dependencyId, "dependency id");
            Objects.requireNonNull(range, "dependency range");
            if (id.equals(dependencyId)) {
                throw new IllegalArgumentException("A pack cannot depend on itself");
            }
            dependencyCopy.put(dependencyId, range);
        });
        dependencies = Collections.unmodifiableMap(dependencyCopy);

        TreeSet<NamespacedId> requiredCopy = new TreeSet<>();
        for (NamespacedId capability : requiredCapabilities) {
            requiredCopy.add(Objects.requireNonNull(capability, "required capability"));
        }
        TreeSet<NamespacedId> optionalCopy = new TreeSet<>();
        for (NamespacedId capability : optionalCapabilities) {
            optionalCopy.add(Objects.requireNonNull(capability, "optional capability"));
        }
        TreeSet<NamespacedId> overlap = new TreeSet<>(requiredCopy);
        overlap.retainAll(optionalCopy);
        if (!overlap.isEmpty()) {
            throw new IllegalArgumentException("A capability cannot be both required and optional");
        }
        requiredCapabilities = Collections.unmodifiableSet(requiredCopy);
        optionalCapabilities = Collections.unmodifiableSet(optionalCopy);
    }
}
