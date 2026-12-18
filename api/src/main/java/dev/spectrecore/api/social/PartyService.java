package dev.spectrecore.api.social;

import dev.spectrecore.api.id.PlayerId;
import java.util.List;
import java.util.Optional;

public interface PartyService {
    PartyOperationResult create(PlayerId leader);

    PartyOperationResult invite(PlayerId actor, PlayerId target);

    PartyOperationResult accept(PlayerId target, PartyId partyId);

    PartyOperationResult leave(PlayerId player);

    PartyOperationResult kick(PlayerId actor, PlayerId target);

    PartyOperationResult disband(PlayerId actor);

    Optional<PartySnapshot> partyOf(PlayerId player);

    List<PartyInviteSnapshot> invites(PlayerId target);
}
