# 02 狙击次级目标授权与续瞄

2027-01-02 上海｜`.astra-worktrees/sniper-target-fire-b`，`astra/sniper-target-fire-b`，基线/阶段 HEAD `b4a68a3`。01 为原树历史；B 树接收三份未提交源码草稿。接收时 `gradlew.bat compileJava --offline --console=plain` 退出 0（43 秒）；以下收口改动尚待定向及全量测试。

- 目标：不借普通 watch 许可，也不借主目标的观测或瞄准。主线提供的 `docs/astra/visible-r100-12v12-allfixes-5c3a80.log` 统计有 1 次个人实射（79360b，M700，27 tick），与 01 的 r99 共同说明旧路径并非不可达，问题是连续窗口。
- `runtime/SniperTargeting.java`：`free` 只放开普通 watch / recovery 依赖，保留竞技场、反应/危险、占用/火力职责、伤病压制、实枪与警告门。采样仍从真实候选复验视锥、可见度、环境射程及友军/方块安全体点；不借 `clearShot`。搭档暂不可用时，只有上 tick 已起瞄且本 tick 同线复验的本人可续瞄至瞄龄 40。搭档恢复时若等覆盖且不丢主目标则保留原瞄准，避免重新按 UUID 抢位；无可用副线仍回退。
- `runtime/SniperPositioner.java`：同一目标本人断帧也 lower；每次通过 `closeSight` 刷新个人点和速度，`raised` 只在未起瞄时开户，`m.aimSince` 留空，原 volley 不改。`PersonalThreat.owns` 核对连续 UUID、当 tick 与瞄龄，不需要 `mayDefend`。
- `runtime/FireControl.java`：分派复验本 tick 分配、非队友/非团队目标、独立瞄龄与冷却，再检查存活搭档和敌方候选。按原 `fire(..., personal)` 处理枪态、延时、ADS、可见体点、散布前后枪线及 TaCZ。没有新增收据、伪造 SUCCESS 或更新团队目标；普通防务和 MG 未改。
- 本阶段仅以上三处源码及交接草稿未提交；下一步第一件事是新增独立回归类，验证到真实 dispatch 回调、拒绝门和状态隔离。可据此直接接手。测试不等于实机耗弹/伤害；实机留主线。
