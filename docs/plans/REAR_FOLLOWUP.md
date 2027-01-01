# r52：突击组失能后的后方接替推进

## 实机证据与根因

基线 `5f7430e`，干净超平坦r52原始trace `docs/astra/visible-r52-rear-stall-a4e37e.log`。红ASSAULTER `83ae48` 冲到 `(11.50,72.78)`、成功17发，但tick267已 `WOUNDED_NO_ROUTE`（后余4.05血、17发）；红机动组其余成员随后损失。健康满弹的红CAPTAIN `4cdfa0`、MACHINE_GUNNER `54654f`、RIFLEMAN `d0e262` 长期停在后方 `z≈48–53`，READINESS `fit=true/ready=true/rounds=30/75/30`，但 `OUTOFRANGE` 与 `COVER_UNAVAILABLE ... UNREACHABLE`。

r52中从相对tick949起反复存在正式指令：

`ORDER ... order=FLANK earlier=SUPPRESS tempo=PRESSURE reason=stalled_bound ... deliveryTick...`

它每96 tick重发，但机动组已全部死/重伤。原来的 `NoPlanWindow` 只服务常规r轮换，不承认 PRESSURE `stalled_bound` 的三次真实拒绝；后方长枪因正式STATIONARY/OVERWATCH、失能的机动线和固定30格敌情防线无法获得短程接替许可。结果蓝最后4血步枪 `e72777` 在z107时，红MG直到约tick2647才开火，中间约1894 tick无新增实弹。

## 设计（仅移动接替，不直接给开火权）

- `NoPlanWindow.update`：仅在仍有效的正式指令满足 `PRESSURE + coordinated + advance + order FLANK + reason="stalled_bound"`，当前命令确为该 FLANK 且已交付、可启动，并且全机动组成员均已失能时，才进入可继承窗口。连续3次真实拒绝（RETRY=5）建立窗口；再经过 `2*RETRY` 才允许 `relieving`。正式owner出现、机动恢复、指令变化/consolidation、丢失决策 tick 都撤销；不把未加载/远离指挥的队友当伤亡。
- `TeamPhaseDirector.disabledElement`：要求存在机动成员，且每个机动成员都是已加载/存活/非NoAI的 ASSAULTER/SHOTGUNNER，并已重伤或不再fit；找不到/未加载/仍有健康机动手都返回false。仅供给移动fallback，不改变原恢复/火力门。
- `LeaderlessAdvance.Scope.RELIEF`：只给 `baseGunFree` 的RIFLEMAN/MACHINE_GUNNER或当前必须带队的CAPTAIN，且 issuer身份正确、本人未重伤/未缺失/未在换弹。`RELIEF` 不是 independent：不能独立换弹、不绕过真实枪况/冷却/瞄准/换弹；仍走真实地形、路径、速度、RUN租约原规则。
- `LongGunStandoff.capture(..., true)` 只在接替窗口把已失能但实际前出的己方突击/霰弹手当成物理前方线（仍排除缺失/未加载/死亡）；`reliefLimits` 还要求真实队长、非空屏线、非空敌情报告与正 lead，否则拒绝。r51的安全检查保持；普通健康线不会因受伤孤立点被拉长。
- `reliefGoal`：最后一格必须来自真实 surveyed cell 且在射程/LOS内；可试2格侧向实测退让，仍验证 `validGoal` 与防线约束，不读取隐藏实体、不发明射线。
- 成功接替移动只记 `REAR_RELIEF_ADVANCE`；真实FIRE、TEAM_SHOT、最低火力、保底、SupportWindow、Wounded、普通怪防御都仍由原owner决定。

## 离线验证（代理初稿）

隔离运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，JUnit XML：**157套件 / 956项，0失败/错误/跳过**；新增 `RearFollowupTest` 7项覆盖：只有正式stalled_bound且三拒绝才开窗、身份/命令/恢复/错过决策撤销、三种后方角色在重伤前出屏障后经真实surveyed legs达到各自射程、缺rear/缺报/无屏拒绝、r51两段过伸仍禁、最后一格需要真实可用侧向射线、RELIEF不独立换弹/不借缺弹/冷却/重伤/独存。

尚未实机；测试不等同Minecraft路径/寻路/帧时序。需要在干净场地验证真实出现 `REAR_RELIEF_ADVANCE` 后及时跟进/真实射击，同时复核r51过伸不回退、OpenReload/重伤/独存/普通怪防御不回归。代理创建后被平台 `INVALID_REQUEST` 中断，未完成本文件之外的交割与提交；主线接管文档、提交、强制构建与实机。
