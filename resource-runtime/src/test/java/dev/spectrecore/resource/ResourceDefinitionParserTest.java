package dev.spectrecore.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.resource.ResourceKind;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.pack.ContentPackException;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class ResourceDefinitionParserTest {
    @Test
    void parsesMiningResourceAndInlineLootTable() {
        ContentDefinition definition = new ContentDefinition(
                NamespacedId.parse("demo:copper_vein"),
                NamespacedId.parse("spectre:resource"),
                NamespacedId.parse("demo:pack"),
                1,
                """
                id: demo:copper_vein
                type: spectre:resource
                kind: mining
                cooldown-ms: 2500
                targets:
                  - minecraft:stone
                required-tool-tags:
                  - spectre:tool.pickaxe
                loot-table:
                  id: demo:copper_drops
                  rolls: 2
                  entries:
                    - item: demo:copper_ore
                      weight: 5
                      min: 1
                      max: 3
                """);

        var parsed = new ResourceDefinitionParser().parse(definition);

        assertEquals(ResourceKind.MINING, parsed.kind());
        assertEquals(Duration.ofMillis(2500), parsed.cooldown());
        assertEquals(java.util.Set.of(NamespacedId.parse("minecraft:stone")), parsed.targets());
        assertEquals(2, parsed.lootTable().rolls());
        assertEquals(5, parsed.lootTable().entries().getFirst().weight());
    }

    @Test
    void rejectsUnknownKindsAndMalformedLootTables() {
        ContentDefinition badKind = new ContentDefinition(
                NamespacedId.parse("demo:bad"), NamespacedId.parse("spectre:resource"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:bad
                type: spectre:resource
                kind: teleport
                loot-table: {}
                """);
        assertThrows(ContentPackException.class, () -> new ResourceDefinitionParser().parse(badKind));
    }
}
