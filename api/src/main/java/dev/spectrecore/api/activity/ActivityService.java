package dev.spectrecore.api.activity;

import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import java.util.List;
import java.util.Optional;

public interface ActivityService {
    ActivityRunResult start(ActivityDefinition definition, List<PlayerId> participants);

    ActivityRunResult recordScore(
            ActivityRunId runId, PlayerId playerId, long delta, TransactionId eventId);

    ActivityRunResult finish(ActivityRunId runId);

    ActivityRunResult cancel(ActivityRunId runId);

    Optional<ActivityRunSnapshot> find(ActivityRunId runId);

    Optional<ActivityRunSnapshot> activeRunFor(PlayerId playerId);
}
