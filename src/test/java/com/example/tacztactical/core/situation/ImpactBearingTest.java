package com.example.tacztactical.core.situation;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ImpactBearingTest {
    private static double error(double a, double b) {
        return Math.abs(Math.toDegrees(Math.IEEEremainder(a - b, 2 * Math.PI)));
    }

    @Test void recentSlowDriftAndAdversarialSectorReversalAreMeasuredSeparately() {
        for (boolean reversal : new boolean[]{false, true}) {
            double baseline = 0, blended = 0, hardLock = 0, worst = 0;
            int count = 0;
            for (int angle = -180; angle < 180; angle++) {
                double truth = Math.toRadians(angle);
                int sector = ImpactBearing.sector(truth);
                double center = sector * Math.PI / 4;
                for (int age : new int[]{11, 16, 22, 28, 35}) {
                    for (int drift : new int[]{-6, -3, 0, 3, 6}) {
                        double old = reversal ? 2 * center - truth : truth + Math.toRadians(drift);
                        double estimate = ImpactBearing.heading(sector, 24 * Math.cos(old), 24 * Math.sin(old), age);
                        assertEquals(sector, ImpactBearing.sector(estimate));
                        assertTrue(error(estimate, center) <= 7.5 + 1e-10);
                        baseline += error(center, truth);
                        blended += error(estimate, truth);
                        hardLock += error(old, truth);
                        worst = Math.max(worst, error(estimate, truth));
                        count++;
                    }
                }
            }
            System.out.printf(Locale.ROOT, "reversal=%s n=%d MAE(deg) sector=%.4f blend=%.4f oldOnly=%.4f worstBlend=%.4f%n",
                    reversal, count, baseline / count, blended / count, hardLock / count, worst);
            if (reversal) assertTrue(blended < hardLock);
            else assertTrue(blended < baseline * .85);
            assertTrue(worst <= 30);
        }
    }

    @Test void historyCannotOverrideMismatchingDirectionAndWeightDecaysToZero() {
        for (int sector = 0; sector < 8; sector++) {
            double center = sector * Math.PI / 4;
            double old = center + Math.PI / 12;
            double previous = Double.POSITIVE_INFINITY;
            for (int age = 11; age <= 40; age++) {
                double estimate = ImpactBearing.heading(sector, 12 * Math.cos(old), 12 * Math.sin(old), age);
                double correction = error(estimate, center);
                assertTrue(correction <= previous);
                previous = correction;
                assertEquals(center, ImpactBearing.heading(sector, -12 * Math.cos(old), -12 * Math.sin(old), age));
            }
            assertEquals(0, previous, 1e-12);
        }
    }

    @Test void nearbyCrossingRejectsOverconfidentHistoricalHeadings() {
        double baseline = 0, ageOnly = 0, current = 0;
        int n = 0;
        // Near contact: hidden target can plausibly traverse either half of this sector.
        for (int old = -22; old <= 22; old++) for (int actual = -22; actual <= 22; actual++) {
            double prior = Math.toRadians(old);
            double truth = Math.toRadians(actual);
            double estimate = ImpactBearing.heading(0, 10 * Math.cos(prior), 10 * Math.sin(prior), 25);
            baseline += error(0, truth);
            ageOnly += error(prior * .25, truth);
            current += error(estimate, truth);
            n++;
        }
        System.out.printf(Locale.ROOT, "near n=%d sector=%.4f ageOnly=%.4f driftBound=%.4f%n",
                n, baseline / n, ageOnly / n, current / n);
        assertEquals(baseline, current, 1e-9);
        assertTrue(current < ageOnly);
    }
}
