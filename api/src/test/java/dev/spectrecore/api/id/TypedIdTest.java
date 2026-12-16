package dev.spectrecore.api.id;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class TypedIdTest {
    private static final UUID UUID_VALUE =
            UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

    @Test
    void playerIdRoundTrips() {
        PlayerId id = new PlayerId(UUID_VALUE);

        assertEquals(UUID_VALUE.toString(), id.toString());
        assertEquals(id, PlayerId.parse(id.toString()));
    }

    @Test
    void transactionIdRoundTrips() {
        TransactionId id = new TransactionId(UUID_VALUE);

        assertEquals(UUID_VALUE.toString(), id.toString());
        assertEquals(id, TransactionId.parse(id.toString()));
    }

    @Test
    void differentIdTypesNeverCompareEqual() {
        PlayerId playerId = new PlayerId(UUID_VALUE);
        TransactionId transactionId = new TransactionId(UUID_VALUE);

        assertNotEquals(playerId, transactionId);
    }

    @Test
    void nullAndMalformedValuesAreRejected() {
        assertThrows(NullPointerException.class, () -> new PlayerId(null));
        assertThrows(NullPointerException.class, () -> new TransactionId(null));
        assertThrows(IllegalArgumentException.class, () -> PlayerId.parse("not-a-uuid"));
        assertThrows(IllegalArgumentException.class, () -> TransactionId.parse("not-a-uuid"));
    }
}
