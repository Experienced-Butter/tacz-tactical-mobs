# 交割：r52后方接替推进

## 目标与验收
- 用户观察：红突击突破有效但后方不跟进、顾着躲掩体；r52健康后方满弹三人长期停z48–53，蓝最后4血步枪z107，约1894 tick无新增实弹。
- 验收：正式 `FLANK/PRESSURE/stalled_bound` 且机动组全失能、三次真实拒绝后，健康RIFLEMAN/MG/队长可凭真实surveyed路径接替推进到自身有效射程；r51过伸仍禁，不造FIRE/不独立换弹。

## 已完成改动
- 分支 `astra/rear-followup`，基线 `5f7430e`，未提交草稿：`LeaderlessAdvance.java`、`LongGunStandoff.java`、`NoPlanWindow.java`、`TeamPhaseDirector.java` 及新 `RearFollowupTest.java`。
- 初稿构建产物 `build/libs/tacztactical-0.1.0-alpha.1.jar` 930396 bytes（20:21:26）；JUnit报告157套件/956项/0fail/error/skip（20:21:55）。

## 未完成/风险
- 代理被平台 INVALID_REQUEST 中断，未自行提交，未写原定文档，未实机。
- 主线接管：审核、补文档、提交分支、主线独立强制构建、真实r53验收；若未及时跟进则继续定位不能只凭离线通过。
- 方向：RELIEF只对drafted bound窗口及RIFLEMAN/MG/CAPTAIN开放，不自带开火权；关键风险是窗口过窄/rigid不覆盖其他真实僵局，以及r51 standoff与有限接替的交互。

## 下一步第一步
主线在隔离worktree提交现有草稿与文档；cherry-pick主线后强制test build；重启专服最新JAR，干净场地自然r53观察 `REAR_RELIEF_ADVANCE`/真实FIRE、r51过伸不回退。
