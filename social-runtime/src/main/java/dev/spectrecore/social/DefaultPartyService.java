package dev.spectrecore.social;

import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.social.PartyId;
import dev.spectrecore.api.social.PartyInviteSnapshot;
import dev.spectrecore.api.social.PartyOperationResult;
import dev.spectrecore.api.social.PartyOperationStatus;
import dev.spectrecore.api.social.PartyService;
import dev.spectrecore.api.social.PartySnapshot;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;

/** Bounded, thread-safe party membership and expiring invite service. */
public final class DefaultPartyService implements PartyService {
    private static final long INVITE_DURATION_NANOS = Duration.ofMinutes(2).toNanos();
    private static final int MAX_PARTIES = 100_000;
    private static final int MAX_INVITES_PER_PLAYER = 16;
    private static final int MAX_INVITES_PER_PARTY = 256;

    private static final class MutableParty {
        private final PartyId id;
        private PlayerId leader;
        private final LinkedHashSet<PlayerId> members = new LinkedHashSet<>();
        private long revision;

        private MutableParty(PartyId id, PlayerId leader) {
            this.id = id;
            this.leader = leader;
            members.add(leader);
        }

        private PartySnapshot snapshot() {
            return new PartySnapshot(id, leader, List.copyOf(members), revision);
        }
    }

    private record Invite(PlayerId inviter, long expiresAtNanos) {
    }

    private final Map<PartyId, MutableParty> parties = new HashMap<>();
    private final Map<PlayerId, PartyId> membership = new HashMap<>();
    private final Map<PlayerId, Map<PartyId, Invite>> invitesByTarget = new HashMap<>();
    private final Map<PartyId, Set<PlayerId>> inviteTargets = new HashMap<>();
    private final LongSupplier nanoTime;
    private final int maximumMembers;

    public DefaultPartyService(int maximumMembers, LongSupplier nanoTime) {
        if (maximumMembers < 2 || maximumMembers > 32) {
            throw new IllegalArgumentException("maximumMembers must be between 2 and 32");
        }
        this.maximumMembers = maximumMembers;
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    public DefaultPartyService(int maximumMembers) {
        this(maximumMembers, System::nanoTime);
    }

    public DefaultPartyService() {
        this(8, System::nanoTime);
    }

    @Override
    public synchronized PartyOperationResult create(PlayerId leader) {
        Objects.requireNonNull(leader, "leader");
        PartyId existingId = membership.get(leader);
        if (existingId != null) {
            return result(PartyOperationStatus.ALREADY_IN_PARTY, parties.get(existingId));
        }
        if (parties.size() >= MAX_PARTIES) {
            return result(PartyOperationStatus.PARTY_LIMIT_REACHED, null);
        }
        MutableParty party = new MutableParty(PartyId.create(), leader);
        parties.put(party.id, party);
        membership.put(leader, party.id);
        return result(PartyOperationStatus.SUCCESS, party);
    }

    @Override
    public synchronized PartyOperationResult invite(PlayerId actor, PlayerId target) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(target, "target");
        if (actor.equals(target)) {
            return result(PartyOperationStatus.CANNOT_INVITE_SELF, partyFor(actor));
        }
        MutableParty party = partyFor(actor);
        if (party == null) {
            return result(PartyOperationStatus.NOT_IN_PARTY, null);
        }
        if (!party.leader.equals(actor)) {
            return result(PartyOperationStatus.NOT_LEADER, party);
        }
        if (membership.containsKey(target)) {
            return result(PartyOperationStatus.TARGET_IN_PARTY, party);
        }
        if (party.members.size() >= maximumMembers) {
            return result(PartyOperationStatus.PARTY_FULL, party);
        }

        long now = nanoTime.getAsLong();
        expireInvites(target, now);
        Map<PartyId, Invite> targetInvites =
                invitesByTarget.computeIfAbsent(target, ignored -> new LinkedHashMap<>());
        boolean existing = targetInvites.containsKey(party.id);
        if (!existing && targetInvites.size() >= MAX_INVITES_PER_PLAYER) {
            return result(PartyOperationStatus.INVITE_LIMIT_REACHED, party);
        }
        Set<PlayerId> targets = inviteTargets.computeIfAbsent(party.id, ignored -> new HashSet<>());
        if (!existing && targets.size() >= MAX_INVITES_PER_PARTY) {
            return result(PartyOperationStatus.INVITE_LIMIT_REACHED, party);
        }
        targetInvites.put(party.id, new Invite(actor, now + INVITE_DURATION_NANOS));
        targets.add(target);
        return result(PartyOperationStatus.SUCCESS, party);
    }

    @Override
    public synchronized PartyOperationResult accept(PlayerId target, PartyId partyId) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(partyId, "partyId");
        PartyId currentId = membership.get(target);
        if (currentId != null) {
            return result(PartyOperationStatus.ALREADY_IN_PARTY, parties.get(currentId));
        }
        long now = nanoTime.getAsLong();
        expireInvites(target, now);
        Map<PartyId, Invite> targetInvites = invitesByTarget.get(target);
        Invite invite = targetInvites == null ? null : targetInvites.get(partyId);
        if (invite == null) {
            return result(PartyOperationStatus.INVITE_NOT_FOUND, null);
        }
        MutableParty party = parties.get(partyId);
        if (party == null) {
            removeInvite(target, partyId);
            return result(PartyOperationStatus.INVITE_NOT_FOUND, null);
        }
        if (party.members.size() >= maximumMembers) {
            return result(PartyOperationStatus.PARTY_FULL, party);
        }

        party.members.add(target);
        party.revision++;
        membership.put(target, party.id);
        clearInvitesForTarget(target);
        return result(PartyOperationStatus.SUCCESS, party);
    }

    @Override
    public synchronized PartyOperationResult leave(PlayerId player) {
        Objects.requireNonNull(player, "player");
        MutableParty party = partyFor(player);
        if (party == null) {
            return result(PartyOperationStatus.NOT_IN_PARTY, null);
        }
        party.members.remove(player);
        membership.remove(player);
        party.revision++;
        if (party.members.isEmpty()) {
            removeParty(party);
            return result(PartyOperationStatus.SUCCESS, null);
        }
        if (party.leader.equals(player)) {
            party.leader = party.members.iterator().next();
        }
        return result(PartyOperationStatus.SUCCESS, party);
    }

    @Override
    public synchronized PartyOperationResult kick(PlayerId actor, PlayerId target) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(target, "target");
        MutableParty party = partyFor(actor);
        if (party == null) {
            return result(PartyOperationStatus.NOT_IN_PARTY, null);
        }
        if (!party.leader.equals(actor)) {
            return result(PartyOperationStatus.NOT_LEADER, party);
        }
        if (actor.equals(target) || !party.members.remove(target)) {
            return result(PartyOperationStatus.NOT_IN_PARTY, party);
        }
        membership.remove(target);
        clearInvitesForTarget(target);
        party.revision++;
        return result(PartyOperationStatus.SUCCESS, party);
    }

    @Override
    public synchronized PartyOperationResult disband(PlayerId actor) {
        Objects.requireNonNull(actor, "actor");
        MutableParty party = partyFor(actor);
        if (party == null) {
            return result(PartyOperationStatus.NOT_IN_PARTY, null);
        }
        if (!party.leader.equals(actor)) {
            return result(PartyOperationStatus.NOT_LEADER, party);
        }
        removeParty(party);
        return result(PartyOperationStatus.SUCCESS, null);
    }

    /** Captures party membership and live invitations for exact in-process rollback. */
    public synchronized PartyServiceState backupState() {
        long now = nanoTime.getAsLong();
        for (PlayerId target : List.copyOf(invitesByTarget.keySet())) {
            expireInvites(target, now);
        }
        List<PartyInviteState> inviteStates = new ArrayList<>();
        invitesByTarget.forEach((target, targetInvites) -> targetInvites.forEach((partyId, invite) -> {
            long remaining = invite.expiresAtNanos() - now;
            if (remaining > 0) {
                inviteStates.add(new PartyInviteState(
                        target, partyId, invite.inviter(), Duration.ofNanos(remaining)));
            }
        }));
        inviteStates.sort((left, right) -> {
            int targetOrder = left.target().compareTo(right.target());
            return targetOrder != 0 ? targetOrder : left.partyId().compareTo(right.partyId());
        });
        return new PartyServiceState(snapshots(), inviteStates);
    }

    /** Restores an in-process rollback point, including unexpired invitations. */
    public synchronized void restoreState(PartyServiceState state) {
        Objects.requireNonNull(state, "state");
        restore(state.parties());
        long now = nanoTime.getAsLong();
        for (PartyInviteState saved : state.invites()) {
            MutableParty party = parties.get(saved.partyId());
            if (party == null || membership.containsKey(saved.target())
                    || !party.members.contains(saved.inviter())) {
                continue;
            }
            Map<PartyId, Invite> targetInvites =
                    invitesByTarget.computeIfAbsent(saved.target(), ignored -> new LinkedHashMap<>());
            Set<PlayerId> targets = inviteTargets.computeIfAbsent(saved.partyId(), ignored -> new HashSet<>());
            if ((!targetInvites.containsKey(saved.partyId())
                        && targetInvites.size() >= MAX_INVITES_PER_PLAYER)
                    || (!targetInvites.containsKey(saved.partyId()) && targets.size() >= MAX_INVITES_PER_PARTY)) {
                continue;
            }
            long remaining;
            try {
                remaining = saved.remaining().toNanos();
            } catch (ArithmeticException overflow) {
                continue;
            }
            if (remaining <= 0 || remaining > INVITE_DURATION_NANOS) {
                continue;
            }
            targetInvites.put(saved.partyId(), new Invite(saved.inviter(), now + remaining));
            targets.add(saved.target());
        }
    }

    /** Returns a stable, deterministic snapshot of all parties for persistence. */
    public synchronized List<PartySnapshot> snapshots() {
        return parties.values().stream()
                .map(MutableParty::snapshot)
                .sorted((left, right) -> left.id().compareTo(right.id()))
                .toList();
    }

    /**
     * Restores party membership atomically. Invitations are intentionally ephemeral and are not restored.
     * Invalid or conflicting snapshots are rejected without changing the current service state.
     */
    public synchronized void restore(List<PartySnapshot> snapshots) {
        Objects.requireNonNull(snapshots, "snapshots");
        if (snapshots.size() > MAX_PARTIES) {
            throw new IllegalArgumentException("Persisted party count exceeds supported limit");
        }
        Map<PartyId, MutableParty> restoredParties = new HashMap<>();
        Map<PlayerId, PartyId> restoredMembership = new HashMap<>();
        for (PartySnapshot snapshot : snapshots) {
            Objects.requireNonNull(snapshot, "party snapshot");
            if (snapshot.members().size() > maximumMembers) {
                throw new IllegalArgumentException("Persisted party exceeds configured member limit");
            }
            MutableParty party = new MutableParty(snapshot.id(), snapshot.leader());
            party.members.clear();
            party.members.addAll(snapshot.members());
            party.revision = snapshot.revision();
            if (restoredParties.putIfAbsent(party.id, party) != null) {
                throw new IllegalArgumentException("Duplicate persisted party ID: " + party.id);
            }
            for (PlayerId member : party.members) {
                if (restoredMembership.putIfAbsent(member, party.id) != null) {
                    throw new IllegalArgumentException("Player belongs to multiple persisted parties: " + member);
                }
            }
        }
        parties.clear();
        parties.putAll(restoredParties);
        membership.clear();
        membership.putAll(restoredMembership);
        invitesByTarget.clear();
        inviteTargets.clear();
    }

    @Override
    public synchronized Optional<PartySnapshot> partyOf(PlayerId player) {
        Objects.requireNonNull(player, "player");
        MutableParty party = partyFor(player);
        return party == null ? Optional.empty() : Optional.of(party.snapshot());
    }

    @Override
    public synchronized List<PartyInviteSnapshot> invites(PlayerId target) {
        Objects.requireNonNull(target, "target");
        long now = nanoTime.getAsLong();
        expireInvites(target, now);
        Map<PartyId, Invite> targetInvites = invitesByTarget.get(target);
        if (targetInvites == null) {
            return List.of();
        }
        List<PartyInviteSnapshot> result = new ArrayList<>();
        targetInvites.forEach((partyId, invite) -> result.add(new PartyInviteSnapshot(
                partyId, invite.inviter(), Duration.ofNanos(invite.expiresAtNanos() - now))));
        result.sort((left, right) -> left.partyId().compareTo(right.partyId()));
        return List.copyOf(result);
    }

    private MutableParty partyFor(PlayerId player) {
        PartyId id = membership.get(player);
        return id == null ? null : parties.get(id);
    }

    private PartyOperationResult result(PartyOperationStatus status, MutableParty party) {
        return new PartyOperationResult(
                status, party == null ? Optional.empty() : Optional.of(party.snapshot()));
    }

    private void expireInvites(PlayerId target, long now) {
        Map<PartyId, Invite> targetInvites = invitesByTarget.get(target);
        if (targetInvites == null) {
            return;
        }
        Iterator<Map.Entry<PartyId, Invite>> iterator = targetInvites.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<PartyId, Invite> entry = iterator.next();
            if (entry.getValue().expiresAtNanos() - now <= 0) {
                removeTargetFromPartyInvites(target, entry.getKey());
                iterator.remove();
            }
        }
        if (targetInvites.isEmpty()) {
            invitesByTarget.remove(target);
        }
    }

    private void removeInvite(PlayerId target, PartyId partyId) {
        Map<PartyId, Invite> targetInvites = invitesByTarget.get(target);
        if (targetInvites != null) {
            targetInvites.remove(partyId);
            if (targetInvites.isEmpty()) {
                invitesByTarget.remove(target);
            }
        }
        removeTargetFromPartyInvites(target, partyId);
    }

    private void removeTargetFromPartyInvites(PlayerId target, PartyId partyId) {
        Set<PlayerId> targets = inviteTargets.get(partyId);
        if (targets != null) {
            targets.remove(target);
            if (targets.isEmpty()) {
                inviteTargets.remove(partyId);
            }
        }
    }

    private void clearInvitesForTarget(PlayerId target) {
        Map<PartyId, Invite> targetInvites = invitesByTarget.remove(target);
        if (targetInvites != null) {
            targetInvites.keySet().forEach(partyId -> removeTargetFromPartyInvites(target, partyId));
        }
    }

    private void removeParty(MutableParty party) {
        parties.remove(party.id);
        party.members.forEach(membership::remove);
        Set<PlayerId> targets = inviteTargets.remove(party.id);
        if (targets != null) {
            for (PlayerId target : targets) {
                Map<PartyId, Invite> targetInvites = invitesByTarget.get(target);
                if (targetInvites != null) {
                    targetInvites.remove(party.id);
                    if (targetInvites.isEmpty()) {
                        invitesByTarget.remove(target);
                    }
                }
            }
        }
    }
}
