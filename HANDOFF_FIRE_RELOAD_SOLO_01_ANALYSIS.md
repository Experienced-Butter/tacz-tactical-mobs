# 01 分析 · 2027-01-02 03:15 +08

**最终状态（2027-01-02 +08）**：`.astra-worktrees/fire-reload-solo-c` / `astra/fire-reload-solo-c`，`b397e05` → `045cdeb`。R1/R2/R3 已接线；已有枪线时不因名义机会而盲移，保留真实武器与任务限制。全量强制重跑 exit 0，183 套件 1143 项全过，无未提交源码；见 [验证记录](HANDOFF_FIRE_RELOAD_SOLO_03_VERIFICATION.md)。可接手集成，首步审源码差异，再实机核对 r85。以下为历史分析，旧分支、待办与未验证状态不代表当前结论。

## 复核 · 2027-01-02 03:24 +08 · astra/fire-reload-solo-b（同名 worktree，b397e05）

已核对 git status 和离线 compileJava（exit 0，40s，只有弃用提示）。原草稿能编译，不等于行为正确。依据 docs/plans/FIRE_GATES_AUDIT.md:21–24、47–58、66，蓝 f1ac94 500 次无掩体、其余就绪者超真射程，667 次恢复甚至未开始搜索；红独存已入射程但没有尾段个人快照。不把枪声稀疏直接归为 band 或射速，不放宽真实枪线与射程。

发现 TeamPhaseDirector.execute 3353–60 会收掉恢复非 mover 的枪，3433 只放无计划者或警告；FireControl.fireSuppression 未共用个人门，FieldReload.busy 与射击互斥混用。下一步分离任务门和换弹，ShortRangeCombat 直接射击先于驻点和方向压制，Planner/Director/Recovery 软选位。旧 8 格判定及 stillForward 已有直接契约断言，只保留为偏好，不把旧接口作物理许可。尚未全量，未提交，适合据此继续，不能直接合并。下文为原分支历史。

分支 astra/fire-reload-solo，.astra-worktrees/fire-reload-solo，基线/当前 b397e05；git status --porcelain=v2 --branch 初始干净。阶段完成：复核两份历史审计与运行入口；未重新开局，未跑构建。草稿仅此文件及 STEPLOG_FIRE_RELOAD_SOLO.md。

docs/plans/FIRE_GATES_AUDIT.md L16–25 指向 docs/astra/visible-r85-1v6-timeout-bdc214.log L4367、4420、4439：红队长曾入射程，蓝最后开火者空匣，硬掩体拒绝换弹。不能推断红当时逐 tick 枪线有效，也不能说存在全队停火令。FIRE_CADENCE_AUDIT.md L5–7 亦不支持降低 ADS 或真实射程门槛。

基线 runtime/FireControl 43–182：普通服务被 authorizeReload 拦截，独立另行请求；保留 startReload / observedReload 和 OPEN 物理栈身份校验，先安排个人短位再请求。GunnerBrain 41–148、TeamPhaseDirector 3283–3451：团队早于 fallback，恢复非 mover、警戒与无指派者可能被无条件收枪。区分逐人独占、合法移动压制与静止直射；ShortRangeCombat、TeamPhasePlanner、RecoveryManeuverPolicy 中距离偏好只给位置排序，保留真实安全门。SquadManager 252–385 在个人前发战略和阶段，需在此按活 roster 切换并使 Encounter 团队状态失效，保留感知、枪态、危险、伤员。

风险：旧测试可能覆盖旧近距偏好，不能改断言；改生产调用而不把偏好当权限。可独立接手：是。第一步查掩体占位与实际路径接口，实现一次尝试的单兵换弹；其后逐人任务、独存、测试、交接。未改地形/屏线算法，未启动客户端。
