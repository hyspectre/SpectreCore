package dev.spectrecore.api.social;

import dev.spectrecore.api.id.PlayerId;
import java.time.Duration;
import java.util.Objects;

public record PartyInviteSnapshot(PartyId partyId, PlayerId inviter, Duration remaining) {
    public PartyInviteSnapshot {
        Objects.requireNonNull(partyId, "partyId");
        Objects.requireNonNull(inviter, "inviter");
        Objects.requireNonNull(remaining, "remaining");
        if (remaining.isNegative() || remaining.isZero()) {
            throw new IllegalArgumentException("Invite remaining duration must be positive");
        }
    }
}
