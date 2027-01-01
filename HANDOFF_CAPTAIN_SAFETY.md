# 队长安全交割 · 2027-01-02 +08
astra/captain-safety-b · D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/captain-safety-b · 基线 68cfb48，当前实现 a310359，交接另作纯文档提交。历史 01_ANALYSIS、02_SCREEN/WIRING/TESTS 记录旧树草稿；本分支以 01_REVIEW、02_REVIEW、02_BOUNDARIES、03_VERIFICATION 和本文件为准。

目标：解释流派并降低队长抢尖兵的倾向，保留指挥和作战。离线实现与回归完成；未启动游戏，不声称首死率改善。r82 证据见 docs/astra/visible-r82-doctrines-captain-9d9127.log:1470、1553，蓝监视队长 +703 队内首死；未证明同帧绝对前列。四流派共享指挥管线，学说参数与编制不同；原搜索/步枪前出没有相对队友的安全深度。现按突击、线列、火力支援、监视偏好跟在有效前锋后 2、3、4、5 格，检查真实枪线、掩体、路径与 80 格指挥范围；必要时保留原申请和无火力破局。

已提交：runtime/CaptainScreen、GunnerBrain、TeamPhaseDirector，core/team/TeamPhasePlanner，新增 runtime/CaptainScreenTest；无未提交代码。`gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0，181 套件/1125 项全绿，新增 15 项。build/libs/tacztactical-0.1.0-alpha.1.jar 1,079,581 字节，SHA-256 `3C4779861799557E5D42A8E0B922E66D5E5B88FD1E3A1521D68B75C2BB1BD599`。旧断言未改，构建产物不提交，未 push。

可直接接手，无离线阻塞。主代理第一步：对照丘陵分支检查 TeamPhaseDirector.forward/scoreRoute 与 GunnerBrain.search/position，保留丘陵地形合法性、原恢复门、超时和移动所有权；只对合法候选排序，不把屏线塞回 checkedLeg 硬拒。集成后全量重跑、再按 docs/plans/CAPTAIN_SAFETY.md 做自然地形对照。动态路径与站点申请并不保证实际抵达；观察监视/火力支援是否后排指挥且仍开火、突击是否跟进、队长首死及长时间停火/脱节。
