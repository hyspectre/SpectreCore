package dev.spectrecore.progression;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.progression.ProgressionCatalog;
import dev.spectrecore.api.progression.ProgressionCatalogSnapshot;
import dev.spectrecore.api.progression.ProgressionReloadResult;
import dev.spectrecore.api.progression.ProgressionResult;
import dev.spectrecore.api.progression.ProgressionService;
import dev.spectrecore.api.progression.ProgressionSnapshot;
import dev.spectrecore.api.progression.ProgressionTrackDefinition;
import dev.spectrecore.content.ContentSnapshot;
import dev.spectrecore.content.pack.ContentPackException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicReference;

/** Content-backed progression track catalog with persistent player-state delegation. */
public final class ProgressionRuntimeService implements ProgressionCatalog {
    private static final NamespacedId TRACK_TYPE =
            NamespacedId.parse("spectre:progression_track");

    private final ProgressionDefinitionParser parser;
    private final ProgressionService progression;
    private final AtomicReference<ProgressionCatalogSnapshot> current =
            new AtomicReference<>(new ProgressionCatalogSnapshot(0, Map.of()));

    public ProgressionRuntimeService(
            ProgressionDefinitionParser parser, ProgressionService progression) {
        this.parser = Objects.requireNonNull(parser, "parser");
        this.progression = Objects.requireNonNull(progression, "progression");
    }

    @Override
    public ProgressionCatalogSnapshot snapshot() {
        return current.get();
    }

    public ProgressionReloadResult reload(ContentSnapshot content) {
        Objects.requireNonNull(content, "content");
        ProgressionCatalogSnapshot previous = current.get();
        if (content.generation() <= previous.generation()) {
            return new ProgressionReloadResult(false, previous,
                    List.of("Progression catalog cannot move backwards or reload the same generation"));
        }
        Map<NamespacedId, ProgressionTrackDefinition> tracks = new TreeMap<>();
        List<String> errors = new ArrayList<>();
        try {
            content.definitions().values().stream()
                    .filter(definition -> definition.type().equals(TRACK_TYPE))
                    .forEach(definition -> tracks.put(definition.id(), parser.parse(definition)));
        } catch (RuntimeException failure) {
            errors.add(failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
        }
        if (!errors.isEmpty()) {
            return new ProgressionReloadResult(false, previous, errors);
        }
        ProgressionCatalogSnapshot candidate =
                new ProgressionCatalogSnapshot(content.generation(), tracks);
        if (!current.compareAndSet(previous, candidate)) {
            return new ProgressionReloadResult(false, current.get(),
                    List.of("Progression catalog changed during reload; candidate was not installed"));
        }
        return new ProgressionReloadResult(true, candidate, List.of());
    }

    public CompletionStage<ProgressionSnapshot> state(PlayerId playerId, NamespacedId trackId) {
        ProgressionTrackDefinition track = find(trackId).orElse(null);
        if (track == null) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Unknown progression track: " + trackId));
        }
        return progression.state(playerId, track);
    }

    public CompletionStage<ProgressionResult> grant(
            PlayerId playerId, NamespacedId trackId, long experience, TransactionId transactionId) {
        ProgressionTrackDefinition track = find(trackId).orElse(null);
        if (track == null) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Unknown progression track: " + trackId));
        }
        return progression.grant(playerId, track, experience, transactionId);
    }
}
