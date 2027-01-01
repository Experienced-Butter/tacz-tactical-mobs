# 03 验证 · 2027-01-02 +08 · 离线通过，未实机

`astra/fire-reload-solo-c`，`.astra-worktrees/fire-reload-solo-c`，`b397e05` → 源码与测试 `045cdeb`。目标：复验两例旧回归、保留所有旧断言、全量重跑并核对产物。未提交构建产物。

## 实际命令及结果（在此工作树串行执行）

1. `gradlew.bat compileJava --offline --console=plain` → exit 0，45 s。
2. `gradlew.bat test --offline --console=plain --tests com.example.tacztactical.core.team.TeamPhasePlannerTest --tests com.example.tacztactical.runtime.TeamPhaseRuntimeTest --tests com.example.tacztactical.runtime.FireReloadSoloTest` → exit 0，58 s。此时新增套件含 10 项。
3. 调整盲换位收益、补恢复路线边界后，`gradlew.bat test build --offline --console=plain --rerun-tasks` → exit 0，83 s，7/7 tasks executed。仅有弃用提示。
4. 用 `Select-Xml -Path build/test-results/test/TEST-*.xml -XPath /testsuite` 逐套件汇总：183 套件、1143 项，failures=0、errors=0、skipped=0。TeamPhasePlannerTest 12、TeamPhaseRuntimeTest 9、FireReloadSoloTest 11；去掉新增套件为 182 套件、1132 项。
5. `Get-FileHash -Algorithm SHA256`：`build/libs/tacztactical-0.1.0-alpha.1.jar`，1099580 字节，`F15EE12BCCA1B8198451D6D671269C025BC361361538CD8F808A85973B04BDEB`。哈希仅标识本次构建。

## 失败修复及边界

早期全量曾在 `advanceRequiresAnOutsideUnpinnedLineAndUsefulHardCover`、`ageAndNominalOpportunityDoNotInventStalemateOrSuppressionEffect` 把已有瞄准线且没有合算新窗口的队员派去推进。现有射线无新窗口时，TeamPhasePlanner 比较守位与盲移收益，收益不正则不为该人发起前进；失去枪线或有 reliefWindow 可继续竞争，仍须满足掩护、火力下限、配额、危险和可达条件。没有把 ideal 设为普遍禁越线。两例在最终全量均通过。

无待提交源码。可由主代理直接接手：先审 `git diff b397e05..045cdeb -- src`，集成后重跑第 3 条，再按最终交接做实机。没有启动游戏；停步判定不等于 41.97 格实际扣弹，路径筛选不等于实体到达，亦未测 TaCZ 换弹耗时、持续多 tick 租约与短枪节奏。
