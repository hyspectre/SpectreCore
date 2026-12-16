package dev.spectrecore.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import org.junit.jupiter.api.Test;

class QuestDefinitionParserTest {
    @Test
    void parsesEventDrivenObjectives() {
        ContentDefinition definition = new ContentDefinition(
                NamespacedId.parse("demo:first_hunt"), NamespacedId.parse("spectre:quest"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:first_hunt
                type: spectre:quest
                objectives:
                  - id: demo:wolves
                    event: spectre:event.mob_killed
                    target: demo:wolf
                    required: 3
                """);

        var quest = new QuestDefinitionParser().parse(definition);

        assertEquals(3, quest.objectives().getFirst().requiredAmount());
        assertEquals(NamespacedId.parse("demo:wolf"), quest.objectives().getFirst().targetId());
    }

    @Test
    void rejectsUnknownQuestFields() {
        ContentDefinition definition = new ContentDefinition(
                NamespacedId.parse("demo:bad"), NamespacedId.parse("spectre:quest"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:bad
                type: spectre:quest
                objectives:
                  - id: demo:wolves
                    event: spectre:event.mob_killed
                    target: demo:wolf
                    required: 3
                arbitrary-code: true
                """);
        assertThrows(ContentPackException.class, () -> new QuestDefinitionParser().parse(definition));
    }
}
