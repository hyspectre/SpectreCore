package dev.spectrecore.social;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.social.PartyOperationStatus;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class DefaultPartyServiceTest {
    @Test
    void createsInvitesAcceptsAndTransfersLeadership() {
        DefaultPartyService service = new DefaultPartyService(3);
        PlayerId leader = new PlayerId(UUID.randomUUID());
        PlayerId member = new PlayerId(UUID.randomUUID());
        PlayerId nextLeader = new PlayerId(UUID.randomUUID());

        var created = service.create(leader);
        assertEquals(PartyOperationStatus.SUCCESS, created.status());
        var partyId = created.party().orElseThrow().id();
        assertEquals(PartyOperationStatus.SUCCESS, service.invite(leader, member).status());
        assertEquals(PartyOperationStatus.SUCCESS, service.accept(member, partyId).status());
        assertEquals(PartyOperationStatus.SUCCESS, service.invite(leader, nextLeader).status());
        assertEquals(PartyOperationStatus.SUCCESS, service.accept(nextLeader, partyId).status());

        var afterLeave = service.leave(leader);
        assertEquals(member, afterLeave.party().orElseThrow().leader());
        assertEquals(2, afterLeave.party().orElseThrow().members().size());
    }

    @Test
    void enforcesLeaderPermissionsAndDisbanding() {
        DefaultPartyService service = new DefaultPartyService(2);
        PlayerId leader = new PlayerId(UUID.randomUUID());
        PlayerId member = new PlayerId(UUID.randomUUID());
        var party = service.create(leader).party().orElseThrow();
        service.invite(leader, member);
        service.accept(member, party.id());

        assertEquals(PartyOperationStatus.NOT_LEADER, service.invite(member,
                new PlayerId(UUID.randomUUID())).status());
        assertEquals(PartyOperationStatus.SUCCESS, service.disband(leader).status());
        assertTrue(service.partyOf(leader).isEmpty());
        assertTrue(service.partyOf(member).isEmpty());
    }

    @Test
    void rollbackRestoresInvitationConsumedByFailedMembershipCommit() {
        DefaultPartyService service = new DefaultPartyService(4);
        PlayerId leader = new PlayerId(UUID.randomUUID());
        PlayerId target = new PlayerId(UUID.randomUUID());
        var party = service.create(leader).party().orElseThrow();
        service.invite(leader, target);
        var before = service.backupState();

        service.accept(target, party.id());
        service.restoreState(before);

        assertEquals(1, service.invites(target).size());
        assertTrue(service.partyOf(target).isEmpty());
    }

    @Test
    void restoresStablePartyIdentityLeadershipAndMembership() {
        DefaultPartyService original = new DefaultPartyService(4);
        PlayerId leader = new PlayerId(UUID.randomUUID());
        PlayerId member = new PlayerId(UUID.randomUUID());
        var created = original.create(leader).party().orElseThrow();
        original.invite(leader, member);
        original.accept(member, created.id());
        var expected = original.partyOf(member).orElseThrow();

        DefaultPartyService restored = new DefaultPartyService(4);
        restored.restore(original.snapshots());

        assertEquals(expected, restored.partyOf(leader).orElseThrow());
        assertEquals(expected, restored.partyOf(member).orElseThrow());
        assertTrue(restored.invites(member).isEmpty());
    }

    @Test
    void rejectsConflictingRestoreWithoutDestroyingExistingState() {
        DefaultPartyService service = new DefaultPartyService(4);
        PlayerId leader = new PlayerId(UUID.randomUUID());
        var existing = service.create(leader).party().orElseThrow();
        PlayerId shared = new PlayerId(UUID.randomUUID());
        var first = new dev.spectrecore.api.social.PartySnapshot(
                dev.spectrecore.api.social.PartyId.create(), shared, java.util.List.of(shared), 0);
        var second = new dev.spectrecore.api.social.PartySnapshot(
                dev.spectrecore.api.social.PartyId.create(), shared, java.util.List.of(shared), 0);

        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> service.restore(java.util.List.of(first, second)));
        assertEquals(existing, service.partyOf(leader).orElseThrow());
    }

    @Test
    void expiresInvitesUsingMonotonicTime() {
        AtomicLong clock = new AtomicLong();
        DefaultPartyService service = new DefaultPartyService(4, clock::get);
        PlayerId leader = new PlayerId(UUID.randomUUID());
        PlayerId target = new PlayerId(UUID.randomUUID());
        var party = service.create(leader).party().orElseThrow();
        service.invite(leader, target);
        assertEquals(1, service.invites(target).size());

        clock.addAndGet(Duration.ofMinutes(2).toNanos());
        assertTrue(service.invites(target).isEmpty());
        assertEquals(PartyOperationStatus.INVITE_NOT_FOUND, service.accept(target, party.id()).status());
        assertFalse(service.partyOf(target).isPresent());
    }
}
