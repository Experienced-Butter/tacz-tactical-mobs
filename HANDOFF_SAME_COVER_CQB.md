# HANDOFF_SAME_COVER_CQB

## 目标与验收
同掩体僵持时无统筹让受影响的健康短枪直接有限出击获得真实接触，有统筹由原队伍规划做有真实支援的 CQB；不得伪造视觉/开火，不得穿墙或全队永久僵死。

## 已完成与真实结果
- 子代理在完成实现与10项测试、未最终构建时因平台`INVALID_REQUEST`中断；失败会话未补发消息。主线审查草稿后在工作树独立强制构建：`gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0，**174套件/1056项，0失败/错误/跳过**；JAR 1,036,571字节，SHA-256 `EE2396CE11322135685DD4173238F9E65BBC1F49EAACDF6A3D2C28BC67A17D32`。
- 文件：`SameCover.java`（3.5格/高度1、真实墙中面、BFS最多4步）、`WallSortie.java`（无统筹个人单格RUN、真实step/预约/退避/让回近战）、`CoverConflictDirector.java`（同墙证据/无统筹个人路径/有统筹扩展距离与支援校验/退避）、`TeamSnapshot.java`（对侧墙可选证据，旧构造器保持2格）、`SameCoverCqbTest.java`（10项）。旧测试未改。
- 文档：`docs/plans/SAME_COVER_CQB.md`、本交割、步骤日志。未实机。

## 风险与下一步
- 合入最新主线（含玩家入队）后独立全量构建；r67按计划观察 `CQB_SORTIE/CQB_PLAN/CQB_CONTACT/CLOSE_FIRE`、实际绕角与真实开火、双方是否还 `NO_COMMANDER` 停火、是否出现绕圈/穿墙/全队停火回归。
- 若仍无 `CQB_SORTIE`，先查无统筹路径的 `WallSortie.contact/ready/exit`（是否可见近敌优先让回近战、占位/路径/hazard拒绝、BFS已访问/4步上限）；若 `CQB_PLAN` 被拒先查真实支援回执/同扇区/墙证据/退避 `wall_retry`，不要放宽成指派或看见即开火。不得修改旧断言或伪造事件。
