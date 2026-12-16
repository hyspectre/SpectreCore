package dev.spectrecore.runtime.player;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.player.PlayerProfile;
import dev.spectrecore.api.player.PlayerProfileRepository;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageProvider;
import dev.spectrecore.api.storage.StorageValue;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.Optional;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Versioned binary profile codec backed by atomic storage compare-and-set. */
public final class DefaultPlayerProfileRepository implements PlayerProfileRepository {
    private static final int STORAGE_SCHEMA_VERSION = 1;
    private static final NamespacedId PROFILE_NAMESPACE =
            NamespacedId.parse("spectre:player.profile");

    private final StorageProvider storage;

    public DefaultPlayerProfileRepository(StorageProvider storage) {
        this.storage = Objects.requireNonNull(storage, "storage");
    }

    @Override
    public CompletionStage<Optional<PlayerProfile>> find(PlayerId playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return storage.read(key(playerId)).thenApply(value -> value.map(stored -> {
            PlayerProfile profile = decode(stored);
            if (!playerId.equals(profile.id())) {
                throw new IllegalStateException("Stored profile identity does not match its storage key");
            }
            return profile;
        }));
    }

    @Override
    public CompletionStage<PlayerProfile> save(PlayerProfile profile, long expectedRevision) {
        Objects.requireNonNull(profile, "profile");
        if (expectedRevision < -1) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("expectedRevision must be -1 or greater"));
        }
        StorageKey key = key(profile.id());
        return storage.read(key).thenCompose(existing -> {
            long currentRevision = -1;
            if (existing.isPresent()) {
                PlayerProfile current = decode(existing.orElseThrow());
                if (!profile.id().equals(current.id())) {
                    return CompletableFuture.failedFuture(
                            new IllegalStateException("Stored profile identity does not match its storage key"));
                }
                currentRevision = current.revision();
            }
            if (currentRevision != expectedRevision) {
                return CompletableFuture.failedFuture(new ProfileConflictException(
                        "Profile " + profile.id() + " expected revision " + expectedRevision
                                + " but found " + currentRevision));
            }

            final long nextRevision;
            try {
                nextRevision = Math.addExact(expectedRevision, 1);
            } catch (ArithmeticException failure) {
                return CompletableFuture.failedFuture(failure);
            }
            PlayerProfile updated = new PlayerProfile(
                    profile.id(), profile.lastKnownName(), profile.localeTag(),
                    profile.firstSeen(), profile.lastSeen(), nextRevision);
            StorageValue replacement = encode(updated);
            return storage.compareAndSet(key, existing, Optional.of(replacement))
                    .thenCompose(changed -> changed
                            ? CompletableFuture.completedFuture(updated)
                            : CompletableFuture.failedFuture(new ProfileConflictException(
                                    "Profile " + profile.id() + " changed during save")));
        });
    }

    private StorageKey key(PlayerId playerId) {
        return new StorageKey(PROFILE_NAMESPACE, playerId.toString());
    }

    private StorageValue encode(PlayerProfile profile) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                output.writeLong(profile.id().value().getMostSignificantBits());
                output.writeLong(profile.id().value().getLeastSignificantBits());
                output.writeUTF(profile.lastKnownName());
                output.writeUTF(profile.localeTag());
                output.writeLong(profile.firstSeen().getEpochSecond());
                output.writeInt(profile.firstSeen().getNano());
                output.writeLong(profile.lastSeen().getEpochSecond());
                output.writeInt(profile.lastSeen().getNano());
                output.writeLong(profile.revision());
            }
            return new StorageValue(STORAGE_SCHEMA_VERSION, bytes.toByteArray());
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode player profile", failure);
        }
    }

    private PlayerProfile decode(StorageValue value) {
        if (value.schemaVersion() != STORAGE_SCHEMA_VERSION) {
            throw new IllegalStateException("Unsupported player profile schema: " + value.schemaVersion());
        }
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(value.payload()))) {
            PlayerId id = new PlayerId(new java.util.UUID(input.readLong(), input.readLong()));
            String name = input.readUTF();
            String locale = input.readUTF();
            Instant firstSeen = Instant.ofEpochSecond(input.readLong(), input.readInt());
            Instant lastSeen = Instant.ofEpochSecond(input.readLong(), input.readInt());
            long revision = input.readLong();
            if (input.available() != 0) {
                throw new IllegalStateException("Player profile contains trailing bytes");
            }
            return new PlayerProfile(id, name, locale, firstSeen, lastSeen, revision);
        } catch (IOException | IllegalArgumentException failure) {
            throw new IllegalStateException("Could not decode player profile", failure);
        }
    }
}
