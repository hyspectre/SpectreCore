package dev.spectrecore.api.progression;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import java.util.Objects;

public record ProgressionSnapshot(
        PlayerId playerId, NamespacedId trackId, long experience, int level, long revision) {
    public ProgressionSnapshot {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(trackId, "trackId");
        if (experience < 0 || level < 1 || revision < 0) {
            throw new IllegalArgumentException("Invalid progression state values");
        }
    }
}
