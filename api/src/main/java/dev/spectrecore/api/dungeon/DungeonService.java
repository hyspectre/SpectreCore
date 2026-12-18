package dev.spectrecore.api.dungeon;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.social.PartyId;
import dev.spectrecore.api.social.PartySnapshot;
import java.util.Optional;

public interface DungeonService {
    DungeonRunResult start(DungeonDefinition definition, PartySnapshot party);

    DungeonRunResult recordProgress(
            DungeonRunId runId, NamespacedId eventType, NamespacedId targetId,
            long amount, TransactionId eventId);

    DungeonRunResult extract(DungeonRunId runId);

    DungeonRunResult fail(DungeonRunId runId);

    Optional<DungeonRunSnapshot> find(DungeonRunId runId);

    Optional<DungeonRunSnapshot> activeRunForParty(PartyId partyId);
}
