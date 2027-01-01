# r73–r74 干净 7v7 实机回归摘要

基线：主线 `fa1d24b`（含玩家接敌、转移掩护/COUNTER_TRANSFER/伤员限额、开局 scout、同墙 CQB 修复；玩家未入队）。两局均为标准中心 (8,74,78) 干净超平坦 `line_infantry` 7v7 纯 AI，`enableTeamWithdrawal=false`。

| 局 | 结果 | 时长 | 红/蓝存活 | 发射/命中 | 换弹 | 终局形态 |
|---|---|---|---|---|---|---|
| r73 `8898fb`/`8aa479` | BLUE_WIN | 3520 | 0/2 | 137/24，108/27 | 2/1 | 自然结束，无停火 |
| r74 `6a9b43`/`fb74d7` | BLUE_WIN | 1793 | 0/5 | 70/11，102/27 | 0/0 | 自然结束，无停火 |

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
