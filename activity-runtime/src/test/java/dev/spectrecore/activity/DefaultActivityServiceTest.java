package dev.spectrecore.activity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.activity.ActivityDefinition;
import dev.spectrecore.api.activity.ActivityOperationStatus;
import dev.spectrecore.api.activity.ActivityScoringMode;
import dev.spectrecore.api.activity.ActivityRunStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class DefaultActivityServiceTest {
    private static PlayerId player() {
        return new PlayerId(UUID.randomUUID());
    }

    private static ActivityDefinition definition() {
        return new ActivityDefinition(
                NamespacedId.parse("demo:race"), 2, 8,
                Duration.ofMinutes(5), ActivityScoringMode.TIME);
    }

    @Test
    void tracksScoresIdempotentlyAndReleasesParticipantsOnFinish() {
        DefaultActivityService service = new DefaultActivityService();
        PlayerId first = player();
        PlayerId second = player();
        var started = service.start(definition(), List.of(first, second));
        assertEquals(ActivityOperationStatus.SUCCESS, started.status());
        var runId = started.run().orElseThrow().id();
        TransactionId eventId = TransactionId.create();

        assertEquals(ActivityOperationStatus.SUCCESS,
                service.recordScore(runId, first, 10, eventId).status());
        assertEquals(ActivityOperationStatus.DUPLICATE_EVENT,
                service.recordScore(runId, first, 10, eventId).status());
        assertEquals(ActivityOperationStatus.NOT_PARTICIPANT,
                service.recordScore(runId, player(), 5, TransactionId.create()).status());
        assertEquals(10, service.find(runId).orElseThrow().scores().get(first));

        assertEquals(ActivityOperationStatus.SUCCESS, service.finish(runId).status());
        assertEquals(ActivityRunStatus.COMPLETED, service.find(runId).orElseThrow().status());
        assertTrue(service.activeRunFor(first).isEmpty());
        assertEquals(ActivityOperationStatus.SUCCESS,
                service.start(definition(), List.of(first, second)).status());
    }

    @Test
    void expiresActivityAndRejectsFurtherScoreChanges() {
        AtomicLong clock = new AtomicLong();
        DefaultActivityService service = new DefaultActivityService(clock::get);
        PlayerId first = player();
        PlayerId second = player();
        var started = service.start(new ActivityDefinition(
                NamespacedId.parse("demo:short"), 2, 2,
                Duration.ofSeconds(2), ActivityScoringMode.POINTS), List.of(first, second));
        clock.addAndGet(Duration.ofSeconds(2).toNanos());

        var expired = service.find(started.run().orElseThrow().id()).orElseThrow();

        assertEquals(ActivityRunStatus.EXPIRED, expired.status());
        assertEquals(ActivityOperationStatus.RUN_NOT_ACTIVE,
                service.recordScore(expired.id(), first, 1, TransactionId.create()).status());
    }
    @Test
    void startReclaimsExpiredRunsEvenWhenNobodyQueriesThem() {
        AtomicLong clock = new AtomicLong();
        DefaultActivityService service = new DefaultActivityService(clock::get);
        PlayerId first = player();
        PlayerId second = player();
        var initial = service.start(new ActivityDefinition(
                NamespacedId.parse("demo:short"), 2, 2,
                Duration.ofSeconds(2), ActivityScoringMode.POINTS), List.of(first, second));
        clock.addAndGet(Duration.ofSeconds(2).toNanos());

        var replacement = service.start(definition(), List.of(player(), player()));

        assertEquals(ActivityOperationStatus.SUCCESS, replacement.status());
        assertEquals(ActivityRunStatus.EXPIRED,
                service.find(initial.run().orElseThrow().id()).orElseThrow().status());
    }

}
