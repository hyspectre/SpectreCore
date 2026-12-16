package dev.spectrecore.api.progression;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Immutable progression-track catalog for one content generation. */
public record ProgressionCatalogSnapshot(
        long generation, Map<NamespacedId, ProgressionTrackDefinition> tracks) {
    public ProgressionCatalogSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(tracks, "tracks");
        TreeMap<NamespacedId, ProgressionTrackDefinition> copy = new TreeMap<>();
        tracks.forEach((id, track) -> {
            Objects.requireNonNull(id, "track id");
            Objects.requireNonNull(track, "track");
            if (!id.equals(track.id())) {
                throw new IllegalArgumentException("Progression catalog key does not match track ID");
            }
            copy.put(id, track);
        });
        tracks = Collections.unmodifiableMap(copy);
    }
}
