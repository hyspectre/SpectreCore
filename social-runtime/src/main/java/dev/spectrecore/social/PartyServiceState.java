package dev.spectrecore.social;

import dev.spectrecore.api.social.PartySnapshot;
import java.util.List;
import java.util.Objects;

/** Full in-memory rollback point; invitations remain intentionally ephemeral across restarts. */
public record PartyServiceState(List<PartySnapshot> parties, List<PartyInviteState> invites) {
    public PartyServiceState {
        Objects.requireNonNull(parties, "parties");
        Objects.requireNonNull(invites, "invites");
        parties = List.copyOf(parties);
        invites = List.copyOf(invites);
    }
}
