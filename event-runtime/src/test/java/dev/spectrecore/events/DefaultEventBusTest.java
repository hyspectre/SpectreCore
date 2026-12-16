package dev.spectrecore.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.spectrecore.api.event.DomainEvent;
import dev.spectrecore.api.event.Subscription;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DefaultEventBusTest {
    private record TestEvent(Instant occurredAt, String value) implements DomainEvent {
    }

    private record SpecializedEvent(Instant occurredAt, String value) implements DomainEvent {
    }

    @Test
    void publishesInRegistrationOrderAndSupportsSupertypeListeners() {
        DefaultEventBus bus = new DefaultEventBus((event, failure) -> {
            throw new AssertionError(failure);
        });
        List<String> received = new ArrayList<>();
        bus.subscribe(DomainEvent.class, ignored -> received.add("domain"));
        bus.subscribe(TestEvent.class, event -> received.add(event.value()));

        bus.publish(new TestEvent(Instant.EPOCH, "specific"));

        assertEquals(List.of("domain", "specific"), received);
    }

    @Test
    void closingSubscriptionStopsDelivery() {
        DefaultEventBus bus = new DefaultEventBus((event, failure) -> {
            throw new AssertionError(failure);
        });
        List<String> received = new ArrayList<>();
        Subscription subscription = bus.subscribe(TestEvent.class, event -> received.add(event.value()));

        subscription.close();
        bus.publish(new TestEvent(Instant.EPOCH, "ignored"));

        assertEquals(List.of(), received);
    }

    @Test
    void listenerFailureDoesNotPreventOtherListeners() {
        List<Throwable> failures = new ArrayList<>();
        DefaultEventBus bus = new DefaultEventBus((event, failure) -> failures.add(failure));
        List<String> received = new ArrayList<>();
        bus.subscribe(TestEvent.class, event -> {
            throw new IllegalStateException("broken listener");
        });
        bus.subscribe(TestEvent.class, event -> received.add(event.value()));

        bus.publish(new TestEvent(Instant.EPOCH, "delivered"));

        assertEquals(1, failures.size());
        assertEquals(List.of("delivered"), received);
    }

    @Test
    void rejectsNullArguments() {
        DefaultEventBus bus = new DefaultEventBus((event, failure) -> { });
        assertThrows(NullPointerException.class, () -> bus.publish(null));
        assertThrows(NullPointerException.class, () -> bus.subscribe(null, event -> { }));
        assertThrows(NullPointerException.class, () -> bus.subscribe(TestEvent.class, null));
    }
}
