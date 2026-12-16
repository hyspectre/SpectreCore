package dev.spectrecore.api.player;

import dev.spectrecore.api.id.PlayerId;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/** Asynchronous player-profile repository with optimistic revision checks. */
public interface PlayerProfileRepository {
    CompletionStage<Optional<PlayerProfile>> find(PlayerId playerId);

    /** expectedRevision is -1 only when creating a profile that does not yet exist. */
    CompletionStage<PlayerProfile> save(PlayerProfile profile, long expectedRevision);
}
