# 多狙击协同 02 | 实现

2027-01-02 +08:00，`.astra-worktrees/multi-sniper`，`astra/multi-sniper`，基线/当前 `4fdbea5`。已实现，未编译、未实机。草稿在 `src/main/java/com/example/tacztactical/runtime/{SniperPositioner,SniperCoordinator}.java`。

- 每次 survey 仅读同 Encounter 的同袍当前位置和未失效、本人持有、未到达的 walk 终点；route.begin 成功才发布。死亡、缺席不占位，重伤、换弹不占未来点。排除同层两步内的近点/共用一步 hide、相互穿身的候选；按对报告点的最小三维夹角打 0–6 分。原位不硬否决，保留原 +8、射线、安全、压力、距离、路径和换位限制。
- 普通换位先动者留 8 tick 间隔；可用射界在伙伴移动/换弹时留守；无射界不等到对方归位，受压不因协同等待。就绪仍先停步瞄准，首个实际成功者先射。同目标成功后跟枪留 6 tick；两人均为末弹时留 16 tick，连续等待封顶 16。服务端顺序处理，失败不占拍，不以“可能开枪”互等。保留原命中、枪态、瞄准计时、FieldReload 门禁，新增 SNIPER_TURN，REPOSITION 追加 peers/sector。
- 无阻塞；不改 GunnerBrain、FireControl、FieldReload，不改队伍目标或读取隐藏敌人。只协调末弹发射时机，不承诺重装周期不重叠；中间路径可能交会，实际射击仍由原 LOS 把关。可直接接手；下一步编译并写新测试。
