# Forward hold 交割：用户要求立即收口

- 范围：astra/forward-hold，基线 f464e811ef55948fbee5a975fe74d634b98ad800；修独立短枪越过前进掩体，保留正式任务、伤员、自卫、装填及原射程。r62 证据与 r63 观察见 docs/plans/FORWARD_HOLD.md。
- 已写草稿：CoverSide.foothold、CoverFront.available 复用、ForwardHold、ShortRangeCombat 独立推进接入及新增 ForwardHoldTest（8 例）；未改旧断言、未改长枪控制器。分支交割提交以 git log -1 为准，原始 r62 日志只读不入提交。
- 已核验：git status --porcelain=v2 --branch 确认初始工作树干净及基线；定向核验日志 516–529、632–640、744–745 行及代码。收到结束指令时刚写完测试，未运行 Gradle，暂无 exit、套件统计、JAR SHA，不启动游戏、不 push。
- 下一步第一步：在该 worktree 独占运行 `./gradlew.bat test build --offline --console=plain --rerun-tasks`，以编译和测试结果修草稿实现，再核验全量 XML、JAR SHA。不要把未验证草稿直接当成通过的版本。
- 风险：未复核 VoxelRay 跨包可见性与测试枚举、精确路径到站/拥挤、短暂接管后恢复、持续多方向目视的僵局和降级重选、超射程时墙后枪线。r62 是旧版，不能据此评价当前长枪跟进。未实机。
