# r91｜分析交接

> 最终状态（2027-01-02 UTC+8）：`.astra-worktrees/stalemate-followup-b` / `astra/stalemate-followup-b`，基线 `4fdbea5`，源码及九项新测试 `c6872ba`；全量离线 189 套件 / 1178 项通过。下文为原始分析快照，行号、分支和待办对应当时状态。已复核实际普通掩体调用链；未启动游戏，主代理下一步合并复测后重跑同局。详见 [验证交接](HANDOFF_STALEMATE_FOLLOWUP_03_VERIFICATION.md)。

2027-01-02（UTC+8），`.astra-worktrees/stalemate-followup`，`astra/stalemate-followup`，基线与 HEAD `706f387`，初始 git status 干净。目标：查清破局后回退、选人及拒绝，已定位；未改源码、未编译或启动游戏。草稿只有本交接和步骤日志。

## 实测日志复核

- 对 `docs/astra/visible-r91-hills-long-8da041.log` 按键值聚合，减 ARENA_START=170720。无 ARENA_RESULT；红蓝 FIRE 104/35，最后 L11157 +8029 是 **057c1c** 的 51.06 格压制射击（visibleTarget=UNCHECKED），不能当作推进者看得到或命中。蓝阵亡 +245/600/640/663/813/1077，红 +322/939（L943–3357）。终场 111:24 血和命中 24:9 为主代理记分读数，此文件无 redHealth 终场记录，不能伪称从该字段算出。
- 蓝独存 ce7d70，slot6 ASSAULTER，HK MP5A5 30 发，(-8.49,68,-67.41)，STRONGPOINT_WAIT；+1077 后其 356 条 ARENA_LOCAL_LANE direct 都是 OUTOFRANGE，range=21（L10826、11616–21）。Role.java:4 将其归 CLOSE，StalemateBreaker.java:74–86 本就排除，不是缺弹或必须解锁；180 次 no_eligible_gunner 正确但重复。红末次五人 direct/area 也全超距（L11623–29）。有新鲜目击，不足以证明蓝站点不可达，更不能跳过射界/地形或判胜。
- 红 26 started/26 arrived 全是 slot0 7a2204，水平 4.09–4.86，均值 4.78923；逐次配对有 **25/26** 在下一 tick 同人 COVER_FRONT_HOLD return。L10782 +7700 z=-116.60 → L10824–25 +7741 release/arrived z=-111.91 → L10827–29 +7742 return/TERRAIN_PATH 5 步 RUN 到 z=-116.50 → L10852–78 重规划 → L10902 +7782 z=-116.52 → L11104 +7988 从 z=-116.81 又出发（这次 x=-19，不是完全相同格）。
- 每次红 started 之前最近的 TEAM_MEMBER_READINESS，五人各 26 次 ready/fit、有弹、非 reload/draw/bolt；L11624–28 依次为 7a2204/5fd647/ee832c/a514b4/057c1c，31/30/6/25/22 发。ee832c 是近战霰弹。采样不等价于每 tick 的路径、占位和锁判定；其余三名远程无须被锁也会饿死：Encounter:46 LinkedHashMap → SquadManager:328–330,406 按序 → GunnerBrain:51 → StalemateBreaker:155,192–195 首个成功者清 offer。
- 对照 `docs/astra/visible-r90-sniper-standoff-c90b59.log`：L2510 BLUE_WIN，记分 ticks=1120（相对开始 +1150），8 次 FIRE role=SNIPER，8 PERCH/10 REPOSITION，红 +1083/+1123 因 no_eligible_gunner 拒绝。保留角色、安全和 40t 重试；只降同因日志频率。

## 因果与范围

CheckedWalk:68–70 同格且距中心≤0.6 可停；StalemateBreaker:162,213–228 终止即释放占位、nextMove=now，未交接前进成果。TeamPhaseDirector:3481–85 普通兜底（GunnerBrain:120,249–269 也共用）→ CoverFront:87–129 exposed 后从身后找 refuge 并 toStation RUN，射界只是偏好，正对应 return。不是 FieldReload、强指令或 Team Recovery 新建路径；TerrainWalker 执行的是明确指定的后方终点。没有证据需要挪全队 anchor 或修改 ForwardHold/SupportStation。

下一步第一步：在 StalemateBreaker 与 CoverFront 间加限时、仅过滤后方普通恢复目的地的逐人进展记录；给真实终点留容差、细分短步、同因日志节流，避免首位垄断，并新增独立测试。保持枪态、撤退、伤员、占位、安全节点、200t 定义；不可达不造火力/结果。可直接接手，风险是其他显式调度仍可改位，需主代理实机复测。
