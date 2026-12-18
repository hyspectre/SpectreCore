package dev.spectrecore.api.adventure;

import java.util.Objects;

public record QuestProgressResult(QuestProgressStatus status, QuestSnapshot snapshot) {
    public QuestProgressResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(snapshot, "snapshot");
    }
}
