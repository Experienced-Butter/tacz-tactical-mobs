package com.example.tacztactical.core.situation;

import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/** Fair roster walk. Eligibility is a cheap sensor gate, never evidence of contact. */
public final class FlankSweep {
    private FlankSweep() {}

    /** Zero is the initial cursor only. Stagger squadmates without ordering by hidden positions. */
    public static int scan(int size, int cursor, int slot, int incoming,
                           IntPredicate eligible, IntConsumer trace) {
        if (size <= 0) return 0;
        int next = cursor == 0 ? Math.floorMod(2L * slot, size) : Math.floorMod(cursor, size);
        int rays = 0;
        // Caller supplies a prevalidated incoming index or -1. Even a blocked ray costs a slot.
        if (incoming >= 0 && incoming < size) {
            trace.accept(incoming);
            rays++;
        }
        for (int visited = 0; visited < size && rays < 2; visited++) {
            if (next == size) next = 0;
            int index = next++;
            if (index == incoming || !eligible.test(index)) continue;
            trace.accept(index);
            rays++;
        }
        return next;
    }
}
