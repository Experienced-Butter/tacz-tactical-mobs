# 短枪权属交接独立审查

审查基线 `fb18606`，含 `661f7a9`，隔离分支 `astra/authority-review`。结论：原 TEAM 空匣自锁在当前策略与正常 tick 顺序下已解除；另有一个有弹换枪反例，本分支已收窄入口。以下为静态路径和离线测试，不是实机录像或战斗回放。

## 首轮发现与修复

短枪角色换成有弹 M4A1 后，旧 `ShortRangeCombat.tick` 只在空匣分支核对 CLOSE。有报告、适战、无支援和计划时，非空步枪可沿角色判定进入独立 ADVANCE / ENGAGE，甚至调用短枪射击路径。现在 `validCloseGun` 对空匣与有弹共用实枪分类和弹匣合法性检查，非 CLOSE（含未识别枪）交回原执行器。已有物理装填仍可等待观察，不凭换枪创建新请求。未改动长枪执行器、支援定义、射线、保弹或 TaCZ 物理服务。

## 交接审查证据（行号按基线）

- `ShortRangeCombat:61–87` 与 `TeamPhaseDirector.update:1317–1321` 的 present 均要求实体存在且存活、名册有该 UUID 且为 CAPTAIN。仅残留 UUID、卸载、死亡、错误角色不能使旧支援或旧计划压过 LOCAL。队长 NoAI 不等于死亡，沿用原契约。撤退、暂停、初遇、重入、OPEN 等优先级未变。
- `currentPlan:181` 单独不是时效校验器。竞技场常规 update 会先 reconcile，缺队长/地图/报告等走 end，已有计划经 `TeamPhaseValidity.check`、`invalid` 与 end（1387–1426）检查租期、名册及执行条件；`execute:2810–2842` 再看中断，只有非紧急、非规避的空职责或 OVERWATCH 才调短枪。未发现需重复建立第二套租期规则的正常路径；跳过 update 或回调在同 tick 改写名册尚无实机证据。
- `support:19–40` 在同一战斗的同一 tick 冻结首个结果，下 tick 重采，且失去队长会短路；同 tick 内换枪、支援者离场或焦点变化仍可能延迟一拍。不是射线、实际压制回执或持续可射证明。
- `authority` 不读旧模式。TEAM 空匣在 LOCAL 无报告时不首发，报告恢复即可停步再请求。非竞技场、伤重、长枪角色或拒绝不能凭空记录开始；`FireControl:93–123` 只在物理接受后登记。`reloadStarted >= 0` 时 LOCAL 可无报告等待，重获 DEFER/SUPPORTED 后不由本地继续申请；旧自主模式的 release 会停旧导航一次并清本地状态，不清物理计时。正式移动等可直接接管而跳过短枪入口，不能把残存模式当执行证据。已是 TEAM 的有支援者仍可走原团队方向射，不等于越权。
- `FireControl:131–154` 独立装填的观察不具备 OPEN 的物品实例校验。同 ID 同规格替换仍可能误记 DONE；这属于物理回执问题，此次只约束短枪战术入口，不声称解决回执归属或验证真实弹量。

## 首轮验证

在本 worktree 运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL，1m25s，7/7 任务执行。JUnit XML 汇总 134 套件、823 用例，失败/错误/跳过均 0。新增 `AuthorityBoundaryTest` 4 例：实枪替换、个人目视 10/11 tick 及无目标、零 tick 已受理后交回重获、拒绝后支援阻断重试。`jar tf build/libs/tacztactical-0.1.0-alpha.1.jar` 确认含 `ShortRangeCombat.class`。有既有弃用提示，未启动游戏。
