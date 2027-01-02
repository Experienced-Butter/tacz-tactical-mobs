# R102 红队停滞：分析、修复与实机复测计划

## 事实底稿
- 对局：`docs/astra/visible-r102-12v12-overwatch-mirror-efa982.log`；overwatch 镜像，12v12，红 `efa982`/蓝 `47eb17`；自然 `BLUE_WIN ticks=3908`，红 0/蓝 3，红 35 发/蓝 86 发，红 33 中/蓝 36 中。
- 红狙击手共 3 发：`417c3a@219`（56.18 格）、`1323f9@222`（38.33 格）、`2e6af3@279`（59.37 格），均 SUCCESS、`adsReady=true`、`aimTicks=27`。蓝 `b25114@221`、`7fc091@224` 死亡且 `sourceSquad=efa982`，与射击时刻 +2t、victimAim 匹配。
- `417c3a@241`、`1323f9@399` 阵亡。`2e6af3`：368/448 `SNIPER_HOLD clear=false pressure=true`；489 WOUNDED_RETREAT；552 WOUNDED_REAR 到 `(-32.23,68,-24.54)`；775 LAST_STAND 同 NO_COMMANDER；直至 3938 阵亡无 FIRE/HOLD/TURN/REPOSITION。`canFire=true/fit=false/requestedAim=true`，`aimAge` 采样到 187+。
- 红方 FIRE：0–300t=3（全狙击），300–900t=0，首个红步枪手 937t。红 8/12 开火，蓝 9/12。红 516811 在 570–815 连续 18 次 `route_rejected` 同一目标直到 824 阵亡；`71021c` 0 发@639；`a77f02` 0 发@924；`8f7d20` 首 2560；`8bab04` 首 3223。

## 根因与修复（`d873e87`）
1. **低姿重伤狙击手空瞄/无输出**：`WoundedCombat.defend` 原以 `low` 作为区域压制条件，远距狙击手在 `WoundedReserve`（未受压力且 >32 格必拒）打不开压制窗口，又没有角色直射回退；`FireControl` 为真实保护不允许放行。修复：`areaRole` 不把 SNIPER 划入区域压制；`directAim` 只给真实可见目标（LAST_STAND 立即、REAR/STRANDED 等 20t 后方稳定），首次接触/撤离期 >16 格不举枪；无视线不举枪不开火；其余角色、射程、ADS、弹道与伤害全部沿用 `WoundedPolicy`/`FireControl`。
2. **受阻强点反复重试**：`ShortRangeCombat` 在 `toPost` 真实失败后只刹车并清站点，下一轮仍可能选回同一终点。新增成员级 `RejectedBounds`：同一起点 2 格内记忆至多 6 个被拒方块 48t，候选复用与开局选点过滤；不改变移动授权/安全步/占点归属。无合法备选时照常停下。
3. **未修/边界**：普通步枪手的 `UNREACHABLE`、迟开火、a77f02 静止、红方 SIGHT 偏少不在此修；健康狙击手 `clear=false` 不换位（r105 蓝 sniper）不在此修。

## 测试与实机复测
- `R102RedStallTest` 6 项：低姿重伤 sniper 无区域压制仍可在 LAST_STAND 真实可见时直射；仅报告不举枪；其他角色/后方 20t 不变；被拒候选换站；无备选停下；负坐标与成员隔离。全量 197/1255 全绿。
- 主代理待做：重启服务端 → 同编成 overwatch 12v12 镜像 → 客户端人工观察；在 trace 核对 `WOUNDED_REAR/LAST_STAND` 后 `SNIPER` 的 `FIRE personal/result=SUCCESS`、`aimTicks≈27`、`adsReady=true`、`targetDist` 与 `SIGHT` 可见性、`roundsBefore/After` 真实扣弹；核对 `FORWARD_BRAKE route_rejected` 是否换目标/不再同点循环；确认自然结束、无新停火或误开火。
