# 重伤后撤压制与无指挥原地死战

## 用户规则

“当队员血量不适合接战的时候，如果有指挥则其被指挥跑步后撤向己方阵地后翼，然后卧姿朝向敌军方向输出（不管是什么武器，哪怕是手枪也输出，至少能提供压制效果）。如果没有指挥则原地根据自身特性死战。”

本改动仅覆盖**存活且重伤**成员，沿用现有 `WithdrawalPolicy.CRITICAL_HEALTH=0.30`（`health<=0.30`）。不把全局`fit`改true：健康成员、正式计划最低火力、SupportWindow/保底、普通射控仍保持原约束。

## 策略与接入

- `core/WoundedPolicy`：纯状态/门槛。`critical`严格存活、>0且≤0.30；`decide`给NORMAL/RETREAT/REAR_SUPPRESS/STRANDED/LAST_STAND；有效指挥下才考虑后撤，到达后翼后REAR_SUPPRESS；无有效指挥立即LAST_STAND（覆盖已接受的后撤）；路线不可达则STRANDED（原地卧倒压制降级，不永久卡退）。`report`只接受20tick内新鲜团队报告；`envelope`对CLOSE武器封顶21并服从角色真实射程；`fire`要求静止/真实READY，后翼/滞留压制要求真实低姿且（本人可见或新鲜报告），原地死战要求本人可见且在角色射程内，RETREAT/NORMAL不射击。
- `runtime/WoundedCombat`：每成员独立server状态。只在存活重伤时接管；退出/恢复普通则停止并清理。接管时取消peek/危险撤离，调用`TeamPhaseDirector.detachWounded`释放长枪无计划腿/暴露/正式职责并结束旧计划边界，`ShortRangeCombat.release`释放短枪腿，清reaction/fallback/relocate/nextMove，不再参与原移动控制。
- 有效指挥：`commander`要求真实加载存活CAPTAIN、角色正确、在指挥范围；竞技场还要求活动且匹配的`squadCommand`，否则视为无有效指挥。后翼点由队长位置、真实已知敌向/阵地后轴及本人侧向分槽产生；深度≥6格时原地为后翼。候选要加载/可到达/与指挥链相连/不和其它伤员占点；真实寻路节点检查加载、危险、液体、碰撞、友军交叉且不能越过远离敌方向；`createPath`后使用**MovementState.RUN**，限制单次最多240tick且40tick无进展/路径变化/不安全/他员占点即释放。RUN途中不射。
- 到达/滞留/无指挥：停止导航，`GunnerBrain.stop`收回步态；不伪造卧姿。`OpenProne.prepare`仍由SquadManager在tick前每tick运行，站定后按现有真实卧姿门槛settle为低姿；`defend`只在该物理姿态`OpenProne.active(p)`为真时把后翼/滞留视为压制，否则降级为可见角色的合法射击（不能假prone）。
- 压制/死战：所有武器类别走真实武器快照；空匣/需拉栓先走`FireControl.serviceWounded`（只真实draw/observe装填，空匣直接真实开始换弹、无战术/掩体免费补弹；保留原`openFeeds`物理观测，不伪造DONE）。装填中等待，完成/拉栓后继续。有弹后调用`fireWoundedSuppression`（真实TaCZ fireSuppression：真实弹耗、冷却、瞄准、额外散布、真实友军/障碍安全射线，重伤允许绕过UNFIT与警告限制但仍检查可射/非冲刺/冷却/载弹）；不能/prone或不可压制时走`fireWoundedRole`角色真实精准/压制路径（原地死战角色特性）。所有成功只来自TaCZ SUCCESS后的原有FIRE日志（新增`wounded=true`字段），不写TEAM_SHOT/最低火力/伤害；压制意图或失败结果不当成功。每tick焦点/真实目标/报告和READY重验。
- 指挥切换：每tick重算有效指挥；`issuer`改变立即stop/清旧后翼目标，再按新状态决定；队长死亡/失效/失联当tick转LAST_STAND并释放路径，原地按角色射击；有效指挥恢复则重新issue后撤。
- 排除健康保底：`TeamPhaseDirector.updatePlan`在计算team/最低火力前跳过`!fit(p)`成员（重伤者不再作为持久有效火力），`detachWounded`结束旧职责；保留openFeeds观测。SquadManager在重伤时跳过hazard.avoid与普通needsDraw抢占，让伤员专用路径接管。未改正式计划/轮换/防穿越/SupportWindow/authority/12人纯策略。

## 验证与限制

隔离树执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL，约1m08s；JUnit XML 148套件、908测试，失败/错误/跳过均0；JAR905765字节，SHA-256 `C1245C2A44B6E88FBD396AB4D01FEE63BB582FFC6E4FA268F76AA1486D9EC13E`。新增`WoundedPolicyTest` 5项：30%临界边界、有效指挥四状态与切回LAST_STAND、20tick报告/CLOSE封顶21、后翼/滞留压制与原地死战真实条件、`FireControl.readyWounded`真实扳机门槛（冲刺/装填/空匣/未瞄准/cooldown/换弹中/武器不一致拒绝）。

主线接续修复了两点：`TeamPhaseDirector.ammo`原private导致`serviceWounded`编译失败，改为包内静态复用同一合法性判断；旧`AssaultOverrunTest`锁定源码原句`if (personal == null && !ShortRangePolicy.shortGun(m.role))`，将wounded例外放到内部条件，原断言未改且行为仍确保伤员不写支援回执。

未启动游戏；纯策略与合成快照测试不等于Minecraft/TaCZ世界内完整时序。需下一局实机核对：重伤者在真实地图上能生成RUN后翼路径、到站后由OpenProne真实降低身位、手枪/霰弹等也出现真实压制FIRE并耗弹/冷却；空匣真实换弹无免费弹；无指挥时路径确实停止原地死战；队长死亡/恢复原子切换；重伤者不从minimumFire/有效支援中消失错误；不读隐藏/过期目标、不穿友军、不伪造FIRE/压制/回执。降级/不可达/追不上后翼的实机比例也需日志量化。

## 首次实机边界（r47）

主线集成 `c8094b7` 后首局，同一 Redstone Ready 超平坦世界：`docs/astra/visible-r47-wounded-897c92.log`，RED_WIN1335红4蓝0；红325发23中、蓝125发17中；红换弹6次、蓝1次；FIRE450、TEAM_SHOT110、OPEN_PRONE91。全局`WOUNDED_RETREAT=6`、`WOUNDED_REAR=4`、`WOUNDED_NO_ROUTE=3`、`WOUNDED_LAST_STAND=3`，真实`FIRE wounded=true result=SUCCESS`共204发（并非选择/尝试计数）：

- 红MG41ffb2：92869`WOUNDED_RETREAT`，positions24.48,87.72→92912到35.45,82.73进入`WOUNDED_REAR`；92935–93489以M249真实`SUPPRESSIVE wounded=true`共92发；93151空匣真实`RELOAD_START`，93303`RELOAD_DONE rounds=75`，之后继续压制，93493阵亡。验证真实RUN后撤/后翼压制/真实弹耗/真实换弹。
- 红步枪5ec6bd：后撤到(-29.45,95.31)后`WOUNDED_REAR`，93443–93509真实M4A1压制17发；93510 issuer变空转`WOUNDED_LAST_STAND`（有效指挥消失，停止后撤）；之后无新射击（该成员随后阵亡/无可射窗口，不能算死战持续输出正例）。
- 红步枪49e20f：后撤到(17.38,77.74)后REAR，93573–93924真实压制65发；蓝霰弹c1fb55：后撤到(15.44,92.30)后REAR，93688–93885真实M1014压制12发。说明不是只有MG/步枪，霰弹也可在重伤后翼真实压制。
- 无指挥死战：红步枪a4684c在93721 `WOUNDED_LAST_STAND issuer=-`后，93735–93922真实AIMED_FIRE18发（按步枪特性）；红MG12b0c4也在93521 LAST_STAND但本局未见其wounded FIRE，可能受真实伤重/空匣/遮挡/死亡限制，不能声称所有LAST_STAND都开火。
- 未通过/待验：红突击b7bc7b、蓝突击f17656、蓝霰弹24da79进入`WOUNDED_NO_ROUTE`后本局没有`wounded=true`实弹即阵亡；手枪/ASSAULTER的重伤压制尚无实机正例，只有纯策略/共享压制路径覆盖。NO_ROUTE可能是真实路径不安全/占点/时间窗短/随后阵亡，需更多局量化，不能把这些列作成功。另`OPEN_PRONE`只是真实卧姿事件，不能单凭数量证明对应每次压制；压制FIRE的`wounded=true/suppress=true`才是成功实弹证据。
- 本局红胜不能全归重伤机制；它证明规则在真实世界能跑通关键正链，但红队胜率、不同武器/降级比例、多人同时重伤吞吐与性能仍需多局复核。
