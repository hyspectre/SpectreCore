package dev.spectrecore.api.dungeon;

public enum DungeonOperationStatus {
    SUCCESS,
    DUNGEON_NOT_FOUND,
    DUNGEON_FULL,
    PARTY_SIZE_INVALID,
    PARTY_ALREADY_IN_RUN,
    RUN_NOT_FOUND,
    RUN_NOT_ACTIVE,
    NOT_APPLICABLE,
    DUPLICATE_EVENT,
    EVENT_LIMIT_REACHED
}
