package dev.spectrecore.runtime.progression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.progression.ProgressionTrackDefinition;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProgressionTrackDefinitionTest {
    @Test
    void resolvesLevelsAndExperienceToNextLevel() {
        ProgressionTrackDefinition track = new ProgressionTrackDefinition(
                NamespacedId.parse("demo:mining"), List.of(0L, 100L, 250L, 500L));

        assertEquals(1, track.levelForExperience(99));
        assertEquals(2, track.levelForExperience(100));
        assertEquals(3, track.levelForExperience(300));
        assertEquals(4, track.levelForExperience(900));
        assertEquals(130, track.experienceToNextLevel(120));
        assertEquals(0, track.experienceToNextLevel(500));
    }

    @Test
    void rejectsNonIncreasingAndNegativeThresholds() {
        assertThrows(IllegalArgumentException.class, () -> new ProgressionTrackDefinition(
                NamespacedId.parse("demo:bad"), List.of(0L, 100L, 100L)));
        assertThrows(IllegalArgumentException.class, () -> new ProgressionTrackDefinition(
                NamespacedId.parse("demo:bad"), List.of(0L, -1L)));
    }
}
