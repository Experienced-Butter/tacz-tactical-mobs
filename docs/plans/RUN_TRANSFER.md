# 长枪超距自主转移：真实持续 RUN

## r45 实机证据

基线 `b4b2ef7`，原始日志 `docs/astra/visible-r45-neardefence-753f9c.log`（RED_WIN620红6蓝3；红94发15中、蓝45发5中）。用户反馈后方队员“慢悠悠走且不开枪”；`LeaderlessAdvance.walk`已在`4627520`改为`MovementState.RUN`，但r45证明只RUN一瞬：

- 红RIFLEMAN `9e2024`：49576 `NO_PLAN_ADVANCE`、TERRAIN_PATH(goal23.5,73.5, steps29)、MOVE_MODE WALK→RUN、RUN_WINDUP；49578 READINESS movement=RUN；49581 RUN_READY pos(29.16,56,71.92) **同tick立刻 RUN→WALK**；49583 READINESS WALK、SIGHT、49585 OPEN_PRONE。下一次NO_PLAN_ADVANCE到49608才再起RUN，49612 RUN_READY又同tick WALK。48tick只移动约1–2格。
- `08ef74`49578起RUN、49583 RUN_READY→WALK；`2b4f24`、`f9c496`同样反复。全局RUN_WINDUP95/RUN_READY69，但大量RUN很快回落；r45结束时红长枪最终有实弹（9e2024 5、2b4f24 6、12acc5 6、08ef74 42），所以问题不是全程不开火，而是超距转移速度/步态纪律不达标。

## 根因

1) TaCZ的`State.canFire`把“正在冲刺/冲刺锁定”与真实枪械不可射混在单一布尔中；`RUN_READY`后`ready`为false，长枪的`LeaderlessAdvance.equipped(...ready...)`因此拒绝继续当前leg，后续`TeamPhaseDirector.execute`释放路径并经普通GunnerBrain回落WALK。
2) `TerrainWalker`在短步对齐/中间路径节点只调用`stand()`/硬编码WALK速度；GunnerBrain的共享`movement(WALK)`会将RUN步态取消。导航路径短暂`isDone`时也可能叠加覆盖。

## 修复

- `TaczGunAdapter.State`增加` sprintOnlyLock`（只读快照字段，保留旧构造重载为false）：仅当除冲刺外其余条件都已满足（已拔枪、未reload、冷却0、非拉栓/上膛、有弹/膛内弹、无过热锁）时才标true；`canFire`本身保持严格不变，仍不在sprint时返回true。这是对现成TaCZ证据的细分，不把其它枪械锁当冲刺锁。
- `LeaderlessAdvance.continuingRun`只允许**已有同一leg、同一目标、仍在有效时间/路径身份**的成员在`sprintLockOnly`成立时继续RUN转移；不授予FIRE、不启动新leg、不改变`equipped`对健康/危险/弹药/射程/报告的原始要求。`TeamPhaseDirector`把`ready || continuingRun`传给`equipped`仅用于保持当前转移；真正开火仍必须通过FireControl/原ready路径。
- `TerrainWalker`以`LeaderlessAdvance.Leg`对象身份绑定transfer，`transferring(leg)`同时要求goal同一对象、mode RUN、未parked、failures<3。短步/中间节点：
  - `GunnerBrain.transferPace`只在原`m.movement==RUN && m.runGaitActive && !m.runTurning && p.isSprinting()`时返回RUN，否则WALK；转向急变仍调用原`startRunWindup`，绝不绕过起跑/转向安全，也绝不把RUN当开火。
  - `beginStep`/`steer`在transferSegment时只保持步态/导航速度而不停RUN；`dispatch`后按transferPace设置速度。
  - `bridgeProbe`仅允许transfer、RUN、nav done、issued>0且issued==cursor的已完成中间探头短暂桥接；新段、失败、未完成/未接受、非transfer或parked仍stand。
  - 换目标/到达/失败/释放/身份替换都令transferring false；`release`仍按原所有权/规避规则停止或归还。
- `TaczGunAdapter.State`旧构造重载保持兼容；未改压缩/反序列化或资源，不改GUN/TaCZ伤害/射速/散射。

## 验证与限制

隔离树执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL，7任务，约40s；JUnit XML 146套件、899测试，失败/错误/跳过均0；JAR 887831字节，SHA-256 `24A5192683BBB9705C104AD6481D667C361E367BEA732AF12B452E3CD0168692`。新增`RunTransferTest` 5项覆盖：r45 sprint-only不取消自己的RUN且canFire仍false；短步pace需真实sprint且不覆盖转向；仅完成中间探头可桥接；换目标/到达/parked/failure/release立即失效；reload/空匣/受伤/冷却/危险/射程仍否决；反射仅用于测试播种内部状态，不加生产测试setter。

本轮未启动游戏。测试验证纯状态/步态与接线，不等于服务器真实导航/视觉速度；需下一局实机核对RUN_WINDUP→RUN_READY后的MOVE_MODE不回落WALK、TRANSFER_GAIT显示真实sprint/turning/navDone、位置连续前进到有效射程、IN_RANGE停止转移后真实FIRE，且目标变更/受击/计划收回时立刻停RUN/WALK。若仍慢，先核对TERRAIN_STUCK/shortStep/`transferring`失败原因，不能直接把全局RUN打开或伪造移动射击。

## 首次实机边界（r46）

主线集成 `22a359d` 后第一局，同一 Redstone Ready 超平坦世界：`docs/astra/visible-r46-runtransfer-f18f47.log`，BLUE_WIN961红0蓝2；红179发19中、蓝181发24中，双方各3次换弹、全局4次真实RELOAD_DONE。`NO_PLAN_ADVANCE=8`、`TRANSFER_GAIT=3`、`RUN_WINDUP=121/RUN_READY=77`，真实FIRE360次。

- 蓝步枪b5e10a：66104 NO_PLAN_ADVANCE启动，66109 RUN_READY后**保持RUN到66120**；位置从66104(-27.39,56,83.35)到66120(-23.60,56,81.40)，约4.2格/16tick，明显快于r45慢挪。66120因下一段转向触发RUN_WINDUP，66121才RUN→WALK；66144再次RUN，66149到点/转向再停。66112 TRANSFER_GAIT证实`movement=RUN,sprint=true,turning=false,navDone=false`。它最终成功FIRE30次，推进后66329首发、66651末发，66805阵亡。
- 蓝MG8d4515：66114/66690 TRANSFER_GAIT均为RUN/sprint/turning=false/navDone=false；最终成功FIRE52次（推进后66735首发，66906末发，存活）。蓝MG a2fcb8 75发；红步枪73430f 33发；红步枪a8dd75只1发后阵亡。说明多条RUN转移确实连通到真实停步接战，而不是仅位移/标签。
- 限制：本局`NO_PLAN_IN_RANGE=0`，因此没有通过该trace事件直接记录“最后一次转移转成IN_RANGE”的精确边沿；真实FIRE是该成员实际成功实弹，不能仅凭事件推断其站位是否已进入射程。RUN持久性已获得真实保持段，但转向/新leg仍会windup短暂WALK（安全转向策略），不是全程一条直线持续RUN；r46红仍0:2落败，胜率未因此改善，需更多局验证稳定性与性能。
