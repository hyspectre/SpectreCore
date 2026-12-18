package dev.spectrecore.paper.player;

import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.player.PlayerProfile;
import dev.spectrecore.api.player.PlayerProfileRepository;
import dev.spectrecore.runtime.player.ProfileConflictException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Loads and saves player profiles without blocking the Paper server thread. */
public final class PlayerProfileManager {
    private static final int MAX_CONFLICT_RETRIES = 3;

    private final JavaPlugin plugin;
    private final PlayerProfileRepository repository;
    private final ConcurrentMap<PlayerId, PlayerProfile> loaded = new ConcurrentHashMap<>();
    private final java.util.Set<CompletableFuture<?>> pending = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean stopping = new AtomicBoolean();

    public PlayerProfileManager(JavaPlugin plugin, PlayerProfileRepository repository) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    public void onJoin(Player player) {
        Objects.requireNonNull(player, "player");
        if (stopping.get()) {
            return;
        }
        PlayerId id = new PlayerId(player.getUniqueId());
        String name = player.getName();
        String locale = normalizeLocale(player.locale().toLanguageTag());
        CompletableFuture<PlayerProfile> operation =
                touch(id, name, locale, Instant.now(), 0).toCompletableFuture();
        track(operation);
        operation.whenComplete((profile, failure) -> {
            if (failure != null) {
                plugin.getLogger().severe("Could not load profile for " + id + ": " + rootCause(failure));
                return;
            }
            try {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!stopping.get() && player.isOnline()) {
                        loaded.put(id, profile);
                    }
                });
            } catch (RuntimeException schedulingFailure) {
                if (!stopping.get()) {
                    plugin.getLogger().warning("Could not publish loaded profile for " + id
                            + ": " + schedulingFailure.getMessage());
                }
            }
        });
    }

    public void onQuit(PlayerId playerId) {
        Objects.requireNonNull(playerId, "playerId");
        if (stopping.get()) {
            return;
        }
        PlayerProfile profile = loaded.remove(playerId);
        if (profile != null) {
            CompletableFuture<PlayerProfile> operation =
                    touch(profile.id(), profile.lastKnownName(), profile.localeTag(), Instant.now(), 0)
                            .toCompletableFuture();
            track(operation);
            operation.whenComplete((saved, failure) -> {
                if (failure != null) {
                    plugin.getLogger().severe("Could not save profile for " + playerId + ": " + rootCause(failure));
                }
            });
        }
    }

    public Optional<PlayerProfile> loaded(PlayerId playerId) {
        return Optional.ofNullable(loaded.get(Objects.requireNonNull(playerId, "playerId")));
    }

    public int loadedCount() {
        return loaded.size();
    }

    /** Stops accepting joins, saves loaded profiles, and waits for all queued profile I/O. */
    public CompletionStage<Void> flush() {
        stopping.set(true);
        Instant now = Instant.now();
        loaded.forEach((id, profile) -> {
            if (loaded.remove(id, profile)) {
                track(touch(profile.id(), profile.lastKnownName(), profile.localeTag(), now, 0)
                        .toCompletableFuture());
            }
        });
        List<CompletableFuture<?>> operations = new ArrayList<>(pending);
        return CompletableFuture.allOf(operations.toArray(CompletableFuture[]::new));
    }

    private CompletionStage<PlayerProfile> touch(
            PlayerId id, String name, String locale, Instant now, int attempt) {
        return repository.find(id).thenCompose(existing -> {
            long expectedRevision = existing.map(PlayerProfile::revision).orElse(-1L);
            Instant firstSeen = existing.map(PlayerProfile::firstSeen).orElse(now);
            PlayerProfile candidate = new PlayerProfile(
                    id, name, locale, firstSeen, now, Math.max(0, expectedRevision));
            return repository.save(candidate, expectedRevision).exceptionallyCompose(failure -> {
                Throwable cause = unwrap(failure);
                if (cause instanceof ProfileConflictException && attempt < MAX_CONFLICT_RETRIES) {
                    return touch(id, name, locale, Instant.now(), attempt + 1);
                }
                return CompletableFuture.failedFuture(cause);
            });
        });
    }

    private void track(CompletableFuture<?> operation) {
        pending.add(operation);
        operation.whenComplete((ignored, failure) -> pending.remove(operation));
    }

    private String normalizeLocale(String locale) {
        String normalized = Objects.requireNonNull(locale, "locale").replace('_', '-');
        return normalized.matches("[A-Za-z0-9-]{2,64}") ? normalized : "en";
    }

    private Throwable unwrap(Throwable failure) {
        Throwable current = failure;
        while ((current instanceof java.util.concurrent.CompletionException
                || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private String rootCause(Throwable failure) {
        Throwable cause = unwrap(failure);
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }
}
