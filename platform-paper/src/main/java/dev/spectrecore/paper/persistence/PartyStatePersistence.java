package dev.spectrecore.paper.persistence;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.social.PartyId;
import dev.spectrecore.api.social.PartySnapshot;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageMutation;
import dev.spectrecore.api.storage.StorageProvider;
import dev.spectrecore.api.storage.StorageValue;
import dev.spectrecore.social.DefaultPartyService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/** Versioned, bounded SQLite persistence for party identity and membership. Invites intentionally expire on restart. */
public final class PartyStatePersistence {
    private static final int MAGIC = 0x53435054;
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_PARTIES = 100_000;
    private static final int MAX_PAYLOAD_BYTES = 16 * 1024 * 1024;
    private static final StorageKey KEY = new StorageKey(
            NamespacedId.parse("spectre:social"), "parties");

    private PartyStatePersistence() {
    }

    public static CompletionStage<DefaultPartyService> load(StorageProvider storage) {
        Objects.requireNonNull(storage, "storage");
        return storage.read(KEY).thenApply(value -> {
            DefaultPartyService service = new DefaultPartyService();
            if (value.isEmpty()) {
                return service;
            }
            StorageValue stored = value.orElseThrow();
            if (stored.schemaVersion() != SCHEMA_VERSION) {
                throw new IllegalStateException("Unsupported persisted party schema: " + stored.schemaVersion());
            }
            service.restore(decode(stored.payload()));
            return service;
        });
    }

    public static CompletionStage<Void> save(StorageProvider storage, DefaultPartyService service) {
        Objects.requireNonNull(storage, "storage");
        Objects.requireNonNull(service, "service");
        final byte[] payload;
        try {
            payload = encode(service.snapshots());
        } catch (RuntimeException failure) {
            return java.util.concurrent.CompletableFuture.failedFuture(failure);
        }
        return storage.writeBatch(List.of(
                new StorageMutation.Upsert(KEY, new StorageValue(SCHEMA_VERSION, payload))));
    }

    static byte[] encode(List<PartySnapshot> parties) {
        Objects.requireNonNull(parties, "parties");
        if (parties.size() > MAX_PARTIES) {
            throw new IllegalArgumentException("Party count exceeds persistence limit");
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeInt(MAGIC);
                output.writeInt(SCHEMA_VERSION);
                output.writeInt(parties.size());
                for (PartySnapshot party : parties) {
                    output.writeLong(party.id().value().getMostSignificantBits());
                    output.writeLong(party.id().value().getLeastSignificantBits());
                    output.writeLong(party.leader().value().getMostSignificantBits());
                    output.writeLong(party.leader().value().getLeastSignificantBits());
                    output.writeLong(party.revision());
                    output.writeInt(party.members().size());
                    for (PlayerId member : party.members()) {
                        output.writeLong(member.value().getMostSignificantBits());
                        output.writeLong(member.value().getLeastSignificantBits());
                    }
                }
            }
            byte[] payload = bytes.toByteArray();
            if (payload.length > MAX_PAYLOAD_BYTES) {
                throw new IllegalArgumentException("Party persistence payload exceeds size limit");
            }
            return payload;
        } catch (IOException impossible) {
            throw new IllegalStateException("Could not encode party state", impossible);
        }
    }

    static List<PartySnapshot> decode(byte[] payload) {
        Objects.requireNonNull(payload, "payload");
        if (payload.length < 12 || payload.length > MAX_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("Invalid party persistence payload size");
        }
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
            if (input.readInt() != MAGIC || input.readInt() != SCHEMA_VERSION) {
                throw new IllegalArgumentException("Invalid party persistence header");
            }
            int count = input.readInt();
            if (count < 0 || count > MAX_PARTIES) {
                throw new IllegalArgumentException("Invalid persisted party count");
            }
            List<PartySnapshot> parties = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                PartyId partyId = new PartyId(readUuid(input));
                PlayerId leader = new PlayerId(readUuid(input));
                long revision = input.readLong();
                int memberCount = input.readInt();
                if (memberCount < 1 || memberCount > 32) {
                    throw new IllegalArgumentException("Invalid persisted party member count");
                }
                List<PlayerId> members = new ArrayList<>(memberCount);
                for (int member = 0; member < memberCount; member++) {
                    members.add(new PlayerId(readUuid(input)));
                }
                parties.add(new PartySnapshot(partyId, leader, members, revision));
            }
            if (input.available() != 0) {
                throw new IllegalArgumentException("Trailing data in party persistence payload");
            }
            return List.copyOf(parties);
        } catch (IOException | IllegalArgumentException failure) {
            throw new IllegalArgumentException("Corrupt party persistence payload", failure);
        }
    }

    private static UUID readUuid(DataInputStream input) throws IOException {
        return new UUID(input.readLong(), input.readLong());
    }
}
