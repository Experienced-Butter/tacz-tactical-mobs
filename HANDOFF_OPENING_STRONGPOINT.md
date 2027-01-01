# r71 开局据点交割
2027-01-02 +08 · `astra/opening-strongpoint` · `D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\opening-strongpoint` · 基线 e4830ff，生产实现 74d899e；测试及本组交接文档由后续同分支提交收录。未 push。

目标：双方退到后墙且无火力计划时仍可受控接敌，绝不将空地当据点。代码和离线验收完成，未实机。r71 日志第 2200–2206 行显示 WAIT 与 NO_ACTIVE_FIRE、恢复候选被筛空并存。原 begin 判断真实墙距不超过 28，退后数格已无候选，旧逻辑没有接近阶段。

实现：runtime/TeamPhaseDirector 提供仅限真实无火力恢复的队长/焦点窗口；ShortRangeCombat 给未分配短枪受控移动机会，导航成功才报告恢复派遣；ForwardHold 增设 WALK 接近同一真墙、常规范围内安全才 RUN 的入口，保留旧半径、驻守与有限刹车。未增加正式计划的火力回执，未改变长枪开火资格、自然遭遇的查询半径或旧测试。详见 docs/plans/OPENING_STRONGPOINT.md 和 01/02/03 里程碑。测试与文档之外无待交源码草稿。

验证：独占 `.\gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0，178 套件/1091 测试，失败/错误/跳过均 0；新增 R71OpeningStrongpointTest 6 项。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1056787 字节，SHA-256 `6DB3B42C2518F9318188FDF77921F5D7894388D407199D03DDF608FA6DED335B`。

可直接接手：是。下一步第一步：主代理集成并实机复测标准 7v7，核对约 tick 100 接触、WAIT 是否短暂、恢复 TEAM_PHASE/ASSIGN 与真实移动及后续 FIRE/伤害、是否消除满血站桩并自然结束。风险：纯测试不涵盖 TerrainWalker 长距离路径、队长指令时序和动态视线；恢复派遣并不保证长枪立即获得有效射界。未启动游戏，不能据单测判定实机通过。
