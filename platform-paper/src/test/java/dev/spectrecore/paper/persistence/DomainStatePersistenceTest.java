package dev.spectrecore.paper.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.dungeon.DungeonRunId;
import dev.spectrecore.api.dungeon.DungeonRunSnapshot;
import dev.spectrecore.api.dungeon.DungeonRunStatus;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.social.PartyId;
import dev.spectrecore.api.social.PartySnapshot;
import dev.spectrecore.dungeon.PersistedDungeonRun;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DomainStatePersistenceTest {
    @Test
    void partyCodecRoundTripsStableMembership() {
        PlayerId leader = new PlayerId(UUID.randomUUID());
        PlayerId member = new PlayerId(UUID.randomUUID());
        PartySnapshot party = new PartySnapshot(
                PartyId.create(), leader, List.of(leader, member), 7);

        assertEquals(List.of(party), PartyStatePersistence.decode(
                PartyStatePersistence.encode(List.of(party))));
    }

    @Test
    void partyCodecRejectsTruncatedPayload() {
        assertThrows(IllegalArgumentException.class,
                () -> PartyStatePersistence.decode(new byte[] {1, 2, 3}));
    }

    @Test
    void dungeonCodecRoundTripsProgressAndEventHistory() {
        TransactionId event = TransactionId.create();
        DungeonRunSnapshot snapshot = new DungeonRunSnapshot(
                DungeonRunId.create(), NamespacedId.parse("demo:crypt"), PartyId.create(),
                List.of(new PlayerId(UUID.randomUUID()), new PlayerId(UUID.randomUUID())),
                1, Map.of(NamespacedId.parse("demo:seal"), 2L),
                DungeonRunStatus.ACTIVE, 4, Duration.ofMinutes(7));
        PersistedDungeonRun run = new PersistedDungeonRun(snapshot, List.of(event));

        assertEquals(List.of(run), DungeonStatePersistence.decode(
                DungeonStatePersistence.encode(List.of(run))));
    }

    @Test
    void dungeonCodecRejectsCorruptHeader() {
        assertThrows(IllegalArgumentException.class,
                () -> DungeonStatePersistence.decode(new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}));
    }
}
