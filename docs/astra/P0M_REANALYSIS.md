# P0M：区分零 tick 异常、无射界和恢复候选耗尽

分析基线 `65fcc11`，P0L 逻辑 `cdc31b6`。同目录两份原始日志用 Node 按行切 `key=value`、去 BOM，按完整 event、队、成员与 tick 统计。以下次数是观测或检查次数，不是独立位置数。**本次没有一次恢复移动获批，不能归因为到达后未开枪；也没有进入绕行图搜索。**

## 1. 异常局不要计入战绩

`live-p0l-invalid-immediate-result.log` 23 行，红 `284989`、蓝 `8f6e46` 各有 7 条 LOADOUT_HANDLING。836358 开始，836388 同 tick 先 FIGHT 再 RESULT（RED_WIN、ticks=0、存活 7:0、生命 168:0、双方枪/命中/换弹 0），836448 STOP。无 CONTACT、FIRE、DAMAGE、DEATH 或恢复事件。配装记录并不证明判定时 14 个实体都可查询。ArenaDirector.tick 进入 fighting 后同 tick 调 evaluate，快照依赖 level.getEntity 和活体检查；这条路径允许首帧即结算，但日志不能区分生成、卸载、成员清理或其它原因。不可据此认定战斗击杀或 P0L 回归。应另案在冷启动首局和紧接重开局记录两队名册、实体可查询/存活/移除状态、区块与判定前后快照，不应直接篡改胜负或虚增生者。

## 2. 重试局火力与伤害

`live-p0l-retry-4195.log` 7236 行，红 `a6582f` assault、蓝 `9c16c5` fire_support。两局同中心、出生锚点和间距 48.55，但不是相同初始状态的对照试验。836846 FIGHT，836878 CONTACT（红先见蓝）为 +0。末条 841270 即 +4392 / 开战后 4424 tick；文件名与外部 ONGOING 状态采样并非末行时间。未见 RESULT 或 STOP；主代理报告手动结束，采样存活 7:7，生命 159/168:168/168，命中 0:1，换弹 0:0。

- 红 0 枪；蓝仅 0 号步枪手 `ac8260` 使用 `tacz:m4a1`，L304…1094（+138…492）共 30 条 FIRE SUCCESS，每条紧随同 tick 同成员 TEAM_SHOT，8 压制、22 精瞄（16 SHOT、6 LAST_SHOT）。不累加累计 shots；末枪后仍记录 3900 tick。正式阶段/准备签发/HOLD 复核红 0/0/0、蓝 9/2/156。普通 TEAM_MOVE_START 2 条不是恢复签发。
- L871–872（+388）仅有两条 DAMAGE，均为 RIVAL / tacz.bullet / PROJECTILE，来源蓝队，同 tick 同受害者红 `0f4f34`，7.20 + 1.80 = 9，生命 16.80 → 15.00；按来源队、受害者和 tick 合为一组，与外部计数一致。DEATH 0。无触发 ID，分组不是可普遍等同于 confirmedHits 的规则。

## 3. 晚期的枪和焦点

以 +2000 至末条为晚期。TEAM_DECISION_TRACE 红 120 次、蓝 119 次，全部 NO_ACTIVE_FIRE，activeFireCount=0；红持续瞄向 `ac8260`，ready/live 7/7；蓝持续瞄向 `0f4f34`，6/6。TEAM_MEMBER_READINESS 总计 2982 行，晚期红每人 120 行、蓝每人 119 行。下列 direct/area 组合在各人全部观测（红各 216、蓝各 210）中也一致，不代表连续每 tick 都做了实弹射线采样。

|队|成员与枪（省略 tacz:）|direct / area|晚期状态|
|---|---|---|---|
|红|d8f93b、0b2d1d m4a1；861471 m249|NOLOS / BLOCK|live，无硬掩体|
|红|a846f8、4ce1cf、0f4f34 glock_17；fb7fd5 m1014|OUTOFRANGE / OUTOFRANGE|live，无硬掩体|
|蓝|ac8260 m4a1|PASS / PASS|0/30，EMPTY、CANNOT_FIRE，无硬掩体，全局 195 次空枪恢复换弹拒绝均为本人 NO_HARD_COVER|
|蓝|d9d781 m249|NOLOS / BLOCK|live，有硬掩体|
|蓝|51aaea、f00217 m4a1；33ecc9 glock_17；4edf53 hk_mp5a5；7630c5 m1014|OUTOFRANGE / OUTOFRANGE|live，仅 51aaea 有硬掩体|

蓝唯一 PASS 的枪已空，不能因有通道而视为可射手；红方三个能覆盖当前距离的成员被遮挡。不是全队无弹，也不能把未瞄准独立判为主因。相比 P0K 的 160 枪，仅凭单局不能归因于随机配枪、站位、目标选择或补搜改动。

## 4. 恢复漏斗

TEAM_RECOVERY 红 853 次、蓝 782 次均 NO_ACTIVE_FIRE。双方 TEAM_RECOVERY_MOVE_GRANT / ARRIVED / END 全 0；DENY 共 545 条，逐条核对 `badLeg = badFixed + badIncomplete + badInterior` 及候选对账无差异。

- 红 L302…7220（+137…4382）284 次 DENY，267 NO_SAFE_LEG、17 FILTERED_CANDIDATES。起点 protected/exposed/unsafe = 0/1986/2，入围 1896 人次，故全是 EXPOSED → SEEK_COVER，ETA 上限 32。19419 个候选次全部 etaReject：**其中** 19152 次直线下界拒绝，267 次通过初筛但实路超时（pathEtaReject），不是另加 267。后者全未进 sparePool；依代码在非同格、同高、有效坐标前提下，连经起格中心的八向绕行下界都超时。没有实测 ETA 差值，不能判断只差一 tick。
- 蓝 L792…7224（+356…4384）261 次 NO_SAFE_LEG，入围 1566 人次。14094 候选次 = 522 same + 1305 rangeReject + 1305 noProgress + 5742 etaReject + 4176 heightReject + 1044 checks；每次 4 检查均 badFixed。固定拒绝包括端点条件、身体占格、起终节点或路线近威胁；不能从旧记录推断全是某一原因。高度初筛不能重复归入 badFixed。两队 reachable、badInterior、badIncomplete、sparePool、retryInterior、retryEta、detourChecks、extendedChecks、低弹压制三字段均为 0。P0L 新字段确有输出，但不证明补搜已执行或无效，更不是 graph miss。

## 5. P0M 变更及复验

**确定性代码边界，不是声称重现了本局的 1044 次拒绝。** 原流程在预约与高度过滤后直接给长途候选编号；即使某终点正站着未预约该格的队友，也会先占掉每人每轮仅两次的长途检查，然后才在 checkedLeg 被拒。两个这样的近序候选可把两个可检查候选都延到下一轮。P0M 用当前已加载队员的精确 Foot 快照，先排除自身同格，再在预约、高度初筛后排除队友脚格，余下长途候选连续编号。相邻格不被扩大禁用，下一轮重新采样，不跨轮保留占用。现有 checkedLeg 的安全、预约、同高、碰撞、队友实占与全部路径复查仍在；不会仅靠快照签发。普通候选也免去此类必败复查。每人长途上限 2、每队绕行上限 3、原 ETA、火力/视线/暴露、硬掩体、换弹、近战和保底规则不变。

新增字段出现在 GRANT 和 DENY 同一行，不新增逐候选日志。均为当轮汇总：

- `allyReject` 是前置身体占格，和预约 `occupied`、本人 `same`、后置 `badFixed` 互斥。全被预筛时 NO_SAFE_LEG 可以变成 FILTERED_CANDIDATES。DENY 对账：`candidates = same + avoided + rangeReject + noProgress + straightEtaReject + occupied + heightReject + allyReject + extendedSkipped + checks`。
- `fixedReasons` 为 `原因:次数|…`，缺失样本记 `-`；只计被检查默认路径的第一个固定失败，和为 `badFixed`。依次辨别 COVER（含不可行走或非 SAFE）、RESERVATION、HEIGHT、COLLISION、ALLY、START_NODE/END_NODE（按节点位置归类）、THREAT（任一节点靠近威胁）。不是所有可能失败原因的并集，不混入绕行复核。`checks = badLeg + pathEtaReject + reachable`。
- `straightEtaReject` 为直线初筛，DENY 上 `etaReject = straightEtaReject + pathEtaReject`。`closestPathEta` 为默认实路最小超时差样本 `slot:purpose:实测ETA:上限`，同差保留首条，没有有效超时记 `-`；不计算为可走路线。`spareBoundReject = badInterior + pathEtaReject - sparePool` 仅统计未通过补搜前置条件的可替换故障，不是图失败。

下一步：主代理独占实机对比多局，先区分 allyReject 与后置 fixedReasons，再查 closestPathEta 和 spareBoundReject；若全是同格队友，查拥挤与独立可达掩体供给，若是碰撞或节点拒绝则按对应原版条件取证。另查空枪手是否存在安全的去硬掩体路径，不能凭 PASS 赋予移动或换弹资格。按 GRANT→ARRIVED/END→本人实际 FIRE 和静默长度衡量效果，记录每 tick 开销。此局 extendedChecks=0，不证明修复会改变本局交火，亦未解决冷启动判负。

在工作区用工程 wrapper `-p tacz-tactical-mobs` 串行执行 `test --tests '*Recovery*' --offline --console=plain`（exit 0，18s，XML 13 套件 52 项）及 `test build --offline --console=plain`（exit 0，14s，XML 93 套件 573 项），均 0 失败/错误/跳过。新增 RecoveryProbePoolTest 5 项覆盖占位不挤占名额、快照与边界、轮换、固定拒因守恒和 ETA 样本。构建有弃用警告。产物 `build/libs/tacztactical-0.1.0-alpha.1.jar` 673410 字节，已核包含 RecoveryProbeAudit、RecoverySearchWindow$Pool 和 TeamPhaseDirector。未运行游戏，未提交；纯 Java 测试不验证真实原版路径或实机日志。
