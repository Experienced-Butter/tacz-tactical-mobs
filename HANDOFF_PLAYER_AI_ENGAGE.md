# 玩家接敌交割

## 目标与验收
活跃竞技场玩家近身可见或造成实际伤害能触发敌队接敌；外部玩家不能继承仇恨或击杀，旧锁失效可回落。不得伪造视线、开火或命中；实机由主会话安排。

## 已完成
独立 worktree `player-ai-engage`，分支 `astra/player-ai-engage`，基线 `170be82`，实现与测试 `899a86f`。仅修改 Encounter、Perception、CombatTarget、TacticalEvents；新增 PlayerAiEngagementTest 9 项。成员命中可打破 AI 锁、近身视认优先于报告早退、20 tick 防抖，资格/边界重验和 AI 回落；新增匿名玩家伤亡事件及按原队重进提醒。未改旧测试、火控、战术功能或依赖。无其他未提交草稿，本文与计划、步骤日志随文档提交。

## 证据
原局蓝方四发瞄准 380df9，非三名红 AI，极可能为玩家；t252 旧目标失效、结算红玩家死亡 1，不能确认死因。t500 的外部干预标记确定该次攻击者已不在队。死亡即时离队，重生仍需在战斗结束前回场重新 join。外部击杀不追加旧队战果。详见 `docs/plans/PLAYER_AI_ENGAGE.md`。

两次独占 `gradlew.bat test build --offline --console=plain --rerun-tasks` 均 exit 0。最终 BUILD SUCCESSFUL in 51s；XML 176 套件/1076 项，失败、错误、跳过全 0。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1046684 字节，SHA-256 `0494536131D84F9AB39E3067DC7A0704602DA4D01CE8B99A5F624FEBCEAC2CFB`。仅弃用提示。

## 剩余与第一步
未启动游戏、未 push。主会话先审实现提交，合入后全量复验。实机先确认玩家仍为红方活跃成员，贴近或命中时看蓝方是否转向并按原有条件还击；比对遮挡、阵亡提示、离队后接近、`/tacztactical arena join red` 重入后再次接敌，复核结算。

## 风险与方向
纯逻辑和适配器测试不证明游戏事件顺序、TaCZ 弹道、屏幕提示可见性或射击手感。近身扫描每观察者每次至多额外检查 4 人；多名玩家同时攻击，稳定期可能延后切换。定位问题先查 ARENA_PLAYER_DAMAGE/DEATH、TARGET、SIGHT、FIRE 与射线，不要直接扩大索敌半径或强制开火。
