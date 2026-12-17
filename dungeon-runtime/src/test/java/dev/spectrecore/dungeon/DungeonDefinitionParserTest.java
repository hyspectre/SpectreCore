package dev.spectrecore.dungeon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import org.junit.jupiter.api.Test;

class DungeonDefinitionParserTest {
    @Test
    void parsesMultipleDungeonStages() {
        ContentDefinition definition = new ContentDefinition(
                NamespacedId.parse("demo:crypt"), NamespacedId.parse("spectre:dungeon"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:crypt
                type: spectre:dungeon
                minimum-party-size: 2
                maximum-party-size: 5
                maximum-duration-seconds: 1800
                region:
                  world: world
                  id: demo_crypt
                stages:
                  - id: demo:entry
                    objectives:
                      - id: demo:guards
                        event: spectre:event.mob_killed
                        target: demo:crypt_guard
                        required: 2
                  - id: demo:seal
                    objectives:
                      - id: demo:seal_objective
                        event: spectre:event.interacted
                        target: demo:crypt_seal
                        required: 1
                """);

        var dungeon = new DungeonDefinitionParser().parse(definition);

        assertEquals(2, dungeon.stages().size());
        assertEquals(5, dungeon.maximumPartySize());
        assertEquals(1800, dungeon.maximumDuration().toSeconds());
        assertEquals("world", dungeon.region().worldName());
        assertEquals("demo_crypt", dungeon.region().regionId());
    }

    @Test
    void rejectsUnknownDungeonFields() {
        ContentDefinition definition = new ContentDefinition(
                NamespacedId.parse("demo:bad"), NamespacedId.parse("spectre:dungeon"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:bad
                type: spectre:dungeon
                stages:
                  - id: demo:entry
                    objectives:
                      - id: demo:guards
                        event: spectre:event.mob_killed
                        target: demo:crypt_guard
                        required: 1
                script: arbitrary
                """);
        assertThrows(ContentPackException.class, () -> new DungeonDefinitionParser().parse(definition));
    }
}
