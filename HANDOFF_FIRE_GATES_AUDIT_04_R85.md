# 04 逐段归因 | 2027-01-02 +08

`.astra-worktrees/fire-gates-audit` / `astra/fire-gates-audit`，基线及 HEAD 33b9377。静态核验与归档单遍计数完成；仅交接与 STEPLOG 草稿，未提交。03 中提到的分析工具已撤下：node 不在 PATH；ps1 启动被执行策略拒绝，未更改策略。改用 PowerShell 命令行聚合（首版 $M/$m 同名错误已弃用；修正后 ErrorActionPreference=Stop）。未构建或实机。

- `docs/astra/visible-r85-1v6-timeout-bdc214.log`：按 FIGHT 42125 至 RESULT 54125，逐行 `event` 精确匹配、FIRE 分 squad 得 52/85，对账；L4212 +1532 已 1v6。L4290/4345/4367 红独守推进并进入射程；L4376–80 蓝仅 f1ac94 点射，L4420 +1701 末枪，L4422 +1702 计划因 gun_or_health 提前结束。
- +1702..12000 蓝 NO_ACTIVE_FIRE 恢复 2060 次；+1998..12000 子窗，蓝 500 决策、3000 人次，三人 ready 均超距，唯一 PASS 空枪，二人重伤；NO_HARD_COVER 空枪拒换弹 500、COMMAND_OR_DANGER 667（origins/checks 均 0），250 次 fragile_team 防守 HOLD。红 501 次 NO_TEAM 无个人快照；不证明超距、缺弹或禁射。`TeamPhaseDirector.java:775–778,1476–86,3017–54,3344–49,3444–46` 是首查点。
- `docs/astra/visible-r84-hill-captain-e10351.log` 同口径 144 发，L3192 +1299 红 MG 末枪指向最后一名蓝突击，L3197–98 +1301 自然结束。下一步合为中文报告。可接手，最重要边界：红实际 clearShot/aimSince 无持续证据，蓝伤员位置非末帧，不能倒推所有 tick。
