package dev.spectrecore.api.social;

public enum PartyOperationStatus {
    SUCCESS,
    ALREADY_IN_PARTY,
    NOT_IN_PARTY,
    NOT_LEADER,
    TARGET_IN_PARTY,
    CANNOT_INVITE_SELF,
    PARTY_FULL,
    PARTY_LIMIT_REACHED,
    INVITE_LIMIT_REACHED,
    INVITE_NOT_FOUND
}
