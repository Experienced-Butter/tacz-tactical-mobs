# WALK 推进压制交割

## 目标与验收

蓝队三人组等在真实步行推进时，移动枪与静止枪交替提供区域压制。必须是本人实际位移、合法职责、真实目视报告、真实安全射线、可射枪况和实弹消耗；不得把 RUN、静止 WALK、失败或过期报告计作移动火力。

## 已完成

`astra/walking-fire` 基于 `3330fd8`；实现与测试提交 `4914ca8`。`TeamPhaseDirector` 在列队及已配对 NO_PLAN 路径授权，`LeaderlessAdvance` / `TerrainWalker` 维护限时配对步行及短步；`CoveringFire` 共享静止/移动节奏，`FireControl` 校验 TaCZ 结果和同枪型弹耗再记录。新增 `WalkingFireTest`，无旧测试变更。设计、依据和复测步骤见 `docs/plans/WALKING_FIRE.md`。无未提交实现草稿；未推送。

## 真实检查

独占两次 `gradlew.bat test build --offline --console=plain --rerun-tasks` 均 exit 0；最后一次 49s、7 tasks executed。JUnit XML 汇总 164 套件、991 项（新增 7），0 失败 / 0 错误 / 0 跳过。Gradle 9 兼容性和弃用 API 提示未阻塞。`build/libs/tacztactical-0.1.0-alpha.1.jar` SHA-256 `4190A760A1BBCD9FDC915696FBCD7BB8CD2597635EC57708E5779AE0CAF299D8`。

## 剩余工作与第一步

主代理先复核 `git diff 3330fd8..astra/walking-fire`，合入后复跑全量并做 r60 对战。按成功 FIRE 计算 walking=true 比例，重点对齐 `WALKING_FIRE` 的 anchor、位移、弹量前后和 `COVERING_FIRE` 间隔；诊断事件不是第二发。未启动游戏，实机比例、实际节奏和弹道尚未验证。

## 风险和方向

仅补直射范围之外原有覆盖带，要求另一名静止、可用、射线安全的步枪手或机枪手。在拥挤、掩体密集、缺少健康同伴或冷却窗口重叠时机会可能很少；优先检查配对和实际移动窗口。若 TaCZ 在返回后延迟扣弹，当前保守拒记，需实机核实后再考虑延迟确认。不要用全队许可、跳过友军检查或伪造射击回执来提高比例。
