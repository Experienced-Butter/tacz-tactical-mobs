package com.example.tacztactical.runtime;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Per encounter. Silence permits a bounded perception search, never a shot or order. */
final class StalledFocusRecovery {
    private static final int QUIET = 80, RESCAN = 20;
    private final Map<UUID, Long> probes = new HashMap<>();
    private UUID focus;
    private long since, last;
    private int shots;

    boolean probe(UUID target, UUID observer, int totalShots, boolean recovering, long now) {
        if (!recovering || target == null || observer == null || now < 0 || totalShots < 0) {
            focus = null;
            return false;
        }
        if (!target.equals(focus) || shots != totalShots || now < last || now - last > RESCAN) {
            focus = target;
            shots = totalShots;
            since = now;
            probes.clear();
        }
        last = now;
        if (now - since < QUIET || now - probes.getOrDefault(observer, since) < RESCAN) return false;
        probes.put(observer, now);
        return true;
    }

    // Keep a rotating budget even when the first several roster entries are blocked.
    static <T> int alternate(List<? extends T> roster, int cursor, T current,
                             Predicate<T> seen, Predicate<T> clear) {
        for (int i = 0; i < Math.min(4, roster.size()); i++) {
            int index = Math.floorMod(cursor + i, roster.size());
            T candidate = roster.get(index);
            if (candidate != current && seen.test(candidate) && clear.test(candidate)) return index;
        }
        return -1;
    }
}
