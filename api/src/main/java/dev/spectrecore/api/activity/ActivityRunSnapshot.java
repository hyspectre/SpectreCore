package dev.spectrecore.api.activity;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import java.time.Duration;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record ActivityRunSnapshot(
        ActivityRunId id,
        NamespacedId activityId,
        List<PlayerId> participants,
        Map<PlayerId, Long> scores,
        ActivityRunStatus status,
        long revision,
        Duration elapsed,
        Duration remaining) {
    public ActivityRunSnapshot {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(activityId, "activityId");
        Objects.requireNonNull(participants, "participants");
        Objects.requireNonNull(scores, "scores");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(elapsed, "elapsed");
        Objects.requireNonNull(remaining, "remaining");
        participants = List.copyOf(participants);
        if (participants.isEmpty() || participants.size() > 256
                || new HashSet<>(participants).size() != participants.size()
                || !participants.containsAll(scores.keySet())
                || scores.size() != participants.size()
                || revision < 0 || elapsed.isNegative() || remaining.isNegative()) {
            throw new IllegalArgumentException("Invalid activity run snapshot");
        }
        scores.forEach((player, score) -> {
            Objects.requireNonNull(player, "score player");
            Objects.requireNonNull(score, "score");
            if (score < -1_000_000_000_000L || score > 1_000_000_000_000L) {
                throw new IllegalArgumentException("Activity score is outside supported bounds");
            }
        });
        scores = Collections.unmodifiableMap(new TreeMap<>(scores));
    }
}
