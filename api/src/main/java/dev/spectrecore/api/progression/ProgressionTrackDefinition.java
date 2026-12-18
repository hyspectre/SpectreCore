package dev.spectrecore.api.progression;

import dev.spectrecore.api.id.NamespacedId;
import java.util.List;
import java.util.Objects;

/** Cumulative experience thresholds; index zero is always level one at zero XP. */
public record ProgressionTrackDefinition(NamespacedId id, List<Long> levelThresholds) {
    public ProgressionTrackDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(levelThresholds, "levelThresholds");
        levelThresholds = List.copyOf(levelThresholds);
        if (levelThresholds.isEmpty() || levelThresholds.size() > 1_000) {
            throw new IllegalArgumentException("Progression track must contain 1 to 1000 levels");
        }
        if (levelThresholds.getFirst() != 0L) {
            throw new IllegalArgumentException("Level one must begin at zero experience");
        }
        long previous = -1;
        for (Long threshold : levelThresholds) {
            Objects.requireNonNull(threshold, "level threshold");
            if (threshold < 0 || threshold <= previous) {
                if (threshold == 0 && previous == -1) {
                    previous = 0;
                    continue;
                }
                throw new IllegalArgumentException("Level thresholds must be strictly increasing");
            }
            previous = threshold;
        }
    }

    public int levelForExperience(long experience) {
        if (experience < 0) {
            throw new IllegalArgumentException("experience must not be negative");
        }
        int low = 0;
        int high = levelThresholds.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            if (levelThresholds.get(middle) <= experience) {
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return Math.max(1, high + 1);
    }

    public long maximumExperience() {
        return levelThresholds.getLast();
    }

    public long experienceToNextLevel(long experience) {
        int level = levelForExperience(experience);
        if (level >= levelThresholds.size()) {
            return 0;
        }
        return levelThresholds.get(level) - Math.min(experience, maximumExperience());
    }
}
