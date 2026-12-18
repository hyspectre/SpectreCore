package dev.spectrecore.adventure;

import dev.spectrecore.api.adventure.QuestCatalog;
import dev.spectrecore.api.adventure.QuestCatalogSnapshot;
import dev.spectrecore.api.adventure.QuestDefinition;
import dev.spectrecore.api.adventure.QuestProgressResult;
import dev.spectrecore.api.adventure.QuestReloadResult;
import dev.spectrecore.api.adventure.QuestService;
import dev.spectrecore.api.adventure.QuestSnapshot;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.content.ContentSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicReference;

/** Content-backed quest catalog and persistent progress facade. */
public final class AdventureRuntimeService implements QuestCatalog {
    private static final NamespacedId QUEST_TYPE = NamespacedId.parse("spectre:quest");

    private final QuestDefinitionParser parser;
    private final QuestService quests;
    private final AtomicReference<QuestCatalogSnapshot> current =
            new AtomicReference<>(new QuestCatalogSnapshot(0, Map.of()));

    public AdventureRuntimeService(QuestDefinitionParser parser, QuestService quests) {
        this.parser = Objects.requireNonNull(parser, "parser");
        this.quests = Objects.requireNonNull(quests, "quests");
    }

    @Override
    public QuestCatalogSnapshot snapshot() {
        return current.get();
    }

    public QuestReloadResult reload(ContentSnapshot content) {
        Objects.requireNonNull(content, "content");
        QuestCatalogSnapshot previous = current.get();
        if (content.generation() <= previous.generation()) {
            return new QuestReloadResult(false, previous,
                    List.of("Quest catalog cannot move backwards or reload the same generation"));
        }
        Map<NamespacedId, QuestDefinition> definitions = new TreeMap<>();
        List<String> errors = new ArrayList<>();
        try {
            content.definitions().values().stream()
                    .filter(definition -> definition.type().equals(QUEST_TYPE))
                    .forEach(definition -> definitions.put(definition.id(), parser.parse(definition)));
        } catch (RuntimeException failure) {
            errors.add(failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
        }
        if (!errors.isEmpty()) {
            return new QuestReloadResult(false, previous, errors);
        }
        QuestCatalogSnapshot candidate = new QuestCatalogSnapshot(content.generation(), definitions);
        if (!current.compareAndSet(previous, candidate)) {
            return new QuestReloadResult(false, current.get(),
                    List.of("Quest catalog changed during reload; candidate was not installed"));
        }
        return new QuestReloadResult(true, candidate, List.of());
    }

    public CompletionStage<QuestSnapshot> state(PlayerId playerId, NamespacedId questId) {
        QuestDefinition quest = find(questId).orElse(null);
        if (quest == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Unknown quest: " + questId));
        }
        return quests.state(playerId, quest);
    }

    public CompletionStage<QuestProgressResult> recordProgress(
            PlayerId playerId, NamespacedId questId, NamespacedId eventType,
            NamespacedId targetId, long amount, TransactionId transactionId) {
        QuestDefinition quest = find(questId).orElse(null);
        if (quest == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Unknown quest: " + questId));
        }
        return quests.recordProgress(playerId, quest, eventType, targetId, amount, transactionId);
    }
}
