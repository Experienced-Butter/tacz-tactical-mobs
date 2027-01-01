# 01 数据口径 | 2027-01-02 02:51 +08

- `astra/fire-gates-audit` / `tacz-tactical-mobs/.astra-worktrees/fire-gates-audit`，`git status --porcelain=v2 --branch` 确认初始树干净，基线及 HEAD 33b9377。仅调查，不动生产/测试/配置，不跑游戏或构建。本件和 STEPLOG 为未提交草稿。
- 已核 `docs/astra/visible-r85-1v6-timeout-bdc214.log` L1、5、13732、13784–94：7v7，红 bdc214，蓝 13e733，+0=42125 ARENA_FIGHT，+12000=54125 ARENA_RESULT。排除前30及结算后60 tick；FIRE 精确事件对账 52+85，不计 AIM、命中或同名子串。r84 用作自然结束对照；r83/81/76 为历史案例，不混算。
- `TEAM_DECISION_TRACE` 按队 + decisionKey，成员按 slot/member；多值 reasons 按组合计快照，不当作拒绝发数。L13712、13716–22 红 NO_TEAM，蓝三人 ready 但超距，一人 PASS 空匣，两人 HEALTH 未采样；先排查弹药与射界交集，不能以 floor、ADS 或全队失明直接定性。尚未汇总全局，位置/弹量可能非结算时刻。
- 可独立接手：先核 TeamPhase 与实际下发路径；随后查个体开火、恢复与弹药，再以 Node 聚合定界。未提交、无构建实测。
