# Goal and acceptance criteria

M3 / task-8，`feat/squad-command-open-reload` 基线 `9f8f0f0`。在真实队级更新、成员行动和 TaCZ 装填链上接入 M1 指挥生命周期及 M2 开阔地换弹，保持旧硬掩体优先、正式最低火力、真实射线和固定发射回执。交付条件是旧 664 项和新增运行时用例通过；真实专服与步态验收属 M4，不在此声称通过。

# Completed changes

- `TeamPhaseDirector`：每个启用的 arena 指挥对象独占一份策略；首次 HOLD 可派真实 SUPPRESS，等固定实发后再按三 tick 节奏轮选低弹者。每 tick 队级快照、同栈与枪态复核，真实启动后同 tick 确认；成员分流、保底排除和有界直线 WALK 实验，解散、异常、计划/焦点/队形或覆盖变化撤销。独立跟踪提前结束后的物理装填和同栈重新武装。
- `FireControl`：复用真实装填、计数、冷却，独立检查预占并封堵本人直射/压制；未修改旧硬掩体门槛。`integration/tacz/TaczGunAdapter` 仅加只读 unlocked 检查额外锁定；未改 TaCZ 产物。`SquadManager` 补成员丢失、停止/撤退及 tick 异常撤销。
- 新增 `OpenReloadRuntimeTest` 11 项、`docs/plans/M3_OPEN_RELOAD_RUNTIME.md`（开关、取证、负例和已知差异）；未改旧测试、策略、配置、资源或存档，未提交/推送。

# Checks and actual results

Temurin 21。首版定向 2 套件 35 项、全量 106 套件 673 项均 exit 0。复审新增爆炸物否决、同枪中断后再武装跟踪、两项边界测试后最终串行执行：

- `gradlew.bat test --tests '*OpenReload*' --offline --console=plain`：exit 0，XML 2 套件 37 项（策略 26，运行时 11），失败/错误/跳过均 0。
- `gradlew.bat test build --offline --console=plain`：exit 0，XML 106 套件 675 项，失败/错误/跳过均 0；`git diff --check` exit 0。仅有弃用、LF→CRLF 提示。
- `build/libs/tacztactical-0.1.0-alpha.1.jar` 738661 bytes，SHA-256 `0A8409AC99CB3F29D6A388A3420A3299813822612EE8A19E3481F6597D8031EE`。`jar tf` 核到策略、适配器、FireControl、SquadManager、TeamPhaseDirector 与 OpenShots。未启动游戏。

# Remaining work and first action

1. 主代理先独立复核工作树（注意两个未跟踪新增文件），串行复验。M4 先按 `docs/plans/open-reload-spike.md` 做同枪物理装填对照，再用专服 JVM 参数 `-Dtacztactical.openReload=true` 跑 arena 静止样本，同时增加 `-Dtacztactical.openReload.walk=true` 才发 WALK 意图；两者默认关闭。
2. 对照 `OPEN_RELOAD_REQUEST/GRANT/TICK/SHOT/END/OBSERVED` 和 `TEAM_ASSIGN/TEAM_SHOT/FIRE/RELOAD_*`，验同枪实增、实际位移、本人零发、射手实发、授权截止及损伤/失去覆盖/队长死亡撤销。检查 TPS。RUN 与持续冲刺不在本实现内，不能从步行推断。
3. 保留无覆盖、全队缺弹、道路或通信边界、旧硬掩体优先等失败样本。按 `docs/plans/M3_OPEN_RELOAD_RUNTIME.md` 解读，实机验证前不推广。

# Constraints and lessons learned

低弹阈值含膛弹，旧规则严格小于三分之一不变；全员可见的旧 HOLD 通常全为 AIMED_FIRE，故实验组首次发布前可能产生正式 SUPPRESS，实际授权仍须后续实发。LAST_SHOT 之后的停顿会使唯一覆盖失效。检查半径为旧干地搜索的 16 格；只放行同层、已知无硬掩体且可安全直行的路线，非平地或搜索不确定均拒绝。真实 TaCZ 物理装填独立于战术撤销，不能把 GRANT、MOVE、WALK 意图或发射回执解释为移动成功、压制生效或命中。仅一位构建写者；本次已结束所有构建。前一 P0Y 的历史见 docs/astra/P0Y_WINDOW_BLOCKERS.md。
