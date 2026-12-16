package dev.spectrecore.content.pack;

import dev.spectrecore.api.capability.CapabilitySnapshot;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.ContentRegistry;
import dev.spectrecore.content.ContentSnapshot;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Builds and atomically publishes content generations.
 * This operation performs filesystem I/O and must run on a worker thread, never the Paper thread.
 */
public final class ContentRuntimeService {
    private final ContentPackDiscovery discovery;
    private final PackDependencyResolver dependencyResolver;
    private final ContentDefinitionLoader definitionLoader;
    private final ContentRegistry registry;

    public ContentRuntimeService(
            ContentPackDiscovery discovery,
            PackDependencyResolver dependencyResolver,
            ContentDefinitionLoader definitionLoader,
            ContentRegistry registry) {
        this.discovery = Objects.requireNonNull(discovery, "discovery");
        this.dependencyResolver = Objects.requireNonNull(dependencyResolver, "dependencyResolver");
        this.definitionLoader = Objects.requireNonNull(definitionLoader, "definitionLoader");
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    public ContentReloadResult reload(
            Path contentDirectory, PackVersion engineVersion, CapabilitySnapshot capabilities) {
        Objects.requireNonNull(engineVersion, "engineVersion");
        Objects.requireNonNull(capabilities, "capabilities");
        ContentSnapshot previous = registry.current();
        try {
            List<DiscoveredPack> packs = discovery.discover(contentDirectory);
            PackResolution resolution = dependencyResolver.resolve(
                    packs.stream().map(DiscoveredPack::manifest).toList(), engineVersion);
            if (!resolution.successful()) {
                return failure(previous, resolution.errors());
            }

            Map<NamespacedId, DiscoveredPack> byId = new TreeMap<>();
            packs.forEach(pack -> byId.put(pack.manifest().id(), pack));
            List<String> errors = new ArrayList<>();
            for (PackManifest manifest : resolution.loadOrder()) {
                for (NamespacedId required : manifest.requiredCapabilities()) {
                    if (!capabilities.isAvailable(required)) {
                        errors.add("Pack " + manifest.id()
                                + " requires unavailable capability " + required);
                    }
                }
            }
            if (!errors.isEmpty()) {
                return failure(previous, errors);
            }

            Map<NamespacedId, ContentDefinition> definitions = new TreeMap<>();
            for (PackManifest manifest : resolution.loadOrder()) {
                DiscoveredPack pack = byId.get(manifest.id());
                for (ContentDefinition definition : definitionLoader.load(
                        pack.directory(), manifest.id())) {
                    ContentDefinition previousDefinition =
                            definitions.putIfAbsent(definition.id(), definition);
                    if (previousDefinition != null) {
                        errors.add("Duplicate content definition ID: " + definition.id()
                                + " (packs " + previousDefinition.sourcePack() + " and "
                                + definition.sourcePack() + ")");
                    }
                }
            }
            if (!errors.isEmpty()) {
                return failure(previous, errors);
            }

            ContentSnapshot candidate = new ContentSnapshot(
                    Math.incrementExact(previous.generation()), definitions);
            if (!registry.install(previous.generation(), candidate)) {
                return failure(previous, List.of(
                        "Content changed during reload; candidate generation was not installed"));
            }
            return new ContentReloadResult(true, candidate,
                    resolution.loadOrder().stream().map(pack -> pack.id().toString()).toList(),
                    List.of());
        } catch (ContentPackException | ArithmeticException failure) {
            return failure(previous, List.of(failure.getMessage()));
        }
    }

    private ContentReloadResult failure(ContentSnapshot previous, List<String> errors) {
        return new ContentReloadResult(false, previous, List.of(), errors);
    }
}
