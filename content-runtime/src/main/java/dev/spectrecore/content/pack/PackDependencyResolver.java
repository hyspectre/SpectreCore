package dev.spectrecore.content.pack;

import dev.spectrecore.api.id.NamespacedId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.TreeMap;

/** Validates pack compatibility and resolves dependencies using deterministic Kahn ordering. */
public final class PackDependencyResolver {
    public PackResolution resolve(
            Collection<PackManifest> manifests, PackVersion engineVersion) {
        Objects.requireNonNull(manifests, "manifests");
        Objects.requireNonNull(engineVersion, "engineVersion");

        Map<NamespacedId, PackManifest> packs = new TreeMap<>();
        List<String> errors = new ArrayList<>();
        for (PackManifest manifest : manifests) {
            Objects.requireNonNull(manifest, "manifest");
            PackManifest previous = packs.putIfAbsent(manifest.id(), manifest);
            if (previous != null) {
                errors.add("Duplicate pack id: " + manifest.id());
            }
        }
        if (!errors.isEmpty()) {
            return PackResolution.failure(errors);
        }

        for (PackManifest manifest : packs.values()) {
            if (engineVersion.compareTo(manifest.minimumEngineVersion()) < 0) {
                errors.add("Pack " + manifest.id() + " requires engine "
                        + manifest.minimumEngineVersion() + " or newer");
            }
            for (Map.Entry<NamespacedId, VersionRange> dependency
                    : manifest.dependencies().entrySet()) {
                PackManifest target = packs.get(dependency.getKey());
                if (target == null) {
                    errors.add("Pack " + manifest.id() + " is missing dependency " + dependency.getKey());
                } else if (!dependency.getValue().includes(target.version())) {
                    errors.add("Pack " + manifest.id() + " requires " + dependency.getKey()
                            + " in range " + dependency.getValue());
                }
            }
        }
        if (!errors.isEmpty()) {
            return PackResolution.failure(errors);
        }

        Map<NamespacedId, Integer> dependencyCounts = new HashMap<>();
        Map<NamespacedId, List<NamespacedId>> dependents = new HashMap<>();
        for (PackManifest manifest : packs.values()) {
            dependencyCounts.put(manifest.id(), manifest.dependencies().size());
            for (NamespacedId dependency : manifest.dependencies().keySet()) {
                dependents.computeIfAbsent(dependency, ignored -> new ArrayList<>()).add(manifest.id());
            }
        }

        PriorityQueue<NamespacedId> ready = new PriorityQueue<>(Comparator.naturalOrder());
        dependencyCounts.forEach((id, count) -> {
            if (count == 0) {
                ready.add(id);
            }
        });

        List<PackManifest> order = new ArrayList<>(packs.size());
        while (!ready.isEmpty()) {
            NamespacedId id = ready.remove();
            order.add(packs.get(id));
            for (NamespacedId dependent : dependents.getOrDefault(id, List.of())) {
                int remaining = dependencyCounts.compute(dependent, (ignored, count) -> count - 1);
                if (remaining == 0) {
                    ready.add(dependent);
                }
            }
        }

        if (order.size() != packs.size()) {
            return PackResolution.failure(List.of("Content pack dependency cycle detected"));
        }
        return PackResolution.success(order);
    }
}
