package dev.spectrecore.api.adventure;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record QuestSnapshot(
        PlayerId playerId,
        NamespacedId questId,
        Map<NamespacedId, Long> progress,
        boolean completed,
        long revision) {
    public QuestSnapshot {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(questId, "questId");
        Objects.requireNonNull(progress, "progress");
        if (revision < 0 || progress.size() > 64) {
            throw new IllegalArgumentException("Invalid quest snapshot bounds");
        }
        TreeMap<NamespacedId, Long> copy = new TreeMap<>();
        progress.forEach((id, amount) -> {
            Objects.requireNonNull(id, "objective id");
            Objects.requireNonNull(amount, "objective progress");
            if (amount < 0 || amount > 1_000_000_000_000L) {
                throw new IllegalArgumentException("Invalid objective progress amount");
            }
            copy.put(id, amount);
        });
        progress = Collections.unmodifiableMap(copy);
    }
}
