package dev.spectrecore.api.cooldown;

import dev.spectrecore.api.id.PlayerId;
import java.time.Duration;

public interface CooldownService {
    CooldownResult acquire(CooldownKey key, Duration duration);

    Duration remaining(CooldownKey key);

    void clear(CooldownKey key);

    void clearPlayer(PlayerId playerId);
}
