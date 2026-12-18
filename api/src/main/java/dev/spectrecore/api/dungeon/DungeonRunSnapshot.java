package dev.spectrecore.api.dungeon;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.social.PartyId;
import java.time.Duration;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record DungeonRunSnapshot(
        DungeonRunId id,
        NamespacedId dungeonId,
        PartyId partyId,
        List<PlayerId> members,
        int stageIndex,
        Map<NamespacedId, Long> objectiveProgress,
        DungeonRunStatus status,
        long revision,
        Duration remaining) {
    public DungeonRunSnapshot {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(dungeonId, "dungeonId");
        Objects.requireNonNull(partyId, "partyId");
        Objects.requireNonNull(members, "members");
        Objects.requireNonNull(objectiveProgress, "objectiveProgress");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(remaining, "remaining");
        members = List.copyOf(members);
        if (members.isEmpty() || members.size() > 32
                || new HashSet<>(members).size() != members.size()
                || stageIndex < 0 || stageIndex > 31 || revision < 0
                || remaining.isNegative() || objectiveProgress.size() > 64) {
            throw new IllegalArgumentException("Invalid dungeon run snapshot");
        }
        objectiveProgress.forEach((objectiveId, amount) -> {
            Objects.requireNonNull(objectiveId, "objective id");
            Objects.requireNonNull(amount, "objective progress");
            if (amount < 0 || amount > 1_000_000_000_000L) {
                throw new IllegalArgumentException("Invalid dungeon objective progress");
            }
        });
        objectiveProgress = Collections.unmodifiableMap(new TreeMap<>(objectiveProgress));
    }
}
