# 无指挥自主接敌与独立就地换弹：主线集成增量

## 用户根因与行为要求

用户指出：队伍指挥消失后，队员仍被统一指挥时的指令/配合条件限制；实际应解除协同契约、各自为战，不再等待不存在的队友配合。无指挥单兵只依据真实自身状态与敌情：有弹可战则合法接近到自身有效射程/射线后开火；独立前压且找不到硬掩体的空匣士兵应停下就地真实换弹，完成后继续。无免费补弹、假掩体、假团队授权/回执；真实LOS、射程、伤害、弹药、冷却、健康/压制、地形与友军物理安全保留。

## 79d7e81：Astra草稿转为待审查增量

前一个代理在工具错误前留下未提交草稿；主线真实编译后提交其分支并cherry-pick为`79d7e81`。新类`LeaderlessAdvance`只在竞技场、空闲本地恢复、已无captain、仍有真实报告/危险/冷却/fit/ready检查的RIFLEMAN/MACHINE_GUNNER中，允许按波次建立一段真实TerrainWalker前进leg；目标限定真实射程外且只向报告方向缩短距离，进入现有合法直射后释放该leg让既有FireControl接管。`TerrainWalker.owns`按目标对象身份释放，避免误停其它行为的新路径。该段只是有限竞技场长枪自主移动草稿，未实现全体角色/所有团队限制清理。

全新独立Astra `astra-leaderless-contract` 已按更新协议启动并预排两轮真实任务：第一轮审查/修策略并新增纯测试；第二轮独立对抗审查、补边界并收口。其提交与结论交付后由主线复核，不在本文预设结果。

**实测结果**：新代理正常启动并持续工作，第一轮中断前实际提交 `cba250d`（主线集成 `9fbcb30`）：补SNIPER/真实非CLOSE枪械过滤、tick40到期安全重勘而非永久失效、路径所有权丢失安全释放、避险时不误停其它路线，并新增`LeaderlessAdvanceTest` 6项边界。代理随后 `INVALID_REQUEST` 无收尾报告，预排第二轮未见交卷；已按用户要求由主对话立即报告，不声称第二轮完成。主线已审查并独立强制构建：**exit 0，131套件/807项全通过**，最终JAR **841,684字节**，SHA-256 `CC0D597A2D0043C4B6318323E6CBCFA58EA14C472E7D4CD4600BEB8E803A1E96`。以下实机运行状态使用该最终JAR。

## 独立前压无掩体就地真实换弹（主线实现）

- `ShortRangePolicy.independentFieldReload(mode, validGun, empty)`：只有已处于独立`ADVANCE/ENGAGE`的短枪、真实枪状态有效且空匣才允许；TEAM/有指挥未失去支援不绕过旧硬掩体优先。新增正负测试。
- `ShortRangeCombat.tick`：TaCZ `reloadStarted>=0`且独立模式保持时原地停步，不被通用团队换弹门重置为TEAM；空匣独立枪手调用`FireControl.startIndependentFieldReload`，无论启动请求本tick是否被TaCZ接受都保持独立等待真实流程；完成后重新按真实敌情/射程决定前压或开火。
- `FireControl.startIndependentFieldReload`：仅arena、非已在装填；要求真实枪状态有效、容量/弹匣合法、真实已装弹为0、非reloading/bolting/needsBolt/draw冷却、adapter unlocked，再调用现有同一`startReload`→`TaczGunAdapter.requestReload`。TaCZ照常负责弹仓/备弹暂存、装填时长、受击打断/完成与真实增弹；现有`pollReload/observedReload`记录`RELOAD_START/RELOAD_DONE/RELOAD_INTERRUPTED`，并额外记录`INDEPENDENT_FIELD_RELOAD`。不创建cover、不授予OpenReload/团队覆盖/压制/最低火力回执，不改伤害或弹药参数。
- 这解除的是独立单兵对队友覆盖的等待，不是个体避险：原有alive/fit/danger/wait/reaction/reload等前置仍先判；若已重伤/避险则退出独立模式。实际演示仍须可见真实验证，当前只完成离线/编译。

## 本轮真实检查

主线工程目录执行`gradlew.bat test build --offline --console=plain --rerun-tasks`：**exit 0，BUILD SUCCESSFUL 42s；130套件/801项，0失败/错误/跳过**。新增一项独立换弹正负策略测试；现有旧测试断言未改。产物`build/libs/tacztactical-0.1.0-alpha.1.jar` **840,293字节**，SHA-256 `92151E40208128DD1B135435C1F683AB4988F8662DDED371610428AC6CD0E46E`。**新JAR尚未启动客户端/专服，不能声称实机已打通停火或换弹复出；目标仍active。**

恢复可见验证时：先等待新Astra交卷集成；再启动latest专服/可见客户端等用户手动进服，开7人镜像。检查无指挥长枪`LEADER_GUN_ADVANCE/ENGAGE`及实际位置到射程、真实FIRE/AIMED/DAMAGE；独立短枪空匣应出现`INDEPENDENT_FIELD_RELOAD`、`RELOAD_START`、真实等待时长后的`RELOAD_DONE rounds>0`，随后重新出弹；验证无掩体/有指挥未独立仍不绕过旧规则。若再次工具错误，主对话立即向用户报告；子代理按用户修正可继续换合规工具。
