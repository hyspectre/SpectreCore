package dev.spectrecore.api.adventure;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import java.util.concurrent.CompletionStage;

public interface QuestService {
    CompletionStage<QuestSnapshot> state(PlayerId playerId, QuestDefinition quest);

    CompletionStage<QuestProgressResult> recordProgress(
            PlayerId playerId,
            QuestDefinition quest,
            NamespacedId eventType,
            NamespacedId targetId,
            long amount,
            TransactionId transactionId);
}
