package dev.spectrecore.dungeon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.dungeon.DungeonDefinition;
import dev.spectrecore.api.dungeon.DungeonObjectiveDefinition;
import dev.spectrecore.api.dungeon.DungeonOperationStatus;
import dev.spectrecore.api.dungeon.DungeonRunStatus;
import dev.spectrecore.api.dungeon.DungeonStageDefinition;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.social.PartyId;
import dev.spectrecore.api.social.PartySnapshot;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class DefaultDungeonServiceTest {
    private static PartySnapshot party(int size) {
        List<PlayerId> members = java.util.stream.IntStream.range(0, size)
                .mapToObj(ignored -> new PlayerId(UUID.randomUUID())).toList();
        return new PartySnapshot(PartyId.create(), members.getFirst(), members, 0);
    }

    private static DungeonDefinition dungeon() {
        NamespacedId killed = NamespacedId.parse("spectre:event.mob_killed");
        NamespacedId interacted = NamespacedId.parse("spectre:event.objective_interacted");
        return new DungeonDefinition(
                NamespacedId.parse("demo:crypt"), 2, 5, Duration.ofMinutes(10), List.of(
                new DungeonStageDefinition(NamespacedId.parse("demo:entry"), List.of(
                        new DungeonObjectiveDefinition(
                                NamespacedId.parse("demo:guards"), killed,
                                NamespacedId.parse("demo:crypt_guard"), 2))),
                new DungeonStageDefinition(NamespacedId.parse("demo:seal"), List.of(
                        new DungeonObjectiveDefinition(
                                NamespacedId.parse("demo:seal_objective"), interacted,
                                NamespacedId.parse("demo:crypt_seal"), 1)))),
                new dev.spectrecore.api.dungeon.DungeonRegionDefinition("world", "demo_crypt"));
    }

    @Test
    void advancesStagesAndCompletesRunWithIdempotentEvents() {
        DefaultDungeonService service = new DefaultDungeonService();
        var started = service.start(dungeon(), party(3));
        assertEquals(DungeonOperationStatus.SUCCESS, started.status());
        var runId = started.run().orElseThrow().id();

        NamespacedId killed = NamespacedId.parse("spectre:event.mob_killed");
        NamespacedId guard = NamespacedId.parse("demo:crypt_guard");
        TransactionId firstEvent = TransactionId.create();
        assertEquals(DungeonOperationStatus.SUCCESS,
                service.recordProgress(runId, killed, guard, 1, firstEvent).status());
        assertEquals(DungeonOperationStatus.DUPLICATE_EVENT,
                service.recordProgress(runId, killed, guard, 1, firstEvent).status());

        var stageTwo = service.recordProgress(
                runId, killed, guard, 1, TransactionId.create());
        assertEquals(1, stageTwo.run().orElseThrow().stageIndex());

        var completed = service.recordProgress(
                runId,
                NamespacedId.parse("spectre:event.objective_interacted"),
                NamespacedId.parse("demo:crypt_seal"),
                1,
                TransactionId.create());
        assertEquals(DungeonRunStatus.COMPLETED, completed.run().orElseThrow().status());
        assertTrue(service.activeRunForParty(started.run().orElseThrow().partyId()).isEmpty());
    }

    @Test
    void restoresProgressRemainingTimeAndProcessedEventIds() {
        AtomicLong firstClock = new AtomicLong();
        DefaultDungeonService original = new DefaultDungeonService(firstClock::get);
        PartySnapshot party = party(3);
        var started = original.start(dungeon(), party);
        var runId = started.run().orElseThrow().id();
        TransactionId eventId = TransactionId.create();
        original.recordProgress(runId,
                NamespacedId.parse("spectre:event.mob_killed"),
                NamespacedId.parse("demo:crypt_guard"), 1, eventId);
        firstClock.addAndGet(Duration.ofMinutes(1).toNanos());
        List<PersistedDungeonRun> saved = original.persistedActiveRuns();

        AtomicLong restoredClock = new AtomicLong(5_000);
        DefaultDungeonService restored = new DefaultDungeonService(restoredClock::get);
        int count = restored.restoreActiveRuns(saved, id ->
                id.equals(dungeon().id()) ? java.util.Optional.of(dungeon()) : java.util.Optional.empty());

        assertEquals(1, count);
        var recovered = restored.activeRunForParty(party.id()).orElseThrow();
        assertEquals(1L, recovered.objectiveProgress().get(NamespacedId.parse("demo:guards")));
        assertTrue(recovered.remaining().compareTo(Duration.ofMinutes(9)) <= 0);
        assertTrue(recovered.remaining().compareTo(Duration.ofMinutes(9).minusSeconds(1)) > 0);
        assertEquals(DungeonOperationStatus.DUPLICATE_EVENT,
                restored.recordProgress(runId,
                        NamespacedId.parse("spectre:event.mob_killed"),
                        NamespacedId.parse("demo:crypt_guard"), 1, eventId).status());
    }

    @Test
    void expiresPersistedRunsAcrossServerDowntime() {
        DefaultDungeonService original = new DefaultDungeonService();
        var started = original.start(dungeon(), party(2));
        var saved = original.persistedActiveRuns().getFirst();
        var expired = new PersistedDungeonRun(saved.snapshot(), saved.processedEvents(),
                System.currentTimeMillis() - 1);

        DefaultDungeonService restored = new DefaultDungeonService();
        assertEquals(0, restored.restoreActiveRuns(List.of(expired),
                id -> id.equals(dungeon().id()) ? java.util.Optional.of(dungeon()) : java.util.Optional.empty()));
        assertTrue(restored.activeRunForParty(started.run().orElseThrow().partyId()).isEmpty());
    }

    @Test
    void discardsRunsWhenTheirDungeonDefinitionIsMissingOrIncompatible() {
        DefaultDungeonService original = new DefaultDungeonService();
        var started = original.start(dungeon(), party(2));
        List<PersistedDungeonRun> saved = original.persistedActiveRuns();

        DefaultDungeonService restored = new DefaultDungeonService();
        int count = restored.restoreActiveRuns(saved, ignored -> java.util.Optional.empty());

        assertEquals(0, count);
        assertTrue(restored.activeRunForParty(started.run().orElseThrow().partyId()).isEmpty());
    }

    @Test
    void expiresRunsAndReleasesPartyCapacity() {
        AtomicLong clock = new AtomicLong();
        DefaultDungeonService service = new DefaultDungeonService(clock::get);
        DungeonDefinition shortDungeon = new DungeonDefinition(
                NamespacedId.parse("demo:short"), 1, 4, Duration.ofSeconds(5),
                List.of(new DungeonStageDefinition(
                        NamespacedId.parse("demo:stage"),
                        List.of(new DungeonObjectiveDefinition(
                                NamespacedId.parse("demo:objective"),
                                NamespacedId.parse("spectre:event.test"),
                                NamespacedId.parse("demo:target"), 1)))),
                new dev.spectrecore.api.dungeon.DungeonRegionDefinition("world", "demo_short"));
        PartySnapshot party = party(1);
        var started = service.start(shortDungeon, party);
        clock.addAndGet(Duration.ofSeconds(5).toNanos());

        var expired = service.find(started.run().orElseThrow().id()).orElseThrow();

        assertEquals(DungeonRunStatus.EXPIRED, expired.status());
        assertTrue(service.activeRunForParty(party.id()).isEmpty());
        assertEquals(DungeonOperationStatus.SUCCESS, service.start(shortDungeon, party).status());
    }
    @Test
    void startingAnotherPartyReclaimsUnobservedExpiredRuns() {
        AtomicLong clock = new AtomicLong();
        DefaultDungeonService service = new DefaultDungeonService(clock::get);
        DungeonDefinition shortDungeon = new DungeonDefinition(
                NamespacedId.parse("demo:short"), 1, 4, Duration.ofSeconds(2),
                List.of(new DungeonStageDefinition(
                        NamespacedId.parse("demo:stage"),
                        List.of(new DungeonObjectiveDefinition(
                                NamespacedId.parse("demo:objective"),
                                NamespacedId.parse("spectre:event.test"),
                                NamespacedId.parse("demo:target"), 1)))),
                new dev.spectrecore.api.dungeon.DungeonRegionDefinition("world", "demo_short"));
        var first = service.start(shortDungeon, party(1));
        clock.addAndGet(Duration.ofSeconds(2).toNanos());

        var second = service.start(dungeon(), party(2));

        assertEquals(DungeonOperationStatus.SUCCESS, second.status());
        assertEquals(DungeonRunStatus.EXPIRED,
                service.find(first.run().orElseThrow().id()).orElseThrow().status());
    }

}
