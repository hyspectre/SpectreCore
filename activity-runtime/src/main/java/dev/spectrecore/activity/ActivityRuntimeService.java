package dev.spectrecore.activity;

import dev.spectrecore.api.activity.ActivityCatalog;
import dev.spectrecore.api.activity.ActivityCatalogSnapshot;
import dev.spectrecore.api.activity.ActivityDefinition;
import dev.spectrecore.api.activity.ActivityOperationStatus;
import dev.spectrecore.api.activity.ActivityReloadResult;
import dev.spectrecore.api.activity.ActivityRunId;
import dev.spectrecore.api.activity.ActivityRunResult;
import dev.spectrecore.api.activity.ActivityRunSnapshot;
import dev.spectrecore.api.activity.ActivityService;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.content.ContentSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

public final class ActivityRuntimeService implements ActivityCatalog {
    private static final NamespacedId ACTIVITY_TYPE = NamespacedId.parse("spectre:activity");

    private final ActivityDefinitionParser parser;
    private final ActivityService activities;
    private final AtomicReference<ActivityCatalogSnapshot> current =
            new AtomicReference<>(new ActivityCatalogSnapshot(0, Map.of()));

    public ActivityRuntimeService(ActivityDefinitionParser parser, ActivityService activities) {
        this.parser = Objects.requireNonNull(parser, "parser");
        this.activities = Objects.requireNonNull(activities, "activities");
    }

    @Override
    public ActivityCatalogSnapshot snapshot() {
        return current.get();
    }

    public ActivityReloadResult reload(ContentSnapshot content) {
        Objects.requireNonNull(content, "content");
        ActivityCatalogSnapshot previous = current.get();
        if (content.generation() <= previous.generation()) {
            return new ActivityReloadResult(false, previous,
                    List.of("Activity catalog cannot move backwards or reload the same generation"));
        }
        Map<NamespacedId, ActivityDefinition> definitions = new TreeMap<>();
        List<String> errors = new ArrayList<>();
        try {
            content.definitions().values().stream()
                    .filter(definition -> definition.type().equals(ACTIVITY_TYPE))
                    .forEach(definition -> definitions.put(definition.id(), parser.parse(definition)));
        } catch (RuntimeException failure) {
            errors.add(failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
        }
        if (!errors.isEmpty()) {
            return new ActivityReloadResult(false, previous, errors);
        }
        ActivityCatalogSnapshot candidate = new ActivityCatalogSnapshot(content.generation(), definitions);
        if (!current.compareAndSet(previous, candidate)) {
            return new ActivityReloadResult(false, current.get(),
                    List.of("Activity catalog changed during reload; candidate was not installed"));
        }
        return new ActivityReloadResult(true, candidate, List.of());
    }

    public ActivityRunResult start(NamespacedId activityId, List<PlayerId> participants) {
        ActivityDefinition definition = find(activityId).orElse(null);
        return definition == null
                ? new ActivityRunResult(ActivityOperationStatus.RUN_NOT_FOUND, Optional.empty())
                : activities.start(definition, participants);
    }

    public ActivityRunResult recordScore(
            ActivityRunId runId, PlayerId playerId, long delta, TransactionId eventId) {
        return activities.recordScore(runId, playerId, delta, eventId);
    }

    public ActivityRunResult finish(ActivityRunId runId) {
        return activities.finish(runId);
    }

    public ActivityRunResult cancel(ActivityRunId runId) {
        return activities.cancel(runId);
    }

    public Optional<ActivityRunSnapshot> find(ActivityRunId runId) {
        return activities.find(runId);
    }

    public Optional<ActivityRunSnapshot> activeRunFor(PlayerId playerId) {
        return activities.activeRunFor(playerId);
    }
}
