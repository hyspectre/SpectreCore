package dev.spectrecore.dungeon;

import dev.spectrecore.api.dungeon.DungeonDefinition;
import dev.spectrecore.api.dungeon.DungeonOperationStatus;
import dev.spectrecore.api.dungeon.DungeonRunId;
import dev.spectrecore.api.dungeon.DungeonRunResult;
import dev.spectrecore.api.dungeon.DungeonRunSnapshot;
import dev.spectrecore.api.dungeon.DungeonRunStatus;
import dev.spectrecore.api.dungeon.DungeonService;
import dev.spectrecore.api.dungeon.DungeonStageDefinition;
import dev.spectrecore.api.dungeon.DungeonObjectiveDefinition;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.social.PartyId;
import dev.spectrecore.api.social.PartySnapshot;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongSupplier;
import java.util.function.Function;

/** Bounded in-memory dungeon run state machine; world instances remain a platform provider concern. */
public final class DefaultDungeonService implements DungeonService {
    private static final int MAX_ACTIVE_RUNS = 1_000;
    private static final int MAX_STORED_RUNS = 10_000;
    private static final int MAX_PROCESSED_EVENTS_PER_RUN = 10_000;

    private static final class MutableRun {
        private final DungeonRunId id;
        private final DungeonDefinition definition;
        private final PartyId partyId;
        private final List<dev.spectrecore.api.id.PlayerId> members;
        private final long deadlineNanos;
        private int stageIndex;
        private Map<NamespacedId, Long> progress;
        private DungeonRunStatus status = DungeonRunStatus.ACTIVE;
        private long revision;
        private final Set<TransactionId> processedEvents = new HashSet<>();

        private MutableRun(
                DungeonRunId id, DungeonDefinition definition, PartySnapshot party, long deadlineNanos) {
            this(id, definition, party.id(), party.members(), deadlineNanos);
        }

        private MutableRun(
                DungeonRunId id, DungeonDefinition definition, PartyId partyId,
                List<dev.spectrecore.api.id.PlayerId> members, long deadlineNanos) {
            this.id = id;
            this.definition = definition;
            this.partyId = partyId;
            this.members = List.copyOf(members);
            this.deadlineNanos = deadlineNanos;
            this.progress = emptyProgress(definition.stages().getFirst());
        }
    }

    private final Map<DungeonRunId, MutableRun> runs = new LinkedHashMap<>();
    private final Map<PartyId, DungeonRunId> activeByParty = new HashMap<>();
    private final LongSupplier nanoTime;
    private int activeRunCount;

    public DefaultDungeonService(LongSupplier nanoTime) {
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    public DefaultDungeonService() {
        this(System::nanoTime);
    }

    /** Captures active runs and their event IDs for durable recovery. */
    public synchronized List<PersistedDungeonRun> persistedActiveRuns() {
        long now = nanoTime.getAsLong();
        List<PersistedDungeonRun> result = new ArrayList<>();
        for (MutableRun run : runs.values()) {
            expireIfNeeded(run, now);
            if (run.status == DungeonRunStatus.ACTIVE) {
                result.add(new PersistedDungeonRun(
                        snapshot(run, now), run.processedEvents.stream().sorted().toList()));
            }
        }
        return List.copyOf(result);
    }

    /**
     * Atomically restores compatible active runs. Runs whose definitions no longer match their saved
     * stage/objective structure are discarded rather than resumed against different gameplay rules.
     */
    public synchronized int restoreActiveRuns(
            List<PersistedDungeonRun> persisted,
            Function<NamespacedId, Optional<DungeonDefinition>> definitions) {
        Objects.requireNonNull(persisted, "persisted");
        Objects.requireNonNull(definitions, "definitions");
        if (persisted.size() > MAX_ACTIVE_RUNS) {
            throw new IllegalArgumentException("Persisted active dungeon count exceeds supported limit");
        }
        Map<DungeonRunId, MutableRun> restoredRuns = new LinkedHashMap<>();
        Map<PartyId, DungeonRunId> restoredParties = new HashMap<>();
        long now = nanoTime.getAsLong();
        for (PersistedDungeonRun saved : persisted) {
            Objects.requireNonNull(saved, "persisted run");
            DungeonRunSnapshot snapshot = saved.snapshot();
            if (snapshot.status() != DungeonRunStatus.ACTIVE || snapshot.remaining().isZero()
                    || snapshot.remaining().isNegative()) {
                continue;
            }
            DungeonDefinition definition = definitions.apply(snapshot.dungeonId()).orElse(null);
            if (definition == null || snapshot.stageIndex() >= definition.stages().size()
                    || snapshot.members().size() < definition.minimumPartySize()
                    || snapshot.members().size() > definition.maximumPartySize()) {
                continue;
            }
            Map<NamespacedId, Long> requiredObjectives = new HashMap<>();
            definition.stages().get(snapshot.stageIndex()).objectives()
                    .forEach(objective -> requiredObjectives.put(objective.id(), objective.requiredAmount()));
            boolean invalidProgress = !requiredObjectives.keySet().equals(snapshot.objectiveProgress().keySet())
                    || snapshot.objectiveProgress().entrySet().stream().anyMatch(entry ->
                            entry.getValue() > requiredObjectives.getOrDefault(entry.getKey(), -1L));
            if (!definition.id().equals(snapshot.dungeonId()) || invalidProgress
                    || saved.processedEvents().size() > MAX_PROCESSED_EVENTS_PER_RUN
                    || restoredParties.containsKey(snapshot.partyId())) {
                continue;
            }
            long remainingMillis = saved.expiresAtEpochMillis() - System.currentTimeMillis();
            long remainingNanos;
            try {
                remainingNanos = Duration.ofMillis(remainingMillis).toNanos();
            } catch (ArithmeticException overflow) {
                continue;
            }
            if (remainingMillis <= 0 || remainingNanos > Duration.ofHours(24).toNanos()) {
                continue;
            }
            MutableRun run = new MutableRun(
                    snapshot.id(), definition, snapshot.partyId(), snapshot.members(), now + remainingNanos);
            run.stageIndex = snapshot.stageIndex();
            run.progress = new HashMap<>(snapshot.objectiveProgress());
            run.revision = snapshot.revision();
            run.processedEvents.addAll(saved.processedEvents());
            if (run.processedEvents.size() != saved.processedEvents().size()
                    || restoredRuns.putIfAbsent(run.id, run) != null) {
                continue;
            }
            restoredParties.put(run.partyId, run.id);
        }
        runs.clear();
        runs.putAll(restoredRuns);
        activeByParty.clear();
        activeByParty.putAll(restoredParties);
        activeRunCount = restoredRuns.size();
        return activeRunCount;
    }

    @Override
    public synchronized DungeonRunResult start(DungeonDefinition definition, PartySnapshot party) {
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(party, "party");
        if (party.members().size() < definition.minimumPartySize()
                || party.members().size() > definition.maximumPartySize()) {
            return result(DungeonOperationStatus.PARTY_SIZE_INVALID, null);
        }
        long now = nanoTime.getAsLong();
        for (DungeonRunId activeId : List.copyOf(activeByParty.values())) {
            MutableRun active = runs.get(activeId);
            if (active != null) {
                expireIfNeeded(active, now);
            }
        }
        DungeonRunId existingId = activeByParty.get(party.id());
        if (existingId != null) {
            MutableRun existing = runs.get(existingId);
            if (existing != null) {
                expireIfNeeded(existing, now);
                if (existing.status == DungeonRunStatus.ACTIVE) {
                    return result(DungeonOperationStatus.PARTY_ALREADY_IN_RUN, existing);
                }
            } else {
                activeByParty.remove(party.id());
            }
        }
        if (activeRunCount >= MAX_ACTIVE_RUNS || !makeRoomForRun()) {
            return result(DungeonOperationStatus.DUNGEON_FULL, null);
        }

        DungeonRunId id = DungeonRunId.create();
        long deadline = now + definition.maximumDuration().toNanos();
        MutableRun run = new MutableRun(id, definition, party, deadline);
        runs.put(id, run);
        activeByParty.put(party.id(), id);
        activeRunCount++;
        return result(DungeonOperationStatus.SUCCESS, run);
    }

    @Override
    public synchronized DungeonRunResult recordProgress(
            DungeonRunId runId, NamespacedId eventType, NamespacedId targetId,
            long amount, TransactionId eventId) {
        Objects.requireNonNull(runId, "runId");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(targetId, "targetId");
        Objects.requireNonNull(eventId, "eventId");
        if (amount < 1 || amount > 1_000_000_000_000L) {
            throw new IllegalArgumentException("Dungeon progress amount must be positive and bounded");
        }
        MutableRun run = runs.get(runId);
        if (run == null) {
            return result(DungeonOperationStatus.RUN_NOT_FOUND, null);
        }
        expireIfNeeded(run, nanoTime.getAsLong());
        if (run.status != DungeonRunStatus.ACTIVE) {
            return result(DungeonOperationStatus.RUN_NOT_ACTIVE, run);
        }
        if (run.processedEvents.contains(eventId)) {
            return result(DungeonOperationStatus.DUPLICATE_EVENT, run);
        }
        if (run.processedEvents.size() >= MAX_PROCESSED_EVENTS_PER_RUN) {
            return result(DungeonOperationStatus.EVENT_LIMIT_REACHED, run);
        }

        DungeonStageDefinition stage = run.definition.stages().get(run.stageIndex);
        boolean changed = false;
        for (DungeonObjectiveDefinition objective : stage.objectives()) {
            if (!objective.eventType().equals(eventType) || !objective.targetId().equals(targetId)) {
                continue;
            }
            long previous = Math.min(
                    objective.requiredAmount(), run.progress.getOrDefault(objective.id(), 0L));
            long next = previous + Math.min(amount, objective.requiredAmount() - previous);
            if (next > previous) {
                run.progress.put(objective.id(), next);
                changed = true;
            }
        }
        if (!changed) {
            return result(DungeonOperationStatus.NOT_APPLICABLE, run);
        }
        run.processedEvents.add(eventId);

        boolean stageComplete = stage.objectives().stream()
                .allMatch(objective -> run.progress.getOrDefault(objective.id(), 0L)
                        >= objective.requiredAmount());
        if (stageComplete) {
            if (run.stageIndex + 1 < run.definition.stages().size()) {
                run.stageIndex++;
                run.progress = emptyProgress(run.definition.stages().get(run.stageIndex));
            } else {
                run.status = DungeonRunStatus.COMPLETED;
                activeRunCount--;
                activeByParty.remove(run.partyId, run.id);
            }
        }
        run.revision++;
        return result(DungeonOperationStatus.SUCCESS, run);
    }

    @Override
    public synchronized DungeonRunResult extract(DungeonRunId runId) {
        return terminate(runId, DungeonRunStatus.EXTRACTED);
    }

    @Override
    public synchronized DungeonRunResult fail(DungeonRunId runId) {
        return terminate(runId, DungeonRunStatus.FAILED);
    }

    @Override
    public synchronized Optional<DungeonRunSnapshot> find(DungeonRunId runId) {
        Objects.requireNonNull(runId, "runId");
        MutableRun run = runs.get(runId);
        if (run == null) {
            return Optional.empty();
        }
        expireIfNeeded(run, nanoTime.getAsLong());
        return Optional.of(snapshot(run, nanoTime.getAsLong()));
    }

    @Override
    public synchronized Optional<DungeonRunSnapshot> activeRunForParty(PartyId partyId) {
        Objects.requireNonNull(partyId, "partyId");
        DungeonRunId id = activeByParty.get(partyId);
        if (id == null) {
            return Optional.empty();
        }
        MutableRun run = runs.get(id);
        if (run == null) {
            activeByParty.remove(partyId);
            return Optional.empty();
        }
        expireIfNeeded(run, nanoTime.getAsLong());
        return run.status == DungeonRunStatus.ACTIVE
                ? Optional.of(snapshot(run, nanoTime.getAsLong())) : Optional.empty();
    }

    private DungeonRunResult terminate(DungeonRunId runId, DungeonRunStatus terminalStatus) {
        Objects.requireNonNull(runId, "runId");
        MutableRun run = runs.get(runId);
        if (run == null) {
            return result(DungeonOperationStatus.RUN_NOT_FOUND, null);
        }
        expireIfNeeded(run, nanoTime.getAsLong());
        if (run.status != DungeonRunStatus.ACTIVE) {
            return result(DungeonOperationStatus.RUN_NOT_ACTIVE, run);
        }
        run.status = terminalStatus;
        run.revision++;
        activeRunCount--;
        activeByParty.remove(run.partyId, run.id);
        return result(DungeonOperationStatus.SUCCESS, run);
    }

    private void expireIfNeeded(MutableRun run, long now) {
        if (run.status == DungeonRunStatus.ACTIVE && run.deadlineNanos - now <= 0) {
            run.status = DungeonRunStatus.EXPIRED;
            run.revision++;
            activeRunCount--;
            activeByParty.remove(run.partyId, run.id);
        }
    }

    private boolean makeRoomForRun() {
        if (runs.size() < MAX_STORED_RUNS) {
            return true;
        }
        var iterator = runs.entrySet().iterator();
        while (iterator.hasNext() && runs.size() >= MAX_STORED_RUNS) {
            MutableRun candidate = iterator.next().getValue();
            if (candidate.status != DungeonRunStatus.ACTIVE) {
                iterator.remove();
            }
        }
        return runs.size() < MAX_STORED_RUNS;
    }

    private DungeonRunSnapshot snapshot(MutableRun run, long now) {
        long remaining = run.status == DungeonRunStatus.ACTIVE
                ? Math.max(0, run.deadlineNanos - now) : 0;
        return new DungeonRunSnapshot(
                run.id, run.definition.id(), run.partyId, run.members, run.stageIndex,
                run.progress, run.status, run.revision, Duration.ofNanos(remaining));
    }

    private DungeonRunResult result(DungeonOperationStatus status, MutableRun run) {
        if (run != null) {
            expireIfNeeded(run, nanoTime.getAsLong());
        }
        return new DungeonRunResult(
                status, run == null ? Optional.empty() : Optional.of(snapshot(run, nanoTime.getAsLong())));
    }

    private static Map<NamespacedId, Long> emptyProgress(DungeonStageDefinition stage) {
        Map<NamespacedId, Long> progress = new HashMap<>();
        stage.objectives().forEach(objective -> progress.put(objective.id(), 0L));
        return progress;
    }
}
