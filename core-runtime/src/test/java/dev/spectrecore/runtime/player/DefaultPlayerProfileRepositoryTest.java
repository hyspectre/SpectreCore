package dev.spectrecore.runtime.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.player.PlayerProfile;
import dev.spectrecore.storage.sqlite.SqliteStorageProvider;
import java.nio.file.Path;
import java.time.Instant;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DefaultPlayerProfileRepositoryTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void createsLoadsAndUpdatesProfilesWithRevisionChecks() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("profiles.db"), 64).toCompletableFuture().join();
        DefaultPlayerProfileRepository repository = new DefaultPlayerProfileRepository(storage);
        PlayerId id = PlayerId.create();
        Instant now = Instant.parse("2026-12-16T12:00:00Z");
        PlayerProfile initial = new PlayerProfile(id, "PlayerOne", "es-CL", now, now, 0);

        try {
            PlayerProfile created = repository.save(initial, -1).toCompletableFuture().join();
            assertEquals(0, created.revision());
            assertEquals(created, repository.find(id).toCompletableFuture().join().orElseThrow());

            PlayerProfile changed = new PlayerProfile(id, "PlayerTwo", "en-US", now, now.plusSeconds(60), 0);
            PlayerProfile saved = repository.save(changed, 0).toCompletableFuture().join();
            assertEquals(1, saved.revision());
            assertEquals("PlayerTwo", repository.find(id).toCompletableFuture().join().orElseThrow()
                    .lastKnownName());

            assertThrows(CompletionException.class,
                    () -> repository.save(initial, 0).toCompletableFuture().join());
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }

    @Test
    void concurrentSavesCannotOverwriteTheSameRevision() {
        SqliteStorageProvider storage = SqliteStorageProvider.open(
                temporaryDirectory.resolve("concurrent.db"), 64).toCompletableFuture().join();
        DefaultPlayerProfileRepository repository = new DefaultPlayerProfileRepository(storage);
        PlayerId id = PlayerId.create();
        Instant now = Instant.parse("2026-12-16T12:00:00Z");
        PlayerProfile initial = new PlayerProfile(id, "PlayerOne", "es-CL", now, now, 0);
        try {
            repository.save(initial, -1).toCompletableFuture().join();
            var first = repository.save(
                    new PlayerProfile(id, "First", "es-CL", now, now, 0), 0).toCompletableFuture();
            var second = repository.save(
                    new PlayerProfile(id, "Second", "es-CL", now, now, 0), 0).toCompletableFuture();

            int successes = 0;
            try {
                first.join();
                successes++;
            } catch (CompletionException expected) {
                assertTrue(expected.getCause() instanceof ProfileConflictException);
            }
            try {
                second.join();
                successes++;
            } catch (CompletionException expected) {
                assertTrue(expected.getCause() instanceof ProfileConflictException);
            }
            assertEquals(1, successes);
        } finally {
            storage.closeAsync().toCompletableFuture().join();
        }
    }
}
