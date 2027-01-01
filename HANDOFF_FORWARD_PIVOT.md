# HANDOFF_FORWARD_PIVOT

## 目标与验收
修复 r64 突击夹接近中央掩体但未到站/未发布pivot/再次越墙冲锋。范围仅短枪 ForwardHold、姿态、短枪与队伍动作接线；不改SupportStation或长枪调度。

## 已完成改动与真实结果
- 子代理提交 `85da6a2` 因平台 INVALID_REQUEST 未交卷/未写最终文档；主线审查后 cherry-pick 为 `c94f561`。保留其 `STEPLOG_FORWARD_PIVOT.md` 并追加主线复核步骤。
- 改动：`ForwardHold.java`（update状态机、实际occupied支点、相邻受保护肩位、有限刹车/释放）、`ShortRangeCombat.java`（forwardAssigned、forwardReady、pivot实位与新鲜枪况、提前续持、失败刹车）、`OpenProne.java`（据点期间不趴）、`GunnerBrain.java`（threat不移除forwardHold入口）、`TeamPhaseDirector.java`（SUPPRESS/OVERWATCH续持）、`R64ForwardPivotTest.java`（9项）。
- 主线真实强制构建：`gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0，**171套件/1030项，0失败/错误/跳过**；JAR 1,017,449字节，SHA-256 `104C19F37553ED2F208272278B51807ABDF920182EE6465B682AAA08C815CCE6`。
- 文档：`docs/plans/FORWARD_PIVOT.md`、`STEPLOG_FORWARD_PIVOT.md`。未实机。

## 风险与下一步
- 先重启测试服/客户端跑 r65，核对 `FORWARD_HOLD`、`FORWARD_BRAKE`、`pivot=` 内容、`OPEN_PRONE`消失、实际脚位与死亡点，确认不再越墙。
- 仍需另阶段处理：r64 `SUPPORT_STATION_RUN=20` 中 `RECONTACT=19`、几乎全部 `authority_or_report` 2–6tick结束，`RELAY=0`，长枪未随支点持续伴随。
- 若 r65 仍无 `FORWARD_HOLD`，先查 `forwardReady` 是否因报告陈旧/枪况失败、`ForwardHold.update`初始风险是否满足、`OpenProne`/`TerrainWalker`是否仍打断WALK；不要改旧测试或伪造事件。
