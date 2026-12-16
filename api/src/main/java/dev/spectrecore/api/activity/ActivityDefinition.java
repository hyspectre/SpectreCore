package dev.spectrecore.api.activity;

import dev.spectrecore.api.id.NamespacedId;
import java.time.Duration;
import java.util.Objects;

public record ActivityDefinition(
        NamespacedId id,
        int minimumParticipants,
        int maximumParticipants,
        Duration maximumDuration,
        ActivityScoringMode scoringMode) {
    public ActivityDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(maximumDuration, "maximumDuration");
        Objects.requireNonNull(scoringMode, "scoringMode");
        if (minimumParticipants < 1 || maximumParticipants < minimumParticipants
                || maximumParticipants > 256) {
            throw new IllegalArgumentException("Invalid activity participant bounds");
        }
        if (maximumDuration.isZero() || maximumDuration.isNegative()
                || maximumDuration.compareTo(Duration.ofHours(24)) > 0) {
            throw new IllegalArgumentException("Activity duration must be between 0 and 24 hours");
        }
    }
}
