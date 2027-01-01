# 干净超平坦竞技场基线与r50/r51实机记录

## 场地布置（r50/r51起）

r41–r49的人造墙污染样本已作废，不再用作平衡基线。纯无掩体超平坦会被 `BattlefieldPlanner` 的 `shelter > 0` 规则拒绝；正确做法不是横墙切开阵线，而是只在双方身后与战场中点放短掩体。

- 超平坦：bedrock/stone/sandstone，y56为地表；竞技场中心 `(8.5,74,78.5)`。
- 红方身后短掩体：`x=4..10, y=56..58, z=49`（7×1×3）。
- 蓝方身后短掩体：`x=6..12, y=56..58, z=107`（7×1×3）。
- 中央短掩体：`x=7..9, y=56..58, z=78`（3×1×3），只打断中央直射。
- 旧r49的 `z=68/88` 柱已清除；`z=78` 中央柱保留。

离线用真实 `TerrainSurface/BattlefieldPlanner` 模拟，r50在专服实际部署与预测一致：

- 红：`(8,53),(6,53),(8,51),(8,55),(10,53),(6,51),(6,55)`（z51–55）；
- 蓝：`(9,103),(7,103),(9,101),(9,105),(11,103),(7,101),(7,105)`（z101–105）；
- separation `50.01`，openingRange `target_48_54`，coverRed `0.11`、coverBlue `0.09`，blockedOnAxis2，elevation0。
- 两队全部在各自身后短掩体靠战场的一侧（红z≥51>49；蓝z≤105<107），中央柱在两队之间；无横墙穿插队伍或切断出生区。r51沿用同一场地且未再改块。

## r50（main `caf94e9`，JAR908,309）

原始trace：`docs/astra/visible-r50-centercover-382c1b.log`（2559行）。自然终局 `RED_WIN ticks=1005 red4 blue0`；红113发21中、蓝97发12中；红换弹3蓝0。

- `WOUNDED_RETREAT=3`、`WOUNDED_REAR=2`、`WOUNDED_NO_ROUTE=4`、`WOUNDED_LAST_STAND=2`。
- 真实 `FIRE wounded=true result=SUCCESS`：红CAPTAIN `b1e770` M4A1 SUPPRESSIVE 27发；红RIFLEMAN `7bdd05` M4A1 18发；红ASSAULTER `5491f6` MP5 6发。新增了ASSAULTER SPRAY/MP5的实机正例；手枪仍无重伤压制正例。
- 本局没有独存队长（红4存活结束），所以 `LAST_SURVIVOR_ADVANCE/IN_RANGE=0`，不构独自存修复的实机正例。
- `WOUNDED_NO_ROUTE=4`仍说明可达后翼点/路径/占点/卧姿窗口有降级，不能把降级都算成功；但其中的MP5仍完成了真实wounded压制。

## r51（main `caf94e9`，同一干净场地）

原始trace：`docs/astra/visible-r51-centercover-950d0d.log`（3314行）；用户截图 `docs/astra/visible-r51-screenshot-19.41.06.png`。自然终局 `RED_WIN ticks=1571 red3 blue0`；红269发26中、蓝266发19中；红换弹7蓝5。

### 用户观察：红队长枪手前伸到敌突击威胁旁

截图时刻约tick116600（r51从19:40:43到19:42:06，截图19:41:06）。日志核对：

- 红MACHINE_GUNNER `cebc4c`出生 `(6.5,55.5)`，在正式计划 `TEAM_ASSIGN` 116432之前已有 `NO_PLAN_ADVANCE/OPEN_LINE_ASSIGN/CONTACT_RETREAT/RUN`，116242→116427移动至 `(18.50,61.15)`；116447卧倒，随后位于 `(18.73,60.22)`，距红出生点横向约12格、前伸约5格。
- 红RIFLEMAN `686bd8` 出生 `(6.5,51.5)`，同样在116432计划前经 `OPEN_LINE_ASSIGN/NO_PLAN_ADVANCE/RUN` 移到右侧前翼 `(22.48,58.38)`，一直待机到116610才开火。
- 蓝ASSAULTER `28fdbb` 从 `(12.48,82.83)` 于116615起RUN冲向红阵线，116627到达 `(12.50,79.62)`、116637到 `(13.35,76.28)`，116640阵亡于 `(13.46,76.07)`。它与红MG的最近距离约18–23格（非字面贴脸，但已进入其突击逼近/伤害范围）；红MG在116556/116563受击降至重伤 `WOUNDED_NO_ROUTE`。
- 红MG在116543–116552仍以M249 AIMED_FIRE打约43–44格外的蓝后排CAPTAIN `f1b8fb`；116586–116603继续对约44格外SUPPRESSIVE；直到116610才转而压制近处约24.73格外目标，距离随后24.67→19.04。红RIFLEMAN `686bd8` 也直到116610才以M4A1 AIMED_FIRE打 `28fdbb`（26.41→20.96格）。红MG最终116787阵亡，红RIFLEMAN幸存。
- 结论：这是两个独立但叠加的缺陷——①长枪手在正式计划前被自主前压/开阔线队形带到右侧前翼危险位置；②近距真实突击手威胁下仍先追远距后排目标，转火过晚。前者交 `astra-longgun-standoff` 修位置/队形/前伸纪律；后者交 `astra-assault-focus` 修近敌优先，不动对方范围避免重复。
- r51仍未覆盖独存队长（红3存活结束）； `LAST_SURVIVOR_ADVANCE=0`。需要正确修复后再多局干净实机复核。
