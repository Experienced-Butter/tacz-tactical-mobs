# HANDOFF_LATE_COVER_STALL

## 目标与验收
修复 r72 同墙斜距漏检、有指挥但有/无支援时 CQB 早退与全体停火；保持有统筹→有支援CQB，无统筹/不可支援短枪→受控出击，不伪造视觉/FIRE。

## 已完成与真实验证
- 子代理在完成代码/测试/阶段交接后因平台 INVALID_REQUEST 中断，未补发消息；主线审查后在工作树补齐验证与最终文档。
- 改动：`SameCover.java`（4.5格粗筛+真实近面硬墙、凹入起点、逐步出口）、`CoverConflictDirector.java`（协调判定、24tick墙瞄准窗口、无支援释放给WallSortie、占位续租/换弹/健康/转角门）、`WallSortie.java`（linked/unsupported个人权限与原因）、`TeamSnapshot.java`（oppositeWall距离4.5粗筛，旧shared不变）、新增 `LateCoverStallTest` 7项。旧测试未改。
- 真实验证：隔离工作树 `gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0，**179套件/1098项，0失败/错误/跳过**；JAR 1,058,818字节，SHA-256 `AFCFDBE9AC59398287F4E5C79A60675B2BDC5C81F25C3BA60DF0CD0AC73A3435`。
- 文档：`docs/plans/LATE_COVER_STALL.md`、`STEPLOG_LATE_COVER_STALL.md`、`HANDOFF_LATE_COVER_STALL_01_ANALYSIS.md`、`02_GEOMETRY/COMMAND/TESTS/03_VERIFICATION`。未实机。

## 风险与下一步
- 合入主线后独立强制全量构建，再做干净标准7v7（不要玩家入队）实机：tick~2200后是否自然结束或仍有同墙僵持；检查CQB_PLAN/CQB_END separated频率、CQB_SORTIE/真实LOS/新FIRE、COUNTER_TRANSFER/COVERING、TEAM_RECOVERY NO_ACTIVE_FIRE是否下降，是否出现无脑乱冲、绕圈或全队停火。
- 若仍有早退，先看 `coordinatedWall`/24tick WALL_AIM 与 `supported` 真实回执/同扇区/换弹门；若sortie过多或乱冲，查 only linked/unsupported/recessed/占位/hazard/health门；不要放宽成远距全图或伪造支援。不得修改旧断言或伪造事件。
