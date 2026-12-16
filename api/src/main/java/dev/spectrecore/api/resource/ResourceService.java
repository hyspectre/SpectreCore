package dev.spectrecore.api.resource;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.item.ItemInstance;
import java.util.Optional;

public interface ResourceService {
    ResourceActionResult gather(PlayerId playerId, NamespacedId resourceId, Optional<ItemInstance> tool);
}
