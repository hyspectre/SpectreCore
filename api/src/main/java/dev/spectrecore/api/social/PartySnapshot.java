package dev.spectrecore.api.social;

import dev.spectrecore.api.id.PlayerId;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

public record PartySnapshot(PartyId id, PlayerId leader, List<PlayerId> members, long revision) {
    public PartySnapshot {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(leader, "leader");
        Objects.requireNonNull(members, "members");
        members = List.copyOf(members);
        if (members.isEmpty() || members.size() > 32 || !members.contains(leader)
                || new HashSet<>(members).size() != members.size() || revision < 0) {
            throw new IllegalArgumentException("Invalid party snapshot");
        }
    }
}
