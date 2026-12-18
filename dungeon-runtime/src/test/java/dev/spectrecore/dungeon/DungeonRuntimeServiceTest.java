package dev.spectrecore.dungeon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.dungeon.DungeonService;
import dev.spectrecore.api.dungeon.DungeonDefinition;
import dev.spectrecore.api.dungeon.DungeonRunResult;
import dev.spectrecore.api.dungeon.DungeonRunId;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.social.PartySnapshot;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.ContentSnapshot;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DungeonRuntimeServiceTest {
    @Test
    void loadsDungeonCatalogAtomically() {
        DungeonService unused = new DungeonService() {
            @Override
            public DungeonRunResult start(DungeonDefinition definition, PartySnapshot party) {
                throw new UnsupportedOperationException();
            }

            @Override
            public DungeonRunResult recordProgress(
                    DungeonRunId runId, NamespacedId eventType, NamespacedId targetId,
                    long amount, TransactionId eventId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public DungeonRunResult extract(DungeonRunId runId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public DungeonRunResult fail(DungeonRunId runId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<dev.spectrecore.api.dungeon.DungeonRunSnapshot> find(DungeonRunId runId) {
                return Optional.empty();
            }

            @Override
            public Optional<dev.spectrecore.api.dungeon.DungeonRunSnapshot> activeRunForParty(
                    dev.spectrecore.api.social.PartyId partyId) {
                return Optional.empty();
            }
        };
        DungeonRuntimeService service = new DungeonRuntimeService(new DungeonDefinitionParser(), unused);
        ContentDefinition dungeon = new ContentDefinition(
                NamespacedId.parse("demo:crypt"), NamespacedId.parse("spectre:dungeon"),
                NamespacedId.parse("demo:pack"), 2, """
                id: demo:crypt
                type: spectre:dungeon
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
                """);

        var result = service.reload(new ContentSnapshot(1, Map.of(dungeon.id(), dungeon)));

        assertTrue(result.successful());
        assertEquals(1, service.snapshot().dungeons().size());
    }
}
