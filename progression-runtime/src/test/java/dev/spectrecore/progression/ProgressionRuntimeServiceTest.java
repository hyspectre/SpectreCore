package dev.spectrecore.progression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.progression.ProgressionResult;
import dev.spectrecore.api.progression.ProgressionService;
import dev.spectrecore.api.progression.ProgressionSnapshot;
import dev.spectrecore.api.progression.ProgressionTrackDefinition;
import dev.spectrecore.content.ContentDefinition;
import dev.spectrecore.content.ContentSnapshot;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class ProgressionRuntimeServiceTest {
    private static ProgressionService unusedProgressionService() {
        return new ProgressionService() {
            @Override
            public java.util.concurrent.CompletionStage<ProgressionSnapshot> state(
                    PlayerId playerId, ProgressionTrackDefinition track) {
                return CompletableFuture.failedFuture(new UnsupportedOperationException());
            }

            @Override
            public java.util.concurrent.CompletionStage<ProgressionResult> grant(
                    PlayerId playerId, ProgressionTrackDefinition track,
                    long experience, TransactionId transactionId) {
                return CompletableFuture.failedFuture(new UnsupportedOperationException());
            }
        };
    }

    @Test
    void loadsProgressionTracksFromContentDefinitions() {
        ProgressionRuntimeService service = new ProgressionRuntimeService(
                new ProgressionDefinitionParser(), unusedProgressionService());
        ContentDefinition definition = new ContentDefinition(
                NamespacedId.parse("demo:mining"), NamespacedId.parse("spectre:progression_track"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:mining
                type: spectre:progression_track
                levels:
                  - 0
                  - 100
                  - 250
                """);

        var result = service.reload(new ContentSnapshot(1, Map.of(definition.id(), definition)));

        assertTrue(result.successful());
        assertEquals(3, service.find(definition.id()).orElseThrow().levelThresholds().size());
    }

    @Test
    void invalidTrackDoesNotReplacePreviousCatalog() {
        ProgressionRuntimeService service = new ProgressionRuntimeService(
                new ProgressionDefinitionParser(), unusedProgressionService());
        ContentDefinition valid = new ContentDefinition(
                NamespacedId.parse("demo:mining"), NamespacedId.parse("spectre:progression_track"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:mining
                type: spectre:progression_track
                levels: [0, 100]
                """);
        service.reload(new ContentSnapshot(1, Map.of(valid.id(), valid)));
        var before = service.snapshot();

        ContentDefinition invalid = new ContentDefinition(
                NamespacedId.parse("demo:bad"), NamespacedId.parse("spectre:progression_track"),
                NamespacedId.parse("demo:pack"), 1, """
                id: demo:bad
                type: spectre:progression_track
                levels: [0, 100, 50]
                """);
        var result = service.reload(new ContentSnapshot(2, Map.of(invalid.id(), invalid)));

        assertFalse(result.successful());
        assertEquals(before, service.snapshot());
    }
}
