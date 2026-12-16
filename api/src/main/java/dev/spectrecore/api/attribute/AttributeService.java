package dev.spectrecore.api.attribute;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Map;

public interface AttributeService {
    double evaluate(AttributeSnapshot snapshot, NamespacedId attributeId);

    Map<NamespacedId, Double> evaluateAll(AttributeSnapshot snapshot);
}
