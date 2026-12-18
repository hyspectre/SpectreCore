package dev.spectrecore.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ResultTest {
    @Test
    void mapsSuccessValues() {
        Result<Integer, String> result = Result.<Integer, String>success(4).map(value -> value * 2);
        assertTrue(result.isSuccess());
        assertEquals(8, ((Result.Success<Integer, String>) result).value());
    }

    @Test
    void preservesFailureWhenMapping() {
        Result<Integer, String> result = Result.<Integer, String>failure("unavailable").map(value -> value * 2);
        assertFalse(result.isSuccess());
        assertEquals("unavailable", ((Result.Failure<Integer, String>) result).error());
    }

    @Test
    void rejectsNullMapperAndNullMappedValue() {
        Result<Integer, String> success = Result.success(1);
        assertThrows(NullPointerException.class, () -> success.map(null));
        assertThrows(NullPointerException.class, () -> success.map(ignored -> null));
    }

    @Test
    void failureDoesNotInvokeMapper() {
        Result<Integer, String> failure = Result.failure("offline");
        Result<Integer, String> mapped = failure.<Integer>map(
                ignored -> { throw new AssertionError("mapper must not run"); });
        assertEquals("offline", ((Result.Failure<Integer, String>) mapped).error());
    }
}
