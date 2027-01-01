# Fire throughput audit

## r30 evidence

Source: `docs/astra/visible-r30-integrated-2708cf.log`, baseline `main afae2de`.

- Red MG `688a6f`: 28 successful `FIRE`, 16 `TEAM_SHOT`; last successful shot at relative tick 598 and death at 617. Its readiness samples were live/fit/ready with ammunition, so the 19-tick tail is a real fatal exposure, not a scheduling gap.
- Red rifle `3d97c5`: 15 successful `FIRE`, 3 `TEAM_SHOT`; the long apparent gap includes 10 `TEAM_HOLD_REVIEW` samples with `center=OUTOFRANGE`; it later recorded a real `ALLY/ALLY` lane. This is not evidence for firing through the primary target.
- Red rifle `9cdba9`: 6 successful `FIRE`, 3 `TEAM_SHOT`; readiness was live/fit/ready, but reviews were `OUTOFRANGE` and it died at relative tick 821. The log has no sampled alternate enemy lane, so the unmodified system cannot prove that it had a legal target.
- Red assaulter `3ae4a9`: reviews/readiness include `HEALTH`/`OUTOFRANGE`; not eligible for forced fire. Red shotgun `506dd4` had low ammunition and real range limits.
- Blue early gaps similarly contain `OVERWATCH`, `OUTOFRANGE`, `NOT_SAMPLED`, or deaths; they are not converted into fake fire.

## Minimal policy change

`OverwatchOpportunity` permits at most one stationary rifleman with an `OVERWATCH` assignment to privately confirm and fire on a different visible contact while a `HOLD_FIRE` plan's primary focus is outside that rifle's real range. It starts only after the plan has aged six ticks, retains the plan's lease deadline, and never creates a team receipt or satisfies `minimumFire`.

The personal selector uses only current `Perception.visible`, `inView`, `visiblePoint`, lane checks, and a two-sample confirmation. It does not resolve hidden coordinates. The shot path still requires `operable`, loaded rounds, `fit`, standing/stationary pose, current sight, aim delay, cooldown, `Perception.visible`, physical lane, and actual `TaczGunAdapter.shoot` success before `FIRE` is logged.

A watch is denied for non-rifle roles, `MOVE`/`RELOAD`/`SUPPRESS` assignments, a changed focus, reserve/understudy/exposure/rejoin/recovery ownership, or when the primary is still in range. It is limited to a spare magazine budget (`loaded > 6` and `3*(loaded-1) >= capacity`) and three private rounds per lease. Formal rotation and suppression floors remain unchanged.

## Tests

`OverwatchOpportunityTest` covers: role/duty/phase/age/lease gates; one-owner and three-round budget; reissued-plan deadline; current in-range confirmed contact; stale/unclear/NaN/one-sample rejection; held-contact stability; and low-ammo/reserve rejection. Existing `PersonalThreatBoundaryTest` remains unchanged.

## Real validation

Command: `gradlew.bat test build --offline --console=plain --rerun-tasks` in the isolated worktree.

Result: `BUILD SUCCESSFUL`, 7 actionable tasks, 39 seconds. JAR: `build/libs/tacztactical-0.1.0-alpha.1.jar`.

No client/server run was started by this worktree, so the policy is not claimed as in-game verified. The log evidence is a prior visible r30 run; a future real run should compare `TEAM_WATCH_CONTACT`, `PERSONAL_RETARGET watchPlan=...`, real `FIRE`, and deaths against the formal `TEAM_SHOT` floor.
