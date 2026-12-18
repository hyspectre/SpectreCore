package dev.spectrecore.activity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.activity.ActivityScoringMode;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import org.junit.jupiter.api.Test;

class ActivityDefinitionParserTest {
    @Test
    void parsesBoundedActivityDefinition() {
        ContentDefinition definition = new ContentDefinition(
                NamespacedId.parse("demo:race"), NamespacedId.parse("spectre:activity"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:race
                type: spectre:activity
                minimum-participants: 2
                maximum-participants: 12
                maximum-duration-seconds: 600
                scoring-mode: time
                """);

        var activity = new ActivityDefinitionParser().parse(definition);

        assertEquals(2, activity.minimumParticipants());
        assertEquals(12, activity.maximumParticipants());
        assertEquals(ActivityScoringMode.TIME, activity.scoringMode());
    }

    @Test
    void rejectsUnknownFieldsAndInvalidModes() {
        ContentDefinition definition = new ContentDefinition(
                NamespacedId.parse("demo:bad"), NamespacedId.parse("spectre:activity"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:bad
                type: spectre:activity
                scoring-mode: arbitrary
                unknown: true
                """);
        assertThrows(ContentPackException.class, () -> new ActivityDefinitionParser().parse(definition));
    }
}
