package dev.spectrecore.api.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class StorageValueTest {
    @Test
    void equalityAndHashCodeUsePayloadContents() {
        StorageValue first = new StorageValue(1, new byte[] {1, 2, 3});
        StorageValue second = new StorageValue(1, new byte[] {1, 2, 3});
        StorageValue differentVersion = new StorageValue(2, new byte[] {1, 2, 3});
        StorageValue differentPayload = new StorageValue(1, new byte[] {1, 2, 4});

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertNotEquals(first, differentVersion);
        assertNotEquals(first, differentPayload);
    }

    @Test
    void payloadIsDefensivelyCopied() {
        byte[] source = {4, 5, 6};
        StorageValue value = new StorageValue(1, source);
        source[0] = 0;

        byte[] returned = value.payload();
        returned[1] = 0;

        assertArrayEquals(new byte[] {4, 5, 6}, value.payload());
    }
}
