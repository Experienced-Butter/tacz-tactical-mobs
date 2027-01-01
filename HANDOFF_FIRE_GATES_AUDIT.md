# 开火门控审计交接 · 2027-01-02 +08

- **目标和状态**：解释当前指令、角色与枪态限制；复核 r85 1v6 静默，给出可证伪建议。已交 `docs/plans/FIRE_GATES_AUDIT.md`。`.astra-worktrees/fire-gates-audit`，分支 `astra/fire-gates-audit`，基线与当前 HEAD `33b93774cb630a837e5d6331ac7feb00f21acfdf`，未 commit、未 push。新增报告、本件、01–04 与 STEPLOG，均 Markdown，无其它待交草稿。
- **真实核验**：`git status --porcelain=v2 --branch` 确认初始分支与干净基线；read/grep 核验当前源码。node 不可用，ps1 因执行策略不能启动，未改策略，临时草稿移除。首次命令行聚合变量名大小写碰撞，错误结果弃用。后续用 PowerShell `$ErrorActionPreference='Stop'`、`[IO.File]::ReadLines` + `[regex]::Matches($row,'(\w+)=(\S+)')` 按报告末尾分桶，r85 两窗、成员及 r84 对照运行无错误；52+85、90+54 对账。未启动游戏、未跑测试构建，无新 JAR；不是验证修复。
- **已核**：r85 +1532 已 1v6，+1701 最后一枪；+1998..12000 蓝唯一 PASS 空匣 500 次 NO_HARD_COVER，另外 3 就绪超距、2 重伤，防守 HOLD 与缺员共同挡恢复（667 次 COMMAND_OR_DANGER，0 origins/checks）。红单队长 +1671 已入射程但无后续个人快照；NO_TEAM 不禁自卫。旧局仅分型。证据详见报告和 `HANDOFF_FIRE_GATES_AUDIT_04_R85.md`。
- **边界与第一步**：没有对照实验，不能断言红方阻塞分支、末帧弹数、两名伤员末位或合并回归。可直接交独立后续人员：先查 `TeamPhaseDirector.java:3017–3054,3344–49,3444–46` 和 `FireControl.java:345–364` 的独守取点及 aimSince，另用 4+2 伤员场景拆测防守、名单与空匣装填权限。不动 LOS 和枪械安全门。
