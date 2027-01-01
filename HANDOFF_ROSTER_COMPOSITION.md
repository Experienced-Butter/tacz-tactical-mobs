# 编成交割

2027-01-02 04:19 +08，`astra/roster-composition` / `D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\roster-composition`，`c65f87c` → `3b9242e`（容量、组装、NBT）→ `6519378`（命令、环境生成及状态）。源测已提交，文档本次单独提交，未留代码草稿，未 push。

目标已完成：旧命令/普通遭遇保留 7 上限；新 large、custom 等员 1..12，允许多专家。改动仅 runtime 的 SquadDeployment、EncounterCodec、ArenaComposition（新增）、ArenaDirector、SquadCommands，新增 ArenaCapacityTest 和 ArenaCompositionTest；未改任何旧测试、配置、观战协议、专家战术或其它 worktree。命令及接口见 `docs/plans/ROSTER_COMPOSITION.md`，分阶段证据见同前缀 01/02/03 文件。

`compileJava --offline --console=plain` 与 `test build --offline --console=plain --rerun-tasks` 最终均 exit 0；JUnit 185 套 1152 项全通过。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1110820 字节，SHA-256 `25E7F500B892DD74AD40191A6B883AAD2A4F2F11828EB117FF527DFA94B16ED4`。首次全量中断见 03；未启动游戏。NBT 可还原竞技场队伍，非整局跨重启续战。实体入世、联机、性能及多专家战术效果未验证。

无阻塞，可直接接手。主代理第一步合入含 `6519378` 的分支并重跑回归，再在有效地表执行 `/tacztactical arena start overwatch fire_support custom CAPTAIN,SNIPER:2,RIFLEMAN:9 CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:9` 对照 status 和 trace；后续专家以成员 UUID 协调，复用上述编成入口，不要重写命令或更改旧人数常量。
