# 03 离线验证

2027-01-02 上海｜`.astra-worktrees/sniper-target-fire-b`，`astra/sniper-target-fire-b`，基线 `b4a68a3`，源码/测试 HEAD `893fc16`。本阶段离线验收完成，旧断言未改；未提交部分只有本轮交接文档。

|实际命令|退出码|结果|
|---|---:|---|
|`gradlew.bat compileJava --offline --console=plain`|0|接收草稿，43s|
|`gradlew.bat test --tests '*Sniper*' --tests '*MachineGun*' --tests '*MG*' --offline --console=plain`|1|Windows 展开独立通配符，Gradle 将 HANDOFF_MULTI_SNIPER_01_ANALYSIS.md 当成任务；测试未执行|
|`gradlew.bat test --tests=*Sniper* --tests=*MachineGun* --tests=*MG* --offline --console=plain`|0|改用等号传参，1m06s，含新实现编译|
|`gradlew.bat test build --offline --console=plain --rerun-tasks`|0|1m16s，7/7 tasks executed，随后立即提交四个 Java 文件|

- `build/test-results/test/TEST-*.xml` 各 testsuite 汇总：195 套件、1244 测试，failures/errors/skipped 均 0。新增 `SniperSecondaryFireTest` 8 项，对应旧 194/1236 全量回归。仅有废弃 API / Gradle 未来兼容性提示。
- `build/libs/tacztactical-0.1.0-alpha.1.jar`：1,182,195 字节，SHA-256 `5E206CEEAEE460607C5167A932688C1CA47ABC4FE68475D9B1BC4F50797307F9`。此指纹仅对应本树本次产物。
- 离线使用受控枪态、候选行和 27 tick 观测延时，执行真实分配、个人跟踪、起瞄、授权和 `dispatchSecondary`；到回调返回 END，断言不增加 shots。未模拟 TaCZ SUCCESS、实机视野或伤害。旧错峰测试随全量执行。
- 无离线阻塞，可直接交主线。第一步按 `docs/plans/SNIPER_TARGET_FIRE.md` 集成复验，再做同编成实机对照；未启动游戏，未推送。
