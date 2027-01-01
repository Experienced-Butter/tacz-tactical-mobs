# r73–r74 干净 7v7 实机回归摘要

基线：主线 `fa1d24b`（含玩家接敌、转移掩护/COUNTER_TRANSFER/伤员限额、开局 scout、同墙 CQB 修复；玩家未入队）。两局均为标准中心 (8,74,78) 干净超平坦 `line_infantry` 7v7 纯 AI，`enableTeamWithdrawal=false`。

| 局 | 结果 | 时长 | 红/蓝存活 | 发射/命中 | 换弹 | 终局形态 |
|---|---|---|---|---|---|---|
| r73 `8898fb`/`8aa479` | BLUE_WIN | 3520 | 0/2 | 137/24，108/27 | 2/1 | 自然结束，无停火 |
| r74 `6a9b43`/`fb74d7` | BLUE_WIN | 1793 | 0/5 | 70/11，102/27 | 0/0 | 自然结束，无停火 |
| r75 `edb76a`/`728952` | BLUE_WIN | 1896 | 0/5 | 81/13，105/29 | 0/0 | 自然结束，无停火 |

## r73（`docs/astra/visible-r73-late-cover-cqb-8898fb.log`）

- `FIRE=245`：COUNTER_TRANSFER 101、AIMED 56、COVERING_FIRE 42、AREA_POINT 9、DIRECTIONAL 11、SUPPRESSIVE/aimed 25、WALKING_FIRE 1；`wounded=true=0`。
- `CQB_PLAN=1/CQB_CONTACT=1/CQB_FLANK=1/CQB_REJECT=2/CQB_SORTIE=1/HANDOFF=1`；同墙4.41格、activeFire=2，持续5tick后合理reassess，planner_refused后1步受控sortie并回到近战。
- `TEAM_PHASE=19`、`FORWARD_HOLD=37/FORWARD_APPROACH=50/STRONGPOINT_WAIT=161`、`SUPPORT_STATION_RUN=16`、`TEAM_RECOVERY=441/DENY=150`、`COUNTER_TRANSFER=101`、`WOUNDED_RETREAT=5`、`RETREAT_TEAM=0`。

## r74（`docs/astra/visible-r74-regression-6a9b43.log`）

- `FIRE=172`：COUNTER_TRANSFER 54、COVERING_FIRE 53、AIMED 53、AREA_POINT 7、WALKING_FIRE 1、DIRECTIONAL 4；`wounded=true=0`。
- `CQB_PLAN=1/CQB_CONTACT=1/CQB_END=1/CQB_REJECT=2/CQB_SORTIE=1/END=1`；同墙冲突能规划/重评/个人sortie并回交近战，没有卡死。
- `TEAM_PHASE=20`、`FORWARD_HOLD=11/FORWARD_APPROACH=19/STRONGPOINT_WAIT=115`、`SUPPORT_STATION_RUN=14`、`TEAM_RECOVERY=286/DENY=92`、`COUNTER_TRANSFER=54`、`WOUNDED_RETREAT=5`、`RETREAT_TEAM=0`。

## 结论与边界

连续两局均无满血站桩、无 tick~2200 后的全员停火；开局 scout、转移期对手压制（COUNTER_TRANSFER成为主要内容）、静止队友 COVERING_FIRE、CQB/受控sortie均真实出现并与成功弹量/名额对应；伤员区域压制不再成为火力大头（两局均0）。仍需更多不同出生/地形/编成局检验稳定性；`WALKING_FIRE`仍很少，后续可专门评估行走交替掩护的窗口；玩家入队继续搁置。

## r75 追加（`docs/astra/visible-r75-regression-edb76a.log`）

- 自然 **BLUE_WIN 1896，红0/蓝5，红81发/蓝105发、红13中/蓝29中**；`FIRE=186`：COUNTER_TRANSFER 59、COVERING_FIRE 59、AIMED 47、AREA_POINT 8、WALKING_FIRE 4、DIRECTIONAL 7、`wounded=true` 仅2；`WOUNDED_RETREAT=7`。
- `CQB_PLAN=1/CQB_CONTACT=1/CQB_END=1/CQB_REJECT=2/CQB_SORTIE=1/END=1`、`TEAM_PHASE=17`、`TEAM_RECOVERY=314`、`FORWARD_HOLD=15/FORWARD_APPROACH=25/STRONGPOINT_WAIT=191`、`SUPPORT_STATION_RUN=13`。三局连续自然结束，无停火/满血站桩；COUNTER_TRANSFER与COVERING均成为主要火力来源。

## 12人 Phase1 验证

主线独立执行 `gradlew.bat test --offline --console=plain --rerun-tasks --tests com.example.tacztactical.core.SquadCapacityPhase1Test --tests com.example.tacztactical.core.strategy.LargeBattleRosterTest`：exit 0，BUILD SUCCESSFUL 29s；`SquadCapacityPhase1Test` 4项、`LargeBattleRosterTest` 12项，失败/错误/跳过均0。验证显式 `SquadCapacity.LARGE_BATTLE(12)` 纯策略容量、精确1–12编成、唯一队长、重复专家、multiset/seed与TacticalRoster大模板保留；如 `SQUAD12_PHASE1.md` 所述，命令/竞技场/部署/存档接线仍属后续阶段。

## r77 最新主线回归（`docs/astra/visible-r77-regression-8fd6a8.log`）

合入 `LateRangeRecovery`（180套件/1110项全绿）后标准7v7纯AI：自然 **BLUE_WIN 1830，红0/蓝3，红65发/蓝77发、红21中/蓝26中**，无停火。`FIRE=145`：COUNTER_TRANSFER41、COVERING_FIRE28、AIMED56、AREA_POINT9、DIRECTIONAL3、wounded=true共4（区域2+具名2）、MONSTER_DEFENCE3；`TEAM_PHASE=25`、`FORWARD_HOLD=17/FORWARD_APPROACH=34/STRONGPOINT_WAIT=102`、`TEAM_RECOVERY=229`、`SUPPORT_STATION_RUN=8/END=8`、`WOUNDED_RETREAT=3`。本局未进入同墙CQB（`CQB_*=0`）或2–3人纯长枪残局（`LATE_RANGE_*`无事件），因此仅作为最新合并构建的正常回归，`LATE_RANGE` 仍需定向残局实机正例。

## r78 人工验收局（`docs/astra/visible-r78-manual-ef3c79.log`）

最新主线（`3946149`+文档）标准7v7纯AI人工旁观：自然 **BLUE_WIN 1834，红0/蓝3，红71发/蓝84发、红17中/蓝28中**，无停火。`FIRE=155`：COVERING_FIRE50、COUNTER_TRANSFER42、AIMED40、WALKING_FIRE7、AREA_POINT10、DIRECTIONAL6、`wounded=true=0`。`CQB_PLAN=2/CQB_CONTACT=3/CQB_END=2/CQB_SORTIE=4/CQB_SORTIE_END=2/CQB_REJECT=5`；`TEAM_PHASE=19`、`FORWARD_HOLD=10/FORWARD_APPROACH=19/STRONGPOINT_WAIT=95`、`SUPPORT_STATION_RUN=11/END=11`、`TEAM_RECOVERY=388`、`WOUNDED_RETREAT=5`。本局同墙CQB/受控sortie多次出现且结束自然；未出现 `LATE_RANGE`/`LAST_SURVIVOR` 事件（红方最后独存队长后很快阵亡），两类残局正例仍待补。

## r79–r80 5v5 定向残局样本（未触发 LATE_RANGE/LAST_SURVIVOR）

- r79 `9b678f`/`689821`（`docs/astra/visible-r79-5v5-9b678f.log`）：BLUE_WIN2018，红0/蓝2，红54发/蓝53发、10中/16中；自然结束。`LATE_RANGE=0`、`LAST_SURVIVOR_ADVANCE/IN_RANGE=0`；最后红存活者为ASSAULTER 779296（非长枪/队长），红CAPTAIN在1473、MG/步枪更早阵亡；`CQB_SORTIE=4`、`CQB_PLAN=0`、`COUNTER_TRANSFER=45`、`COVERING=23`。
- r80 `033798`/`110929`（`docs/astra/visible-r80-5v5-033798.log`）：RED_WIN1468，红3/蓝0，红40发/蓝46发、18中/10中；自然结束。`LATE_RANGE=0`、`LAST_SURVIVOR_ADVANCE/IN_RANGE=0`；最后蓝存活者fbd675为RIFLEMAN但红方已获胜前未进入独存/纯长枪2–3人窗口；`COUNTER_TRANSFER=25`、`COVERING=14`、`CQB_PLAN/SORTIE=0`。
- 两局均无停火、无满血站桩，但 `LATE_RANGE` 与 `LAST_SURVIVOR_IN_RANGE` 的实机正例仍未捕获；离线 `LateRangeRecoveryTest`/`LoneSurvivorTest` 通过不能替代这两项实机归档。
