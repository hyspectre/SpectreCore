package dev.spectrecore.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.adventure.QuestService;
import dev.spectrecore.api.adventure.QuestSnapshot;
import dev.spectrecore.api.adventure.QuestProgressResult;
import dev.spectrecore.api.adventure.QuestDefinition;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.ContentSnapshot;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class AdventureRuntimeServiceTest {
    @Test
    void loadsQuestCatalogAtomically() {
        QuestService unused = new QuestService() {
            @Override
            public java.util.concurrent.CompletionStage<QuestSnapshot> state(
                    PlayerId playerId, QuestDefinition quest) {
                return CompletableFuture.failedFuture(new UnsupportedOperationException());
            }

            @Override
            public java.util.concurrent.CompletionStage<QuestProgressResult> recordProgress(
                    PlayerId playerId, QuestDefinition quest, NamespacedId eventType,
                    NamespacedId targetId, long amount, TransactionId transactionId) {
                return CompletableFuture.failedFuture(new UnsupportedOperationException());
            }
        };
        AdventureRuntimeService service = new AdventureRuntimeService(new QuestDefinitionParser(), unused);
        ContentDefinition quest = new ContentDefinition(
                NamespacedId.parse("demo:first_hunt"), NamespacedId.parse("spectre:quest"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:first_hunt
                type: spectre:quest
                objectives:
                  - id: demo:wolves
                    event: spectre:event.mob_killed
                    target: demo:wolf
                    required: 2
                """);

        var result = service.reload(new ContentSnapshot(1, Map.of(quest.id(), quest)));

        assertTrue(result.successful());
        assertEquals(1, service.snapshot().quests().size());
    }
}
