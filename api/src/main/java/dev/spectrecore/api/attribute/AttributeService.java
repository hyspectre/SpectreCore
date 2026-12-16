package dev.spectrecore.api.attribute;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public interface AttributeService {
    double evaluate(AttributeSnapshot snapshot, NamespacedId attributeId);

    Map<NamespacedId, Double> evaluateAll(AttributeSnapshot snapshot);

    /**
     * Evaluates only the requested attributes. Implementations may override this
     * to aggregate modifiers in one pass; the default preserves compatibility.
     */
    default Map<NamespacedId, Double> evaluateMany(
            AttributeSnapshot snapshot, Collection<NamespacedId> attributeIds) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(attributeIds, "attributeIds");
        Map<NamespacedId, Double> result = new HashMap<>();
        for (NamespacedId id : attributeIds) {
            Objects.requireNonNull(id, "attribute id");
            result.put(id, evaluate(snapshot, id));
        }
        return Map.copyOf(result);
    }
}
