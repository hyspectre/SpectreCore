package dev.spectrecore.api.progression;

import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import java.util.concurrent.CompletionStage;

public interface ProgressionService {
    CompletionStage<ProgressionSnapshot> state(
            PlayerId playerId, ProgressionTrackDefinition track);

    CompletionStage<ProgressionResult> grant(
            PlayerId playerId,
            ProgressionTrackDefinition track,
            long experience,
            TransactionId transactionId);
}
