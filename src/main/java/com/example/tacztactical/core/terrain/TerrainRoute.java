package com.example.tacztactical.core.terrain;

import java.util.List;

/** Immutable route in map-local x/z, absolute feet Y. Cost and wetSteps count entries, not the start. */
public record TerrainRoute(List<Step> steps, double cost, double straightLineCost, int wetSteps) {
    public record Step(int x, int z, int height, TerrainMap.Kind kind) {}

    public TerrainRoute {
        steps = List.copyOf(steps);
    }

    public boolean dry() { return wetSteps == 0; }

    /** Extra cost paid over an unobstructed straight walk on dry ground. */
    public double detourCost() { return cost - straightLineCost; }
}
