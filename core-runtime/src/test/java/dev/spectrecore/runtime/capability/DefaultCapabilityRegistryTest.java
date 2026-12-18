package dev.spectrecore.runtime.capability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.capability.CapabilityStatus;
import dev.spectrecore.api.id.NamespacedId;
import org.junit.jupiter.api.Test;

class DefaultCapabilityRegistryTest {
    @Test
    void publishesNewImmutableGenerations() {
        DefaultCapabilityRegistry registry = new DefaultCapabilityRegistry();
        NamespacedId mining = NamespacedId.parse("spectre:resource.mining");

        var first = registry.setStatus(mining, CapabilityStatus.AVAILABLE);
        var second = registry.setStatus(mining, CapabilityStatus.DEGRADED);
        var third = registry.remove(mining);

        assertEquals(1, first.generation());
        assertEquals(2, second.generation());
        assertEquals(3, third.generation());
        assertTrue(first.isAvailable(mining));
        assertEquals(CapabilityStatus.DEGRADED, second.statusOf(mining).orElseThrow());
        assertFalse(third.statuses().containsKey(mining));
    }
}
