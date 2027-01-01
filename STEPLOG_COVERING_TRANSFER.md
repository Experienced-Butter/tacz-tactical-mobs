# 转移火控步骤日志

1. 隔离与 r70 复核。`git status --porcelain=v2 --branch`：干净 astra/covering-transfer，3f1ad639。原始 4853 行日志用 PowerShell 原生正则键值解析，按 event/squad/member/wounded 及 [RUN, END) 分组（系统无 python/node；另一次聚合末尾 Join-String 不受支持，前面配对结果已输出）。225 FIRE 含 3 MONSTER_DEFENCE；红 f171fe 在 402340–403766 单人伤后 140，首发 AREA_POINT 61.31 格、visibleTarget=UNCHECKED。35 定点掩护中蓝 33 红 2，9 行进均蓝 39af2f。蓝 9 个支援窗内红 0 FIRE，蓝并非全无掩护：401976–402086 蓝 050eb6/426ee1 给 39af2f 5+3 发，移动者 5 发；402192–402272 同组 3+3 / 4；末两窗双方 0。红第一条 TEAM_PHASE 在 403216，晚于末窗。日志未逐帧给候选枪的拒绝原因，不将无 FIRE 推作必有射界。下一步查代码、旧契约和可用视觉证据；未改实现、未测试。

2. B 树复核。`git status --porcelain=v2 --branch` 证实 astra/covering-transfer-b / 3f1ad639，起点仅本日志未跟踪。独立按 r70 event=FIRE 分组（PowerShell Group-Object）：伤员 f171fe 140，蓝静止 33/行进 9，红静止 2，其余 41，合计 225；与第 1 步一致。下一步追查火控分派与视觉来源，尚未动代码。
3. 追踪代码。旧 TeamPhaseDirector:2790–2930 仅直射失败后、无正式计划、目标在直射外且有向目标靠近的队友才补射；没有敌方动迹输入。CoverCoordinator:105–114 可区分真实眼点与记忆。旧 WoundedCombat:226–249 允许趴姿持续依报告打，FireControl:565–601 上限 96、仅行进校验弹减；并非无枪线或无 ADS。旧测试锁定远距 envelope 与节奏，保留其契约。下一步接策略。
4. 新增 CoveringFire 实测横移、直射失效补射、双帧同敌眼点动迹判据，复用单队 5/5/16；WoundedReserve 每人 6 发上限，2 发一组，异常成功回执封存。静态改动，尚未接运行时和测试。下一步接入。
5. 接入 TeamPhaseDirector 空闲枪及正式计划中未分配且排除该枪仍达 floor 的备用枪；每队每 4 tick 从视觉报告/视锥和 LOS 取样，优先己方，再反转移。WoundedCombat 自卫与受威胁限额分离，健康枪能接替则不打区域；FireControl 射前射后核同手、枪、容量且减一再记账。未运行，下一步补行为与负例并构建。
6. 复核 ready/still、枪线方块和友军检查，补活动 RUN 非原版路径、无威胁及限额用尽时提前短路。新建 CoveringTransferTest 七例，两枪横移时序与耗弹、对敌视觉/动迹/射程/枪械负例、伤员 1426 tick 持续威胁等。未改旧测试；下一步补伤员接替与枪线可测门、全量离线验证。
7. WoundedReserve.permits 懒检查视觉、威胁、距离、弹药、枪线及健康枪；新增第八例覆盖这些运行门，包括 61.31 格无威胁拒射。下一步跑全量，尚无测试结论。
8. `gradlew.bat test build --offline --console=plain --rerun-tasks` 首轮 exit 0，71 秒，7 项执行，仅弃用警告。查 Perception:31–58 确认 visible 含目标合法、隐身、加载及 LOS；自查发现补扫眼点未回供本队、同焦健康枪刚开火冷却时可能又让伤员补射。下一步修复并复测。
9. 同焦新鲜补扫眼点可填 6 tick 扫描空隙；不写 e.target/瞄准信用。最近确认过的同焦定点枪在 16 tick 内仍须健康、静止、有余弹、枪线安全才算接替。修复伤员无旧方位时真实新鲜眼点未参与朝向，增加第九例。待重新全量验证。
10. 终轮独占 `gradlew.bat test build --offline --console=plain --rerun-tasks`：gradleExit=0，41 秒，7/7 executed；Select-Xml 汇总 176 套件、1076 项（新增 9），失败/错误/跳过均 0。Get-FileHash：`build/libs/tacztactical-0.1.0-alpha.1.jar` 1051430 字节，SHA-256 `94B0B8B87505EB94D8FD5CE74BBDA05A1AC154F2B6C5FB9B7BC08BF2532A7592`。下一步审查再提交。
11. 精确 git add；`git diff --cached -U0` 复查各入口与视觉、floor、枪线、弹减门，只有 5 个运行文件和 1 个新增测试。`git commit` 得 `b0a149e`，424 增 50 删，未动旧测试。下一步交割。
12. 补齐计划和交割，单独提交文档。未实机、未推送；下一轮先合并复建，再按同场景统计双边真实移动期间掩护、反转移、伤员实弹占比、耗弹和 ADS。
