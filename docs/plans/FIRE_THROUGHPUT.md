# Fire throughput audit

## r30 evidence

Source: `docs/astra/visible-r30-integrated-2708cf.log`, baseline `main afae2de`.

- Red MG `688a6f`: 28 successful `FIRE`, 16 `TEAM_SHOT`; last successful shot at tick 596598 and death at 596617. Two of four readiness samples passed all filters including fresh sight. The 19-tick tail alone is not evidence of starvation.
- Red rifle `3d97c5`: 15 successful `FIRE`, 3 `TEAM_SHOT`; the long apparent gap includes 10 `TEAM_HOLD_REVIEW` samples with `center=OUTOFRANGE`; it later recorded a real `ALLY/ALLY` lane. This is not evidence for firing through the primary target.
- Red rifle `9cdba9`: 6 successful `FIRE`, 3 `TEAM_SHOT`; readiness was live/fit/ready, but reviews were `OUTOFRANGE` and it died at relative tick 821. The log has no sampled alternate enemy lane, so the unmodified system cannot prove that it had a legal target.
- Red assaulter `3ae4a9`: reviews/readiness include `HEALTH`/`OUTOFRANGE`; not eligible for forced fire. Red shotgun `506dd4` had low ammunition and real range limits.
- Blue early gaps similarly contain `OVERWATCH`, `OUTOFRANGE`, `NOT_SAMPLED`, or deaths; they are not converted into fake fire.

Ticks below are offsets from 596000, not fight age. F/T = successful FIRE / TEAM_SHOT (not summed); A/W = AIMED_FIRE / OVERWATCH assignments including reissues. All 113 assignments were one of these two duties. Q = TEAM_MEMBER_READINESS with fit, live, ready, canFire, rounds > 0 and ownAge 0..10 / all samples. O = OUTOFRANGE primary direct among Q, not a fire permission. Last/death are ticks, dash means survived.

|Side / member|Role|F/T|A/W|Q|O|Last/death|
|---|---|---:|---:|---:|---:|---:|
|R 9cdba9|rifle|6/3|1/3|11/11|10|809/821|
|R 627c3d|assault|40/9|3/2|7/12|4|1024/1030|
|R b2b2a0|captain|3/3|1/4|11/12|10|740/838|
|R 3d97c5|rifle|15/3|1/4|12/12|10|928/961|
|R 506dd4|shotgun|4/0|0/4|2/11|2|540/823|
|R 688a6f|MG|28/16|2/0|2/4|0|598/617|
|R 3ae4a9|assault|5/0|0/5|3/12|3|594/934|
|B 353609|rifle|21/18|6/6|2/8|0|754/760|
|B 87c645|assault|4/0|0/11|1/7|1|535/718|
|B f3a9dd|MG|83/45|9/3|4/8|0|1029/–|
|B 7a1105|assault|29/0|0/12|2/8|2|1025/–|
|B 286a1b|assault|17/0|0/12|2/8|2|865/893|
|B a0aba5|captain|6/0|0/12|0/8|0|474/720|
|B 19633b|rifle|22/9|3/9|5/8|4|809/868|

The two red rifles have no shots between 446 and 732 (9cdba9 first fires at 732). Each has ten primary OUTOFRANGE hold reviews at 495/507/519/531, 549/561/573/585 and 706/718, plus six skipped exposure offers. At 721 both have PASS/PASS and AIMED_FIRE; at 732 both fire. Blue 19633b goes from 577 to 748 without an intervening shot, with out-of-range reviews at 621/671/683. Red's 59 NO_QUALIFYING_LANE reviews all had OUTOFRANGE center (46 out-of-range area, 13 unsampled); blue had 17. These are discrete observations, not proof of continuously clear alternates. No inference about an unseen body or a missed hit is possible. The gap in the old code is the lack of any private alternate search by assigned stationary watch rifles; it is not a broken primary range check.

## Minimal policy change

`OverwatchOpportunity` permits at most one stationary rifleman with an `OVERWATCH` assignment to privately confirm and fire on a different visible contact while a `HOLD_FIRE` plan's primary focus is outside that rifle's real range. It starts only after the plan has aged six ticks, retains the plan's lease deadline, and never creates a team receipt or satisfies `minimumFire`.

The personal selector uses only current `Perception.visible`, `inView`, `visiblePoint`, lane checks, and a two-sample confirmation. It does not resolve hidden coordinates. The shot path still requires `operable`, loaded rounds, `fit`, standing/stationary pose, current sight, aim delay, cooldown, `Perception.visible`, physical lane, and actual `TaczGunAdapter.shoot` success before `FIRE` is logged.

A watch is denied for non-rifle roles, `MOVE`/`RELOAD`/`SUPPRESS` assignments, a changed focus, reserve/understudy/exposure/rejoin/recovery ownership, or when the primary is still in range. It is limited to a spare magazine budget (`loaded > 6` and `3*(loaded-1) >= capacity`) and three private rounds per lease. Formal rotation and suppression floors remain unchanged.

## Tests

`OverwatchOpportunityTest` covers: role/duty/phase/age/lease gates; one-owner and three-round budget; reissued-plan deadline; current in-range confirmed contact; stale/unclear/NaN/one-sample rejection; held-contact stability; and low-ammo/reserve rejection. Existing `PersonalThreatBoundaryTest` remains unchanged.

## Real validation

Command: `gradlew.bat test build --offline --console=plain --rerun-tasks` in the isolated worktree.

First result: exit 0, `BUILD SUCCESSFUL`, 7 actionable tasks, 39 seconds. JAR: `build/libs/tacztactical-0.1.0-alpha.1.jar`.

## Adversarial review

The sixth test denies a mixed CLOSE_FIRE plan and checks the physical gates and floor at the shared authorization boundary. Its first run failed (exit 1, 1/850): covered was only checked at selection. The same test now passes unchanged: shared authorization checks live formal support both before selection and via `firePersonal`. Scan attempts are staggered by slot every four ticks. Once confirmed, a continuous track can keep looking between bullets instead of lowering to reset its delay every cooldown tick. An actual trigger still requires canFire, zero native cooldown and nextShot, plus the normal current body and sampled-ray checks. No private contact, aim or trigger attempt creates a receipt. The owner is locked even if sight is subsequently lost; this intentionally sacrifices possible handoff until the deadline rather than creating a rotating volley. This does not address short guns, unfit members, unsupported plans or a primary blocked by an ally.

Final isolated rerun of the same command: exit 0, BUILD SUCCESSFUL, 7 tasks executed in 43 seconds; 138 JUnit XML suites, 850 tests, 0 failures/errors/skips. Same JAR path. Tests exercise the policy and source wiring, not a live TaCZ simulation.

No client/server run was started by this worktree, so the policy is not claimed as in-game verified. The log evidence is a prior visible r30 run; a future real run should compare `TEAM_WATCH_CONTACT`, `PERSONAL_RETARGET watchPlan=...`, real `FIRE`, and deaths against the formal `TEAM_SHOT` floor.
