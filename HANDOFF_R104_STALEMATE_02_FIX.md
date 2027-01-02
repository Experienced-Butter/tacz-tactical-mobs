# R104 02 修复 · 2027-01-02

`astra/r104-assault-stalemate` / `.astra-worktrees/r104-assault-stalemate`；基线和当前 `bc6e5ea`。目标为无指挥、无接触时让原来无人能接的导航请求有执行者；静态实现完成，以下均为树内未提交草稿，尚未跑测试。

- `src/main/java/com/example/tacztactical/runtime/`：WoundedCombat 只读 LAST_STAND 状态；GunnerBrain 仅给已在最后坚守、仍重伤的成员一条先尝试短步的分支；无 offer、遇敌、拒绝、路径中断同 tick 回原守备。StalemateBreaker 共用 armed 及真实选人/每 tick 复验：常规 available/mobile 与狙击资格不变。无队长且冷场时，非坚守者都是近枪才由健康近枪搜索；全队均已最后坚守才允许非狙伤员借用同一条 WALK。保留受伤、威胁、枪态、接触与视线否决，转头只朝搜索线索。
- 沿用 200t 整队计时、40t 重试、单人轮换、真实地面/路径/预留、抵达复核、Front 与后翼。无新射击接口，无修改观察或收据。`src/test/java/com/example/tacztactical/runtime/LeaderlessSearchTest.java` 新增五例；旧测试不改。
- 已知边界：不能保证地形通行或自然胜负；全伤狙击专属规则未改。可接手：是。下一步第一步在本树执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，通过先提交源码测试，再汇总工件与复测点。
