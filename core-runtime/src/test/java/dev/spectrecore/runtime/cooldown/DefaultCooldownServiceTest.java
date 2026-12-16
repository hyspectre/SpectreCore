package dev.spectrecore.runtime.cooldown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.cooldown.CooldownKey;
import dev.spectrecore.api.cooldown.CooldownStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class DefaultCooldownServiceTest {
    @Test
    void acquiresExpiresAndReacquiresUsingMonotonicTime() {
        AtomicLong clock = new AtomicLong(100);
        DefaultCooldownService service = new DefaultCooldownService(100, clock::get);
        CooldownKey key = new CooldownKey(
                new PlayerId(UUID.randomUUID()), NamespacedId.parse("demo:mine"));

        assertEquals(CooldownStatus.ACQUIRED, service.acquire(key, Duration.ofSeconds(5)).status());
        assertEquals(Duration.ofSeconds(5), service.remaining(key));
        assertEquals(CooldownStatus.ACTIVE, service.acquire(key, Duration.ofSeconds(8)).status());
        clock.addAndGet(Duration.ofSeconds(5).toNanos());
        assertEquals(Duration.ZERO, service.remaining(key));
        assertTrue(service.acquire(key, Duration.ofSeconds(2)).acquired());
    }

    @Test
    void enforcesCapacityAndReclaimsExpiredEntries() {
        AtomicLong clock = new AtomicLong();
        DefaultCooldownService service = new DefaultCooldownService(1, clock::get);
        PlayerId player = new PlayerId(UUID.randomUUID());
        CooldownKey first = new CooldownKey(player, NamespacedId.parse("demo:first"));
        CooldownKey second = new CooldownKey(player, NamespacedId.parse("demo:second"));

        assertTrue(service.acquire(first, Duration.ofSeconds(1)).acquired());
        assertEquals(CooldownStatus.CAPACITY_REACHED,
                service.acquire(second, Duration.ofSeconds(1)).status());
        clock.addAndGet(Duration.ofSeconds(1).toNanos());
        assertTrue(service.acquire(second, Duration.ofSeconds(1)).acquired());
    }

    @Test
    void clearsOneKeyOrAllPlayerCooldowns() {
        DefaultCooldownService service = new DefaultCooldownService();
        PlayerId player = new PlayerId(UUID.randomUUID());
        CooldownKey first = new CooldownKey(player, NamespacedId.parse("demo:first"));
        CooldownKey second = new CooldownKey(player, NamespacedId.parse("demo:second"));
        service.acquire(first, Duration.ofSeconds(10));
        service.acquire(second, Duration.ofSeconds(10));

        service.clear(first);
        assertEquals(Duration.ZERO, service.remaining(first));
        service.clearPlayer(player);
        assertEquals(Duration.ZERO, service.remaining(second));
    }

    @Test
    void rejectsNegativeAndUnboundedDurations() {
        DefaultCooldownService service = new DefaultCooldownService();
        CooldownKey key = new CooldownKey(
                new PlayerId(UUID.randomUUID()), NamespacedId.parse("demo:test"));
        assertThrows(IllegalArgumentException.class, () -> service.acquire(key, Duration.ofSeconds(-1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.acquire(key, Duration.ofSeconds(Long.MAX_VALUE)));
    }
}
