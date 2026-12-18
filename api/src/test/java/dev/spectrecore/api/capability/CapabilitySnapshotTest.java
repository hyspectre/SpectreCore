package dev.spectrecore.api.capability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CapabilitySnapshotTest {
    @Test
    void exposesAvailabilityWithoutPluginSpecificKnowledge() {
        NamespacedId mining = NamespacedId.parse("spectre:resource.mining");
        CapabilitySnapshot snapshot = new CapabilitySnapshot(
                3, Map.of(mining, CapabilityStatus.AVAILABLE));

        assertTrue(snapshot.isAvailable(mining));
        assertEquals(CapabilityStatus.AVAILABLE, snapshot.statusOf(mining).orElseThrow());
        assertFalse(snapshot.isAvailable(NamespacedId.parse("spectre:resource.fishing")));
    }

    @Test
    void snapshotIsDefensivelyCopiedAndImmutable() {
        NamespacedId mining = NamespacedId.parse("spectre:resource.mining");
        Map<NamespacedId, CapabilityStatus> source = new HashMap<>();
        source.put(mining, CapabilityStatus.AVAILABLE);
        CapabilitySnapshot snapshot = new CapabilitySnapshot(1, source);
        source.clear();

        assertTrue(snapshot.isAvailable(mining));
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.statuses().put(mining, CapabilityStatus.UNAVAILABLE));
    }

    @Test
    void rejectsInvalidSnapshotData() {
        assertThrows(IllegalArgumentException.class, () -> new CapabilitySnapshot(-1, Map.of()));
        assertThrows(NullPointerException.class, () -> new CapabilitySnapshot(0, null));
    }
}
