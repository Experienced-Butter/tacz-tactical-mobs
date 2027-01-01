package com.example.tacztactical.runtime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Source contract checks only; these do not simulate Minecraft LOS or a TaCZ gun. */
class PersonalThreatBoundaryTest {
    private static String source(String name) throws IOException {
        return Files.readString(Path.of("src/main/java/com/example/tacztactical/runtime", name + ".java"));
    }

    @Test void localOverrideRunsBeforeOldFallbackAndDoesNotIssueReceipts() throws IOException {
        String director = source("TeamPhaseDirector");
        String local = director.substring(director.indexOf("boolean mayDefend("), director.indexOf("boolean execute(ServerLevel"));
        for (String gate : new String[]{"localRecovery()", "plan == null", "order(m.id) == null", "fit(p)",
                "m.reloadStarted < 0", "m.movement.canShoot()", "!p.isSprinting()", "g.loadedRounds() <= 0",
                "g.canFire()", "g.shootCooldownMs() <= 0", "now >= m.nextShot", "m.aimSince = -1", "FireControl.firePersonal("})
            assertTrue(local.contains(gate), gate);
        assertFalse(local.contains("recordShot("));
        int hook = director.indexOf("a == null && defend(");
        assertTrue(hook > 0 && hook < director.lastIndexOf("e.shortRange.tick("));
    }

    @Test void currentBodyLaneAndSampledLanePrecedeTheRealTrigger() throws IOException {
        String selector = source("PersonalThreat");
        assertFalse(selector.contains("e.target ="));
        assertFalse(selector.contains("m.sight ="));
        assertFalse(selector.contains("m.burst ="));
        assertTrue(selector.contains("FireControl.visiblePoint("));
        String fire = source("FireControl");
        int cursor = fire.indexOf("static Outcome firePersonal(");
        assertTrue(cursor >= 0);
        for (String step : new String[]{"sight.tick() != now", "!e.phase.mayDefend(", "m.defence.aimSince",
                "now < m.nextShot", "!service(", "personal.target()", "!Perception.visible(", "!lane(level, e, p, sight)",
                "AccuracyModel.sample(", "Vec3.directionFromRotation(pitch, yaw)", "TaczGunAdapter.shoot(", "case SUCCESS",
                "m.shots++", "\"FIRE\"", "\"victimAim\""}) {
            cursor = fire.indexOf(step, cursor + 1);
            assertTrue(cursor > 0, step);
        }
    }
}
