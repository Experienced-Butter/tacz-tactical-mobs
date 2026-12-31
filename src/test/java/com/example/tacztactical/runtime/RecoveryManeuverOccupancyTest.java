package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.Foot;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryManeuverOccupancyTest {
    @Test void cqbTakingSameCellCannotBeRenewedOrReleasedAsRecovery() {
        var book = new CoverOccupancy();
        var squad = new UUID(1, 2);
        var id = new UUID(3, 4);
        var feet = new Foot(4, 64, 2);
        assertTrue(book.claim(squad, id, "wall", feet, 10));
        assertTrue(TeamPhaseDirector.ownsRecovery(book, squad, id, feet, 11));
        assertTrue(book.claim(squad, id, null, feet, 12));
        assertFalse(TeamPhaseDirector.ownsRecovery(book, squad, id, feet, 12));
        assertNull(book.release(id, false));
        assertTrue(book.owns(squad, id, feet, true, 13));
    }
}
