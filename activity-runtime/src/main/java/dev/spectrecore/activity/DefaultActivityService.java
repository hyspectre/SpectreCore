package dev.spectrecore.activity;

import dev.spectrecore.api.activity.ActivityDefinition;
import dev.spectrecore.api.activity.ActivityOperationStatus;
import dev.spectrecore.api.activity.ActivityRunId;
import dev.spectrecore.api.activity.ActivityRunResult;
import dev.spectrecore.api.activity.ActivityRunSnapshot;
import dev.spectrecore.api.activity.ActivityRunStatus;
import dev.spectrecore.api.activity.ActivityService;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;

/** Bounded, idempotent in-memory activity run coordinator. */
public final class DefaultActivityService implements ActivityService {
    private static final int MAX_ACTIVE_RUNS = 2_000;
    private static final int MAX_STORED_RUNS = 20_000;
    private static final int MAX_EVENTS_PER_RUN = 10_000;
    private static final long MAX_SCORE = 1_000_000_000_000L;

    private static final class MutableRun {
        private final ActivityRunId id;
        private final ActivityDefinition definition;
        private final List<PlayerId> participants;
        private final long startedAt;
        private final long deadline;
        private final Map<PlayerId, Long> scores = new HashMap<>();
        private final Set<TransactionId> events = new HashSet<>();
        private ActivityRunStatus status = ActivityRunStatus.ACTIVE;
        private long revision;

        private MutableRun(
                ActivityRunId id, ActivityDefinition definition, List<PlayerId> participants,
                long startedAt, long deadline) {
            this.id = id;
            this.definition = definition;
            this.participants = List.copyOf(participants);
            this.startedAt = startedAt;
            this.deadline = deadline;
            participants.forEach(player -> scores.put(player, 0L));
        }
    }

    private final Map<ActivityRunId, MutableRun> runs = new LinkedHashMap<>();
    private final Map<PlayerId, ActivityRunId> activeByPlayer = new HashMap<>();
    private final LongSupplier nanoTime;

    public DefaultActivityService(LongSupplier nanoTime) {
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    public DefaultActivityService() {
        this(System::nanoTime);
    }

    @Override
    public synchronized ActivityRunResult start(
            ActivityDefinition definition, List<PlayerId> participants) {
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(participants, "participants");
        List<PlayerId> copy = List.copyOf(participants);
        if (copy.size() < definition.minimumParticipants()
                || copy.size() > definition.maximumParticipants()
                || new HashSet<>(copy).size() != copy.size()) {
            return result(ActivityOperationStatus.INVALID_PARTICIPANTS, null);
        }
        long now = nanoTime.getAsLong();
        for (PlayerId player : copy) {
            Objects.requireNonNull(player, "participant");
            ActivityRunId activeId = activeByPlayer.get(player);
            if (activeId != null) {
                MutableRun active = runs.get(activeId);
                if (active != null) {
                    expireIfNeeded(active, now);
                    if (active.status == ActivityRunStatus.ACTIVE) {
                        return result(ActivityOperationStatus.PLAYER_ALREADY_IN_ACTIVITY, active);
                    }
                } else {
                    activeByPlayer.remove(player);
                }
            }
        }
        if (activeByPlayer.size() + copy.size() > 100_000
                || activeCount() >= MAX_ACTIVE_RUNS || !makeRoom()) {
            return result(ActivityOperationStatus.RUN_LIMIT_REACHED, null);
        }
        ActivityRunId id = ActivityRunId.create();
        MutableRun run = new MutableRun(
                id, definition, copy, now, now + definition.maximumDuration().toNanos());
        runs.put(id, run);
        copy.forEach(player -> activeByPlayer.put(player, id));
        return result(ActivityOperationStatus.SUCCESS, run);
    }

    @Override
    public synchronized ActivityRunResult recordScore(
            ActivityRunId runId, PlayerId playerId, long delta, TransactionId eventId) {
        Objects.requireNonNull(runId, "runId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(eventId, "eventId");
        if (delta == 0 || delta < -MAX_SCORE || delta > MAX_SCORE) {
            throw new IllegalArgumentException("Score delta must be non-zero and bounded");
        }
        MutableRun run = runs.get(runId);
        if (run == null) {
            return result(ActivityOperationStatus.RUN_NOT_FOUND, null);
        }
        expireIfNeeded(run, nanoTime.getAsLong());
        if (run.status != ActivityRunStatus.ACTIVE) {
            return result(ActivityOperationStatus.RUN_NOT_ACTIVE, run);
        }
        if (!run.scores.containsKey(playerId)) {
            return result(ActivityOperationStatus.NOT_PARTICIPANT, run);
        }
        if (run.events.contains(eventId)) {
            return result(ActivityOperationStatus.DUPLICATE_EVENT, run);
        }
        if (run.events.size() >= MAX_EVENTS_PER_RUN) {
            return result(ActivityOperationStatus.EVENT_LIMIT_REACHED, run);
        }
        final long next;
        try {
            next = Math.addExact(run.scores.get(playerId), delta);
        } catch (ArithmeticException failure) {
            return result(ActivityOperationStatus.SCORE_LIMIT_REACHED, run);
        }
        if (next < -MAX_SCORE || next > MAX_SCORE) {
            return result(ActivityOperationStatus.SCORE_LIMIT_REACHED, run);
        }
        run.events.add(eventId);
        run.scores.put(playerId, next);
        run.revision++;
        return result(ActivityOperationStatus.SUCCESS, run);
    }

    @Override
    public synchronized ActivityRunResult finish(ActivityRunId runId) {
        return terminate(runId, ActivityRunStatus.COMPLETED);
    }

    @Override
    public synchronized ActivityRunResult cancel(ActivityRunId runId) {
        return terminate(runId, ActivityRunStatus.CANCELLED);
    }

    @Override
    public synchronized Optional<ActivityRunSnapshot> find(ActivityRunId runId) {
        Objects.requireNonNull(runId, "runId");
        MutableRun run = runs.get(runId);
        if (run == null) {
            return Optional.empty();
        }
        expireIfNeeded(run, nanoTime.getAsLong());
        return Optional.of(snapshot(run, nanoTime.getAsLong()));
    }

    @Override
    public synchronized Optional<ActivityRunSnapshot> activeRunFor(PlayerId playerId) {
        Objects.requireNonNull(playerId, "playerId");
        ActivityRunId id = activeByPlayer.get(playerId);
        if (id == null) {
            return Optional.empty();
        }
        MutableRun run = runs.get(id);
        if (run == null) {
            activeByPlayer.remove(playerId);
            return Optional.empty();
        }
        expireIfNeeded(run, nanoTime.getAsLong());
        return run.status == ActivityRunStatus.ACTIVE
                ? Optional.of(snapshot(run, nanoTime.getAsLong())) : Optional.empty();
    }

    private ActivityRunResult terminate(ActivityRunId id, ActivityRunStatus status) {
        Objects.requireNonNull(id, "id");
        MutableRun run = runs.get(id);
        if (run == null) {
            return result(ActivityOperationStatus.RUN_NOT_FOUND, null);
        }
        expireIfNeeded(run, nanoTime.getAsLong());
        if (run.status != ActivityRunStatus.ACTIVE) {
            return result(ActivityOperationStatus.RUN_NOT_ACTIVE, run);
        }
        run.status = status;
        run.revision++;
        run.participants.forEach(player -> activeByPlayer.remove(player, run.id));
        return result(ActivityOperationStatus.SUCCESS, run);
    }

    private void expireIfNeeded(MutableRun run, long now) {
        if (run.status == ActivityRunStatus.ACTIVE && run.deadline - now <= 0) {
            run.status = ActivityRunStatus.EXPIRED;
            run.revision++;
            run.participants.forEach(player -> activeByPlayer.remove(player, run.id));
        }
    }

    private int activeCount() {
        int count = 0;
        for (MutableRun run : runs.values()) {
            if (run.status == ActivityRunStatus.ACTIVE) {
                expireIfNeeded(run, nanoTime.getAsLong());
                if (run.status == ActivityRunStatus.ACTIVE) {
                    count++;
                }
            }
        }
        return count;
    }

    private boolean makeRoom() {
        if (runs.size() < MAX_STORED_RUNS) {
            return true;
        }
        var iterator = runs.values().iterator();
        while (iterator.hasNext() && runs.size() >= MAX_STORED_RUNS) {
            MutableRun candidate = iterator.next();
            if (candidate.status != ActivityRunStatus.ACTIVE) {
                iterator.remove();
            }
        }
        return runs.size() < MAX_STORED_RUNS;
    }

    private ActivityRunSnapshot snapshot(MutableRun run, long now) {
        long elapsed = Math.max(0, now - run.startedAt);
        long remaining = run.status == ActivityRunStatus.ACTIVE
                ? Math.max(0, run.deadline - now) : 0;
        return new ActivityRunSnapshot(
                run.id, run.definition.id(), run.participants, run.scores, run.status,
                run.revision, Duration.ofNanos(elapsed), Duration.ofNanos(remaining));
    }

    private ActivityRunResult result(ActivityOperationStatus status, MutableRun run) {
        if (run != null) {
            expireIfNeeded(run, nanoTime.getAsLong());
        }
        return new ActivityRunResult(status,
                run == null ? Optional.empty() : Optional.of(snapshot(run, nanoTime.getAsLong())));
    }
}
