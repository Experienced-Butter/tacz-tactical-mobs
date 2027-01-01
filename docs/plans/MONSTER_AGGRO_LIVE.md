# 普通怪防御实机证据与崩溃修复（非竞技场 PATROL）

## 场景

在修正后的 Redstone Ready 超平坦世界，使用专服 RCON 部署临时普通遭遇（非竞技场）：

`execute positioned 8 56 65 run tacztactical squad spawn 1 7 line_infantry`

实际生成2人 `ca0ca3`：RIFLEMAN `672005`（M4A1，30发）、ASSAULTER `3870ce`（HK MP5A5，30发），状态 `PATROL`。夜间用命令生成真实 `minecraft:zombie`、`minecraft:skeleton`、`minecraft:spider` 各一只靠近阵位；未直接伤害它们、未设置血量或人工扣弹。

## 首次运行：真实崩溃

提交 `840a1f1` 的服务端在 `MonsterDefense.tick(MonsterDefense.java:58)` 抛出：

`java.lang.NullPointerException: Cannot invoke "com.example.tacztactical.core.WeaponKnowledge.primary(long)" because "m.local" is null`

调用链 `GunnerBrain.tick:45 -> SquadManager.tickSquads:382 -> SquadManager.tick:213 -> TacticalEvents.tick:63`。崩溃报告：`run/crash-reports/crash-2027-01-01_19.46.55-server.txt`；`run/lead-server.out.log` 与 `run/logs/latest.log` 保留堆栈。非竞技场 PATROL 没有对手，`Encounter.Member.local` 在未接触正式对手时是 `null`；原离线合成测试只验了策略静态函数，没有走到真实 tick 的瞄准延迟计算，因此漏掉此空值。

## 最小修复

主线提交 `54a6a5f`：`MonsterDefensePolicy.advice(WeaponKnowledge local, long now)` 在 `local == null` 时调用既有 `TacticAdvisor.advise((WeaponCategory) null)`，回退为 `CAUTIOUS_MID`；`MonsterDefense.tick` 通过该 helper 计算瞄准延迟。新增 `MonsterDefenseTest.missingOpponentKnowledgeIsCautiousRatherThanCrashingPatrolDefense`。缺失对手知识不再崩溃，也不伪造武器信息或跳过真实姿态/瞄准/射击检查。

## 修复后的实机正例

专服重启后同一临时小队保持 `PATROL`，新 JAR 不再崩溃。真实 `FIRE` 回执（原始摘录：`docs/astra/visible-monster-defense-ca0ca3.log`）：

- ASSAULTER `3870ce`，`tacz:hk_mp5a5`，`intent=MONSTER_DEFENCE`，`result=SUCCESS`，`roundsBefore=30/29/28`，对 `victimAim=d88d69` 三发，实际瞄准点距离 `2.53/2.53/2.34`；
- 同一 ASSAULTER 随后两发，`roundsBefore=27/26`，对 `victimAim=0ccad3`，距离 `5.14/5.19`；
- RIFLEMAN `672005`，`tacz:m4a1`，`intent=MONSTER_DEFENCE`，`result=SUCCESS`，`roundsBefore=30/29/28`，对 `victimAim=9ea644` 三发，距离 `1.04/1.04/2.12`。
- 共8次真实成功扣扳机，MP5 5发 + M4A1 3发，`roundsBefore`逐发递减显示真实弹耗；之后查询三种测试怪物均已不存在（`No entity was found`），两只 Pillager Health 均为 `24.0f`（未受伤）。这验证了普通怪靠近时，空闲 PATROL 成员可真实瞄准/开火/耗弹并清除威胁；也验证了普通怪被实弹击中后没有把小队作为可追击目标造成伤害（事件取消与清理逻辑的离线测试另行覆盖，单局无伤不作为孤立证明）。
- 该场景没有正式 PvP 目标，只验证 PATROL 自卫正链；正式交火中“打怪不抢正式计划/保底”仍需遵守后续竞技场回归，不能由本场景宣称已验。
