package dev.spectrecore.api.dungeon;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.social.PartySnapshot;
import java.util.Optional;

public interface DungeonService {
    DungeonRunResult start(DungeonDefinition definition, PartySnapshot party);

    DungeonRunResult recordProgress(
            DungeonRunId runId, NamespacedId eventType, NamespacedId targetId, long amount);

    DungeonRunResult extract(DungeonRunId runId);

    DungeonRunResult fail(DungeonRunId runId);

    Optional<DungeonRunSnapshot> find(DungeonRunId runId);

    Optional<DungeonRunSnapshot> activeRunForParty(dev.spectrecore.api.social.PartyId partyId);
}
