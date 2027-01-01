# 多狙击协同 02 | 测试

2027-01-02 +08:00，`.astra-worktrees/multi-sniper`，`astra/multi-sniper`，基线/当前 `4fdbea5`。初版 `gradlew.bat compileJava --offline --console=plain` exit 0（BUILD SUCCESSFUL，1m05s，有弃用提示）。未启动游戏。

新草稿 `src/test/java/com/example/tacztactical/runtime/MultiSniperTest.java` 12 项：现位与目标格、共用退路、双向挡线和垂直错开、二/三人射角、有效射位留守与盲区有限错峰、伤员与重装释放路线、成功和失败回执、同目标跟枪、末弹、等待封顶、死亡缺席空匣无射界、同 UUID 跨局与单人回归。旧测试未动。复核将失能快照转换抽为 Peer.observed 供生产和测试共用，等待封顶时清除本轮等待。

风险：仅策略与真实 Encounter 成员级单测，未模拟 Minecraft 寻路/枪械实机。未提交文件见 02 协同实现及本测试。无阻塞，适合直接接手。下一步：暂存白名单源码测试，执行全量离线重跑（含最终编译）；全绿立即提交。
