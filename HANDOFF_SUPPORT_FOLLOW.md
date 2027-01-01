# Support follow 交割

## 目标与验收
让已有安全长枪伴随租约跨计划和视觉短断，禁止旧点续射；110 tick 硬上限，保留职责、物理安全和最低火力。实战位移及射击恢复须由主代理在 r66 验证。

## 已完成
`astra/support-follow` 自 `ff28a40`，实现提交 `0becff2`。仅修改 SupportStation 与 TeamPhaseDirector 的站位调度、增加 SupportFollowTest。起租、续行、射权分离；真实换焦不重开时钟；按起步步态处理冷却，断报压枪；区分实际结束原因。未改短枪或旧测试，无未提交代码草稿，未 push。另有文档提交（本交割、步骤日志和计划）。

## 证据
隔离工作树独占 `.\gradlew.bat test build --offline --console=plain --rerun-tasks`，exit 0，1m35s、7/7 任务执行。JUnit XML 172 套、1038 项（原 171/1030 + 新 1/8），失败、错误、跳过均 0。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1020962 字节，SHA-256 `11F44250B1A8AB3B84C3AA54F00EEC84166BA5D351B7B1A9B84233C81FABD5BA`。此摘要只对应分支构建。

## 风险和下一步
未启动游戏。旧日志无法区分每个 invalid 的具体物理原因；单测是时序与几何夹具，不保证实机已离墙。无前出屏线的红 RECONTACT 必须有静止伙伴；本来依赖屏线的路线失去屏线则停。真实接管、伙伴失效、换焦后路径/端点不再合法或实时 floor 缺失仍可短停。

第一步：主代理审查并合入 `astra/support-follow`，与短枪分支集成后重跑全量。再依 `docs/plans/SUPPORT_FOLLOW.md` 的 r66 清单按成员核对净前移、早停原因、断报压枪与真实开火；未验证前不能宣称实战改善。
