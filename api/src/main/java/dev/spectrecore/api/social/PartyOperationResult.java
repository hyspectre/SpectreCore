package dev.spectrecore.api.social;

import java.util.Objects;
import java.util.Optional;

public record PartyOperationResult(
        PartyOperationStatus status, Optional<PartySnapshot> party) {
    public PartyOperationResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(party, "party");
    }
}
