package com.example.tacztactical.core.cover;

import com.example.tacztactical.core.Role;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.ToDoubleBiFunction;

/** Immutable inputs and decisions; adapters supply a consistent snapshot, never a concealment score. */
public final class CoverTactics {
    private CoverTactics() {}

    public enum Sight { CLEAR, BLOCKED, UNKNOWN }
    public enum Status { SAFE, COMPROMISED, INVALID }
    public enum Reason { PROTECTED, EXPOSED, NO_FACE, NO_THREATS, UNKNOWN, UNWALKABLE }
    public enum Purpose { STATION, ADVANCE, RELAY }
    public enum Side { LEFT, RIGHT }
    public enum Tradeoff { PRECISION, LOW_PROFILE_ACCEPT_SPREAD }
    public enum Event {
        COVER_SELECT, COVER_COMPROMISED, RELAY, PEEK_START, PEEK_EXPOSE, PEEK_FIRE, PEEK_RETREAT, PEEK_CYCLE_DONE
    }
    public enum Stance {
        STANDING(1.62, 1.10, Tradeoff.PRECISION), PRONE(0.45, 0.28, Tradeoff.LOW_PROFILE_ACCEPT_SPREAD);

        public final double eyeHeight, torsoHeight;
        public final Tradeoff tradeoff;

        Stance(double eyeHeight, double torsoHeight, Tradeoff tradeoff) {
            this.eyeHeight = eyeHeight;
            this.torsoHeight = torsoHeight;
            this.tradeoff = tradeoff;
        }
    }

    public interface Field {
        boolean hard(int x, int y, int z);
        boolean walkable(Foot feet);
        default boolean known(int x, int y, int z) { return true; }
    }

    public record Point(double x, double y, double z) {
        public Point {
            if (!(Math.abs(x) < Integer.MAX_VALUE && Math.abs(y) < Integer.MAX_VALUE && Math.abs(z) < Integer.MAX_VALUE)) {
                throw new IllegalArgumentException("Expected finite world coordinates");
            }
        }
    }

    public record Foot(int x, int y, int z) {
        public Point at(double height) { return new Point(x + 0.5, y + height, z + 0.5); }
        double distance(Foot other) { return Math.hypot((double) x - other.x, (double) z - other.z); }
    }

    public record Candidate(String id, Foot hide) {
        public Candidate {
            if (id.isBlank()) throw new IllegalArgumentException("Missing cover id");
            Objects.requireNonNull(hide);
        }
    }

    public record Member(String id, Role role, Foot feet, Purpose purpose, boolean acceptSpread) {
        public Member(String id, Role role, Foot feet, Purpose purpose) {
            this(id, role, feet, purpose, role == Role.MACHINE_GUNNER);
        }

        public Member {
            if (id.isBlank()) throw new IllegalArgumentException("Missing member id");
            Objects.requireNonNull(role);
            Objects.requireNonNull(feet);
            Objects.requireNonNull(purpose);
        }
    }

    public record Face(int dx, int dz) {}
    public record Assessment(Status status, Reason reason, Optional<Face> face, int exposedThreat) {}
    public record Peek(Foot feet, Side side, Stance stance, int exposure, Tradeoff tradeoff) {}
    public record Assignment(Member member, Candidate cover, Status status, Optional<Peek> peek, Event event) {}
    public enum Rejection { NO_THREATS, NO_COVER, NO_PEEK, UNREACHABLE, CAPACITY }
    public record Plan(Map<String, Assignment> assigned, Map<String, Rejection> unassigned) {
        public Plan {
            assigned = Map.copyOf(assigned);
            unassigned = Map.copyOf(unassigned);
        }
    }

    public static Sight ray(Field field, Point from, Point to) {
        return VoxelRay.trace(field, from, to).sight();
    }

    public static boolean allows(Role role, Status status, Purpose purpose) {
        Objects.requireNonNull(role);
        Objects.requireNonNull(purpose);
        if (purpose == Purpose.RELAY) {
            return role == Role.ASSAULTER && (status == Status.SAFE || status == Status.COMPROMISED);
        }
        return status == Status.SAFE;
    }

    public static Assessment assess(Field field, Foot hide, List<Point> threats) {
        if (threats.isEmpty()) return invalid(Reason.NO_THREATS);
        if (!standable(field, hide)) return invalid(Reason.UNWALKABLE);
        Face primary = null, any = null;
        int exposed = -1;
        for (int i = 0; i < threats.size(); i++) {
            Point enemy = threats.get(i);
            var eye = VoxelRay.trace(field, hide.at(Stance.STANDING.eyeHeight), enemy);
            var torso = VoxelRay.trace(field, hide.at(Stance.STANDING.torsoHeight), enemy);
            if (eye.sight() == Sight.UNKNOWN || torso.sight() == Sight.UNKNOWN) return invalid(Reason.UNKNOWN);
            if (eye.sight() == Sight.CLEAR || torso.sight() == Sight.CLEAR) {
                if (exposed < 0) exposed = i;
                continue;
            }
            // Both rays must first meet the same adjacent column. A distant obstruction isn't our cover.
            if (eye.x() != torso.x() || eye.z() != torso.z()) continue;
            int dx = eye.x() - hide.x(), dz = eye.z() - hide.z();
            if (Math.abs(dx) + Math.abs(dz) != 1) continue;
            // Positive signed distance beyond the wall's front plane, opposite the hiding cell.
            double depth = (enemy.x() - hide.x() - 0.5) * dx + (enemy.z() - hide.z() - 0.5) * dz;
            if (depth < 1.5) continue;
            Face normal = new Face(dx, dz);
            if (i == 0) primary = normal;
            if (any == null) any = normal;
        }
        if (any != null && exposed >= 0) {
            return new Assessment(Status.COMPROMISED, Reason.EXPOSED, Optional.of(any), exposed);
        }
        if (primary == null) return invalid(Reason.NO_FACE);
        return new Assessment(Status.SAFE, Reason.PROTECTED, Optional.of(primary), -1);
    }

    private static Assessment invalid(Reason reason) {
        return new Assessment(Status.INVALID, reason, Optional.empty(), -1);
    }

    private static boolean standable(Field field, Foot f) {
        return field.known(f.x(), f.y(), f.z()) && field.known(f.x(), f.y() + 1, f.z())
                && !field.hard(f.x(), f.y(), f.z()) && !field.hard(f.x(), f.y() + 1, f.z()) && field.walkable(f);
    }

    public static List<Peek> peeks(Field field, Foot hide, List<Point> threats, Role role) {
        return peeks(field, hide, threats, role, role == Role.MACHINE_GUNNER);
    }

    public static List<Peek> peeks(Field field, Foot hide, List<Point> threats, Role role, boolean acceptSpread) {
        Objects.requireNonNull(role);
        return options(field, hide, threats, assess(field, hide, threats), acceptSpread);
    }

    static List<Peek> options(Field field, Foot hide, List<Point> threats, Assessment assessment, boolean acceptSpread) {
        if (assessment.status() != Status.SAFE) return List.of();
        Face face = assessment.face().orElseThrow();
        boolean prone = acceptSpread && exposure(field, hide, threats, Stance.PRONE) == 0;
        var result = new ArrayList<Peek>();
        for (Side side : Side.values()) {
            int sign = side == Side.LEFT ? 1 : -1;
            for (int n = 1; n <= 2; n++) {
                Foot p = new Foot(hide.x() + sign * n * face.dz(), hide.y(), hide.z() - sign * n * face.dx());
                if (!standable(field, p)) break; // A second cell is not a teleport over a gap.
                for (Stance stance : Stance.values()) {
                    if (stance == Stance.PRONE && !prone) continue;
                    if (ray(field, p.at(stance.eyeHeight), threats.getFirst()) != Sight.CLEAR) continue;
                    int count = exposure(field, p, threats, stance);
                    if (count > 0) result.add(new Peek(p, side, stance, count, stance.tradeoff));
                }
            }
        }
        result.sort(Comparator.comparingInt(Peek::exposure).thenComparingDouble(p -> hide.distance(p.feet()))
                .thenComparing(p -> p.stance() != Stance.PRONE).thenComparing(Peek::side));
        return List.copyOf(result);
    }

    /** Unknown geometry vetoes a peek rather than making it look artificially low-risk. */
    private static int exposure(Field field, Foot p, List<Point> threats, Stance stance) {
        int count = 0;
        for (Point enemy : threats) {
            Sight eye = ray(field, p.at(stance.eyeHeight), enemy);
            Sight torso = ray(field, p.at(stance.torsoHeight), enemy);
            if (eye == Sight.UNKNOWN || torso == Sight.UNKNOWN) return -1;
            if (eye == Sight.CLEAR || torso == Sight.CLEAR) count++;
        }
        return count;
    }

    public static Map<String, Assignment> assign(Field field, List<Member> members, List<Candidate> candidates,
                                                 List<Point> threats, ToDoubleBiFunction<Member, Candidate> pathCost) {
        return plan(field, members, candidates, threats, pathCost).assigned();
    }

    public static Plan plan(Field field, List<Member> members, List<Candidate> candidates,
                            List<Point> threats, ToDoubleBiFunction<Member, Candidate> pathCost) {
        return CoverAllocation.plan(field, members, candidates, threats, pathCost);
    }
}
