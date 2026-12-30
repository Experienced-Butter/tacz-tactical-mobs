package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ContactReactionPolicyTest {
    @Test void firstContactGetsOneBoundedRetrogradeBoundBeforeProbing() {
        assertEquals(60, ContactReactionPolicy.RETREAT_TICKS);
        assertEquals(3.0, ContactReactionPolicy.RETREAT_TICKS / 20.0, 1e-12);
        assertTrue(ContactReactionPolicy.RETREAT_BLOCKS >= 5);
        long until = ContactReactionPolicy.retreatUntil(100);
        assertTrue(ContactReactionPolicy.active(100, until));
        assertTrue(ContactReactionPolicy.active(159, until));
        assertFalse(ContactReactionPolicy.active(160, until));
        assertFalse(ContactReactionPolicy.active(100, -1));
    }
}
