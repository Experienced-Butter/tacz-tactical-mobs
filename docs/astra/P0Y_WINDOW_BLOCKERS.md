# P0Y：23 个空列表集中在同一掩体，不能当成 23 个不同的窗口

基线 `e359322`，分析的是 P0X 服 `live-p0x-window-audit-4058.log`。7576 行，FIGHT 902704，CONTACT +25，红 73ab62、蓝 86b6c8；以下均相对开战计时。+4058 为主代理快照，文件末行 +4175。没有 RESULT，非自然结算。

## 实弹、支援与候选

173 条 TEAM_SHOT 按同队、同人、同 tick、压制标志均有 FIRE SUCCESS 匹配，均 sortie=false。红 b28452 机枪 68 精瞄/77 压制，d97c01 队长 11/8；蓝 2decda 3/0、88ded4 0/6。红机枪 +556 获准并开始非空换弹，+676 完成，5 → 75 发。21 条 DAMAGE 全红源，按受害者与 tick 合 11 组；蓝 c3ad24 +588、2decda +630 死亡，不以分段或时间近似指定击杀射手。L4446 +2069 末枪，至快照静默 1989 tick、至末行 2106 tick。

159 次 REVIEW 中红 28/154、蓝 3/5 为 supported=true。136 个 SKIPPED 中 105 个 NO_HARD_COVER，31 个另有 BURST_LIMIT。47 个实际 OFFER_REJECTED 中 23 个 NO_PEEK，13 个仅 NOT_SINGLE_STEP，8 个 FIRING_POINT|NOT_SINGLE_STEP，2 个 PINNED，1 个 EXIT_ENTITY。后 24 个不能归入空列表。没有 ACCEPTED、FLOOR、EARLY、RELIEF_ARRIVED；不能验证侧探执行。

按队、plan、tick 对齐 REVIEW，另按成员对齐拒绝。23 条 WINDOW 均属红方 HOLD_FIRE，均有支持且对应 NO_PEEK。候选起始快照全部是 M4A1、30 发、OVERWATCH、NOLOS/BLOCK，各该计划内都没有本人 FIRE。支援全是同计划 b28452 的非侧探实弹，前三项 SUPPRESS、其余 AIMED_FIRE。下表按查询顺序；枪龄严格取复核前最近一条已完成 tick 的匹配枪，不取当 tick 后发的枪。推算支援余弹＝计划初始采样减该计划已发数量，不是该 tick 原生枪械快照。

|计划 / 候选|WINDOW 行号|计划年龄|样本年龄|前枪龄|支援余弹|本计划支援总枪|
|---|---|---|---|---|---|---:|
|902952 d97c01|697,710,722,741,751|4,8,12,16,18|5,9,4,2,4|4,4,4,4,2|49,48,47,46,45|12|
|903001 d97c01|839,862,886,913,923|4,8,12,16,18|3,1,5,3,5|4,4,4,4,2|37,36,35,34,33|12|
|903050 d97c01|1005,1025,1037,1053,1063|4,8,12,16,18|4,2,6,4,6|4,4,2,6,2|25,24,23,23,22|9|
|903728 c9425c|2475,2483|16,18|1,1|2,4|58,58|3|
|903875 c9425c|2759,2767|16,18|1,1|2,4|49,49|1|
|904022 c9425c|3043,3060|16,18|1,1|2,4|41,41|2|
|904120 c9425c|3242,3250|16,18|1,1|2,4|34,34|3|

## 能证明的遮挡边界

全部为 SAFE `(9,64,78)`、face `(-1,0)`，左 `(9,64,79)`、右 `(9,64,77)`。d97c01 前两条 SELF_BODY、余下 13 条 TEAM_AREA，两威胁，主点约 `(-18.1122,64.6575,63.9763)`；c9425c 八条 TEAM_AREA，单威胁，主点约 `(-19.9000,64.6575,64.1349)`。这是两组主点 × 两侧固定射线的重复采样，不是 46 个独立方向。不能把威胁表首点等同于实时目标或入选报告。

`CoverTactics.assess` 要求主威胁眼、躯干射线先打到同一相邻柱且威胁在墙前，所有威胁受遮蔽才为 SAFE；此处对应柱 x=8,z=78。`options` 按该 face 切线检查左右一、二格，脚头未知、硬块或不可站不能越过；主眼射线须 CLEAR，其他威胁/身体出现 UNKNOWN 也不能签发。`offer` 关闭趴姿并只接收同高、曼哈顿距离 1 的站姿，`PeekController.corridor` 还复核同一切线方向。沿墙法线、斜向、两格或改换掩体均不是原合同允许而被漏掉的单步出口。`CoverField.candidates` 是另一层找掩体的入口，按距离排序最多检查 96、返回 32 个带障碍分段键的候选；当前 offer 只审核本人的实际脚格，不遍历候选、更不能把同段别的脚格当成本人位置。

`ExposureWindowAudit.inspect` 与生成使用相同的相邻脚格、站姿眼高、主点与 `CoverTactics.ray`。未知格 / 未知射线与 PRIMARY_BLOCKED 分开。`CoverField` 按世界边界、区块、硬实心完整碰撞方块和实时脚下检查取样。46 次结果都表明对应主眼射线在该模型中确实被硬体阻挡，不是弹量或回执不足；旧记录没有阻挡体坐标，无法断定是紧邻墙、远处障碍还是哪一个具体方块，也不能从中判定其他墙角可用或实弹轨迹。

## P0Y 诊断与后续

P0Y: gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain; exit 0; XML suites=103, tests=631, failures=0, errors=0, skipped=0, ExposureWindowEvidenceTest=5. JAR 701174 bytes; classes verified. git diff --check exit 0. No live P0Y run.


只在原空列表且启用追踪时，由 `ExposureWindowEvidence` 包装原审计的 Field 调用；不二次投射，不从审计生成行动。`VoxelRay` 对起终点未知或实心、超出 512 次穿越预算返回 UNKNOWN；对中间格先查 known，再以首个 hard 为 BLOCKED。因此只在最终 PRIMARY_BLOCKED 时输出 `leftBlocker` / `rightBlocker` 的 `x,y,z`，其余为 `-`，避免把出口或主点占用误报为途中遮挡。`coverKey` 是实际掩体分段键，不是阻挡体的分段。左右 finding 保留。

主代理复验按队、计划、tick、成员对齐，按 `coverKey/hide/face/primary` 去重。将首阻挡列与 `hide + face` 及两侧出口前方的列对照；远处阻挡不应被解释为本地墙太长。如果持续集中在同一局部墙段，再调查移动前选择可达、可预约且有一步射点的替代掩体；不允许把第二格出口当单步使用。关注 OFFER_ACCEPTED 后实弹、换弹接班及末枪后静默，不以日志字段充当授权。
