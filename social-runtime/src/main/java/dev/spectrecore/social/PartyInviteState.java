package dev.spectrecore.social;

import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.social.PartyId;
import java.time.Duration;
import java.util.Objects;

/** Ephemeral invitation captured only for in-process rollback, never persisted. */
public record PartyInviteState(PlayerId target, PartyId partyId, PlayerId inviter, Duration remaining) {
    public PartyInviteState {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(partyId, "partyId");
        Objects.requireNonNull(inviter, "inviter");
        Objects.requireNonNull(remaining, "remaining");
        if (remaining.isNegative() || remaining.isZero()) {
            throw new IllegalArgumentException("Invite remaining duration must be positive");
        }
    }
}
