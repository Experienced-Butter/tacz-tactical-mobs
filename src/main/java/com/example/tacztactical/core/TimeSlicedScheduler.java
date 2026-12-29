package com.example.tacztactical.core;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.LongConsumer;

/** Single-threaded scheduler for bounded slow work. A budget unit is one callback, not milliseconds.
 * Work such as a field sweep must itself use a bounded slice. Never queue immediate combat reactions. */
public final class TimeSlicedScheduler {
    private static final class Squad {
        final UUID id;
        final TreeSet<Task> tasks = new TreeSet<>(Comparator.comparingLong((Task t) -> t.due).thenComparingLong(t -> t.id));
        long lastTick = -1, blockedUntil, turn;
        int used;

        Squad(UUID id) { this.id = id; }
        long eligible() { return Math.max(blockedUntil, tasks.first().due); }
    }

    private static final class Task {
        final long id;
        final Squad squad;
        final int period;
        final LongConsumer action;
        long due;

        Task(long id, Squad squad, long due, int period, LongConsumer action) {
            this.id = id;
            this.squad = squad;
            this.due = due;
            this.period = period;
            this.action = action;
        }
    }

    private final TreeSet<Squad> ready = new TreeSet<>(Comparator.comparingLong(Squad::eligible)
            .thenComparingLong(s -> s.turn).thenComparing(s -> s.id));
    private final Map<UUID, Squad> squads = new HashMap<>();
    private final Map<Long, Task> tasks = new HashMap<>();
    private final int globalBudget, squadBudget;
    private long sequence, lastTick = -1;
    private boolean running;

    public TimeSlicedScheduler(int globalBudget, int squadBudget) {
        if (globalBudget < 1 || squadBudget < 1) throw new IllegalArgumentException("Expected positive budgets");
        this.globalBudget = globalBudget;
        this.squadBudget = squadBudget;
    }

    public int size() { return tasks.size(); }

    public long schedule(UUID squadId, long now, int delayTicks, LongConsumer action) {
        return add(squadId, now, delayTicks, 0, action);
    }

    /** First run offset is stable per squad. Subsequent runs skip missed periods under load. */
    public long periodic(UUID squadId, long now, int periodTicks, LongConsumer action) {
        if (periodTicks < 1) throw new IllegalArgumentException("Invalid period");
        return add(squadId, now, Math.floorMod(squadId.hashCode(), periodTicks), periodTicks, action);
    }

    private long add(UUID id, long now, int delay, int period, LongConsumer action) {
        Objects.requireNonNull(action);
        if (now < 0 || delay < 0) throw new IllegalArgumentException("Invalid delay or tick");
        long due = Math.max(Math.addExact(now, delay), lastTick + 1);
        Squad squad = squads.computeIfAbsent(Objects.requireNonNull(id), Squad::new);
        Task task = new Task(++sequence, squad, due, period, action);
        if (!squad.tasks.isEmpty()) ready.remove(squad);
        squad.tasks.add(task);
        tasks.put(task.id, task);
        ready.add(squad);
        return task.id;
    }

    /** Coalesces repeated events into one early run. Never reruns a task in the same tick. */
    public boolean markDirty(long id) {
        Task task = tasks.get(id);
        if (task == null) return false;
        Squad squad = task.squad;
        ready.remove(squad);
        squad.tasks.remove(task);
        task.due = Math.min(task.due, lastTick + 1);
        squad.tasks.add(task);
        ready.add(squad);
        return true;
    }

    public boolean cancel(long id) {
        Task task = tasks.remove(id);
        if (task == null) return false;
        Squad squad = task.squad;
        ready.remove(squad);
        squad.tasks.remove(task);
        if (squad.tasks.isEmpty()) squads.remove(squad.id);
        else ready.add(squad);
        return true;
    }

    /** Call once per server tick. The optional reduced limit protects against overload. */
    public int tick(long now) { return tick(now, globalBudget); }

    public int tick(long now, int limit) {
        if (running) throw new IllegalStateException("Recursive tick");
        if (now < 0 || now < lastTick || limit < 0 || now == Long.MAX_VALUE) throw new IllegalArgumentException("Invalid tick or limit");
        if (now == lastTick) return 0;
        lastTick = now;
        running = true;
        int ran = 0;
        try {
            while (ran < Math.min(globalBudget, limit) && !ready.isEmpty() && ready.first().eligible() <= now) {
                Squad squad = ready.pollFirst();
                if (squad.lastTick != now) {
                    squad.lastTick = now;
                    squad.used = 0;
                }
                if (++squad.used >= squadBudget) squad.blockedUntil = now + 1;
                squad.turn = ++sequence;
                Task task = squad.tasks.pollFirst();
                if (task.period > 0 && now <= Long.MAX_VALUE - task.period) {
                    task.due = now + task.period;
                    squad.tasks.add(task);
                } else tasks.remove(task.id);
                if (squad.tasks.isEmpty()) squads.remove(squad.id);
                else ready.add(squad);
                // Restore the indexes before invoking user code: self-cancel and failure are safe.
                ran++;
                task.action.accept(now);
            }
            return ran;
        } finally {
            running = false;
        }
    }
}
