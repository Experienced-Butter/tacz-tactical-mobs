# R102 红队停滞 · 最终交接

## 目标与验收
调查用户对第 1 局 overwatch 12v12 镜像（红 `efa982`/蓝 `47eb17`，`docs/astra/visible-r102-12v12-overwatch-mirror-efa982.log`）的报告：“前期红队大部队没怎么动，只有小股部队真实交战；红队狙击手全程躲远处掩体后没有输出”。要求用 trace 取证、定位代码根因、做受约束修复与测试。

## 复核结论（数字与代码证据见 01 分析）
- “红狙击手整局零输出”不准确：三名红狙击手各开火 1 发（`417c3a@219`、`1323f9@222`、`2e6af3@279`）；前两发后 2 tick 蓝 `b25114`(SNIPER)@221、蓝 `7fc091`(ASSAULTER)@224 死亡且来源红队，归因高度吻合但日志无弹道 ID。`417c3a@241`、`1323f9@399` 随后阵亡。
- 但“长时间躲在后方无输出”成立：`2e6af3@279` 后 489 重伤后撤、552 `WOUNDED_REAR` 直到 3938 阵亡期间无 FIRE。相关 READINESS 只覆盖 570–763；`aimAge` 出现 49/187t、`requestedAim=true`、`fit=false`、`canFire=true`，不能推论为每 tick 持续 ADS。根因是：物理低姿默认走压制；`WoundedReserve` 在无受伤压力且距离 >32 格时拒绝压制；拒绝后没有角色射击回退，典型狙击距离又远超 ≤16 格切回直射的门槛，于是可见的远目标也陷入只报告/举枪的空等。
- “红队前期只有小股真实交战”成立但有战术/地形背景：前 900t 红/蓝开火 3:16、0:24、0:22；红 8/12、蓝 9/12 最终有开火；`SIGHT` 13:45、`COVER_UNAVAILABLE` 79:58、`TERRAIN_BLOCKED` 4:11，蓝方早期多发自 COVERING_FIRE/`visibleTarget=UNCHECKED`。不能把开火不对称直接等同于红方专属寻路死锁，也不能把 `RUN_WINDUP` 当作位移。
- 可确定的局部卡点：红突击手 `516811` 在 570–815 有 18 次 `FORWARD_BRAKE reason=route_rejected` 反复面向同一目标 `(-14.50,67,-19.50)`，随后 824 阵亡且 0 开火；候选排序没有记住刚被导航拒绝的终点。

## 已完成改动
- `d886c5f`（分支 `astra/r102-overwatch-red`）→ 主线 `d873e87`：
  - `runtime/WoundedCombat.java`：新增 `areaRole`（低姿区域压制不对 SNIPER 开放）与 `directAim`（真实可见 + LAST_STAND，或 REAR/STRANDED 且后方稳定 ≥20t）；`defend` 使用二者，保留首次接触/撤离期 >16 格不举枪、无视线不举枪、角色射程与 `WoundedPolicy.fire` 真实限制。
  - `runtime/ShortRangeCombat.java`：成员级 `RejectedBounds` 只在同一近起点（位移 ≥2 格即清）记最多 6 个被 `toPost` 真实拒绝的目标方块 48t；候选/开局过滤排除它们，让已有合法备选有机会被选中；无备选仍刹车，不授予移动/路径许可。
  - 新增 `R102RedStallTest` 6 项，旧测试断言未改。

## 检查与实际结果
- 中断前代理本地：196/1250 全绿（未提交）。
- 主代理独立强制全量（隔离树）：exit 0，196/1250；主线合并 r102+r104 后强制全量：exit 0，197 套件 / 1255 项，0 失败/错误/跳过，JAR 1,185,450 字节，SHA-256 `CEEAFD6456F157D1C67EF2F1C07B166419C548366357C08638D89B1451E6457A`。
- 中断原因：平台 `INVALID_REQUEST`（步骤 30，turns=1），非上下文满；已人工接管，不冷恢复会话。

## 剩余工作与第一步
1. 用当前主线重启服务端，开同编成 overwatch 12v12 镜像（平原、BROKEN 也可），在客户端人工观察：红狙击手重伤低姿/后撤后若 `SIGHT` 真实可见且目标在角色射程内，能否按 27t 瞄准后真实 M700 开火/耗弹/伤害；无视线时是否不再空瞄。
2. 观察红突击手是否还会对同一拒绝目标无限 `route_rejected`；如有实际可走备选应换站，若地形无备选仍会停（已知边界）。
3. 尚未修：红步枪手 `a77f02`/`8f7d20`/`8bab04` 的迟开火或 0 发、普通步枪手支援站 `COVER_UNAVAILABLE UNREACHABLE`、红方前期 SIGHT 偏少的根本原因；r105 蓝狙击健康状态 `clear=false` 不换位亦未覆盖。
4. 用之后 r105/r104 代理返回结果做合并复建与回归，不改旧断言、不 push。

## 约束与教训
- 归因限制：DAMAGE/DEATH 无射手 member，狙击击杀是 victimAim+来源+2t 推断；READINESS 是采样不是逐 tick。
- 不伪造 LOS/耗弹/伤害，不为统计好看放宽真实路径/压制条件；不把“红队输”简单归因成单一 bug。
