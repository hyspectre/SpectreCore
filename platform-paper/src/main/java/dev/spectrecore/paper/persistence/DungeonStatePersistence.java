package dev.spectrecore.paper.persistence;

import dev.spectrecore.api.dungeon.DungeonRunId;
import dev.spectrecore.api.dungeon.DungeonRunSnapshot;
import dev.spectrecore.api.dungeon.DungeonRunStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.social.PartyId;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageMutation;
import dev.spectrecore.api.storage.StorageProvider;
import dev.spectrecore.api.storage.StorageValue;
import dev.spectrecore.dungeon.PersistedDungeonRun;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/** Bounded versioned storage codec for active dungeon runs and idempotency history. */
public final class DungeonStatePersistence {
    private static final int MAGIC = 0x53434452;
    private static final int SCHEMA_VERSION = 2;
    private static final int MAX_RUNS = 1_000;
    private static final int MAX_EVENTS_PER_RUN = 10_000;
    private static final int MAX_PAYLOAD_BYTES = 32 * 1024 * 1024;
    private static final StorageKey KEY = new StorageKey(
            NamespacedId.parse("spectre:dungeon"), "active-runs");

    private DungeonStatePersistence() {
    }

    public static CompletionStage<List<PersistedDungeonRun>> load(StorageProvider storage) {
        Objects.requireNonNull(storage, "storage");
        return storage.read(KEY).thenApply(value -> {
            if (value.isEmpty()) {
                return List.of();
            }
            StorageValue stored = value.orElseThrow();
            if (stored.schemaVersion() != SCHEMA_VERSION) {
                throw new IllegalStateException(
                        "Unsupported persisted dungeon schema: " + stored.schemaVersion());
            }
            return decode(stored.payload());
        });
    }

    public static CompletionStage<Void> save(
            StorageProvider storage, List<PersistedDungeonRun> activeRuns) {
        Objects.requireNonNull(storage, "storage");
        final byte[] payload;
        try {
            payload = encode(activeRuns);
        } catch (RuntimeException failure) {
            return java.util.concurrent.CompletableFuture.failedFuture(failure);
        }
        return storage.writeBatch(List.of(
                new StorageMutation.Upsert(KEY, new StorageValue(SCHEMA_VERSION, payload))));
    }

    static byte[] encode(List<PersistedDungeonRun> runs) {
        Objects.requireNonNull(runs, "runs");
        if (runs.size() > MAX_RUNS) {
            throw new IllegalArgumentException("Active dungeon count exceeds persistence limit");
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeInt(MAGIC);
                output.writeInt(SCHEMA_VERSION);
                output.writeInt(runs.size());
                for (PersistedDungeonRun saved : runs) {
                    DungeonRunSnapshot run = saved.snapshot();
                    writeUuid(output, run.id().value());
                    output.writeUTF(run.dungeonId().toString());
                    writeUuid(output, run.partyId().value());
                    output.writeInt(run.members().size());
                    for (PlayerId member : run.members()) {
                        writeUuid(output, member.value());
                    }
                    output.writeInt(run.stageIndex());
                    output.writeInt(run.objectiveProgress().size());
                    for (Map.Entry<NamespacedId, Long> objective : run.objectiveProgress().entrySet()) {
                        output.writeUTF(objective.getKey().toString());
                        output.writeLong(objective.getValue());
                    }
                    output.writeInt(run.status().ordinal());
                    output.writeLong(run.revision());
                    output.writeLong(run.remaining().toNanos());
                    output.writeLong(saved.expiresAtEpochMillis());
                    output.writeInt(saved.processedEvents().size());
                    for (TransactionId eventId : saved.processedEvents()) {
                        writeUuid(output, eventId.value());
                    }
                }
            }
            byte[] payload = bytes.toByteArray();
            if (payload.length > MAX_PAYLOAD_BYTES) {
                throw new IllegalArgumentException("Dungeon persistence payload exceeds size limit");
            }
            return payload;
        } catch (IOException impossible) {
            throw new IllegalStateException("Could not encode dungeon state", impossible);
        }
    }

    static List<PersistedDungeonRun> decode(byte[] payload) {
        Objects.requireNonNull(payload, "payload");
        if (payload.length < 12 || payload.length > MAX_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("Invalid dungeon persistence payload size");
        }
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
            if (input.readInt() != MAGIC || input.readInt() != SCHEMA_VERSION) {
                throw new IllegalArgumentException("Invalid dungeon persistence header");
            }
            int runCount = input.readInt();
            if (runCount < 0 || runCount > MAX_RUNS) {
                throw new IllegalArgumentException("Invalid persisted dungeon count");
            }
            List<PersistedDungeonRun> runs = new ArrayList<>(runCount);
            for (int index = 0; index < runCount; index++) {
                DungeonRunId id = new DungeonRunId(readUuid(input));
                NamespacedId dungeonId = NamespacedId.parse(input.readUTF());
                PartyId partyId = new PartyId(readUuid(input));
                int memberCount = boundedCount(input.readInt(), 1, 32, "member");
                List<PlayerId> members = new ArrayList<>(memberCount);
                for (int member = 0; member < memberCount; member++) {
                    members.add(new PlayerId(readUuid(input)));
                }
                int stageIndex = boundedCount(input.readInt(), 0, 31, "stage index");
                int objectiveCount = boundedCount(input.readInt(), 1, 64, "objective");
                Map<NamespacedId, Long> progress = new HashMap<>();
                for (int objective = 0; objective < objectiveCount; objective++) {
                    NamespacedId objectiveId = NamespacedId.parse(input.readUTF());
                    long amount = input.readLong();
                    if (progress.putIfAbsent(objectiveId, amount) != null) {
                        throw new IllegalArgumentException("Duplicate persisted objective ID");
                    }
                }
                int statusOrdinal = input.readInt();
                if (statusOrdinal < 0 || statusOrdinal >= DungeonRunStatus.values().length) {
                    throw new IllegalArgumentException("Invalid persisted dungeon status");
                }
                long revision = input.readLong();
                long remainingNanos = input.readLong();
                long expiresAtEpochMillis = input.readLong();
                if (remainingNanos < 0 || remainingNanos > Duration.ofHours(24).toNanos()
                        || expiresAtEpochMillis < 0) {
                    throw new IllegalArgumentException("Invalid persisted dungeon duration or expiry");
                }
                int eventCount = boundedCount(input.readInt(), 0, MAX_EVENTS_PER_RUN, "event");
                List<TransactionId> events = new ArrayList<>(eventCount);
                for (int event = 0; event < eventCount; event++) {
                    events.add(new TransactionId(readUuid(input)));
                }
                DungeonRunSnapshot snapshot = new DungeonRunSnapshot(
                        id, dungeonId, partyId, members, stageIndex, progress,
                        DungeonRunStatus.values()[statusOrdinal], revision, Duration.ofNanos(remainingNanos));
                runs.add(new PersistedDungeonRun(snapshot, events, expiresAtEpochMillis));
            }
            if (input.available() != 0) {
                throw new IllegalArgumentException("Trailing data in dungeon persistence payload");
            }
            return List.copyOf(runs);
        } catch (IOException | RuntimeException failure) {
            throw new IllegalArgumentException("Corrupt dungeon persistence payload", failure);
        }
    }

    private static int boundedCount(int value, int minimum, int maximum, String field) {
        if (value < minimum || value > maximum) {
            throw new IllegalArgumentException("Invalid persisted " + field + " count");
        }
        return value;
    }

    private static void writeUuid(DataOutputStream output, UUID value) throws IOException {
        output.writeLong(value.getMostSignificantBits());
        output.writeLong(value.getLeastSignificantBits());
    }

    private static UUID readUuid(DataInputStream input) throws IOException {
        return new UUID(input.readLong(), input.readLong());
    }
}
