package com.example.tacztactical.core.team;

import java.util.Objects;
import java.util.UUID;

/**
 * Identity and lifetime of one squad's command authority, independent from the captain entity.
 * It owns no routes, targets or grants: runtime command state must be revoked when this disbands.
 */
public final class SquadCommand {
    private final UUID id, squadId, captainId;
    private final long openedAt;
    private long disbandedAt = -1;
    private String disbandReason;

    private SquadCommand(UUID id, UUID squadId, UUID captainId, long openedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.squadId = Objects.requireNonNull(squadId, "squadId");
        this.captainId = Objects.requireNonNull(captainId, "captainId");
        if (openedAt < 0) throw new IllegalArgumentException("negative opening tick");
        this.openedAt = openedAt;
    }

    public static SquadCommand open(UUID squadId, UUID captainId, long now) {
        return open(UUID.randomUUID(), squadId, captainId, now);
    }

    /** Deterministic identity for tests and persisted replay tooling. */
    public static SquadCommand open(UUID id, UUID squadId, UUID captainId, long now) {
        return new SquadCommand(id, squadId, captainId, now);
    }

    public UUID id() { return id; }
    public UUID squadId() { return squadId; }
    public UUID captainId() { return captainId; }
    public long openedAt() { return openedAt; }
    public long disbandedAt() { return disbandedAt; }
    public String disbandReason() { return disbandReason; }
    public boolean active() { return disbandedAt < 0; }

    /** Authority exists only for the named captain while that captain is a live squad member. */
    public boolean activeFor(UUID liveCaptain, long now) {
        return active() && captainId.equals(liveCaptain) && now >= openedAt;
    }

    /**
     * Irreversible and idempotent. Repeated calls keep the first end tick and cause unchanged.
     * @return true only for the call that actually dissolved this command.
     */
    public boolean disband(long now, String reason) {
        if (!active()) return false;
        if (now < openedAt) throw new IllegalArgumentException("cannot disband before opening tick");
        disbandedAt = now;
        disbandReason = reason == null || reason.isBlank() ? "unspecified" : reason.trim();
        return true;
    }
}
