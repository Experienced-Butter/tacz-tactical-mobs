# 停滞期扩大预期掩体/接替射位搜索

## 用户方向与日志依据

“第一轮突击的时候背后的长枪没有掩护，突击完了之后就是楚河汉界。我觉得可以在长时间有敌人但是无交火的时候检查更大范围的掩体并作为预期掩体。”

r52/r53干净超平坦实机都出现：红突击前出/倒下后，后方满弹健康CAPTAIN/RIFLEMAN/MG停在出生区附近长期OUTOFRANGE；各种 `COVER_UNAVAILABLE ... UNREACHABLE`、`OVERWATCH STATIONARY feet=-`、TEAM_RECOVERY DENY后，蓝最后4血/多名步枪留在另一侧，长期无实弹。窄RELIEF（要求全机动组wounded/dead+前出屏障+正式stalled_bound）在r53 `REAR_RELIEF_ADVANCE=0`没有命中。详见 `R52_REAR_STALL_EVIDENCE.md`/`R53_STALEMATE_EVIDENCE.md`与原始trace。

## 实现：一个可撤销的机动支援射位租约

`SupportStation`（每小队最多一个支援枪，不提供任何开火职责/回执）：

- 接触追踪 `Contact`：仅在同队真实新鲜观测目标时计数；指挥官/焦点正常轮换、普通命令重发不重置“静默”，但真发射击数变化或本队受到真实来袭伤害会重置；敌情过期/撤出/暂停即失效。`SILENCE=80 tick`（4秒）持续有真实敌情且无实弹后进入 `STALEMATE`；另 `FOLLOW_SCREEN=8 tick`，仅当有真实健康前出突击/霰弹屏障≥5格、本人从未开火且超射程时启动第一轮突击背后支援。
- 权限：`SupportStation.authority` 非DEFENSIVE节奏，且原 `NoPlanWindow.rotation` 允许，或正式FLANK命令已交付且可启动。它是移动租约，不增加射击权限；目标、瞄准、实弹仍由真实fire owner。
- 人选：`eligible` 仅健康fit/ready/非换弹、余弹≥6、非CLOSE枪的RIFLEMAN或MACHINE_GUNNER；每小队一个；伤员/队长/狙击/霰弹/普通兵不被选中；进入前要求真实在队长指挥范围、已加载、非NoAI、已站稳、非wounded、非prone、非机动角色限制、未处于正式准备/缺席防守/恢复/换弹等待/观察占用等；`TeamPhaseDirector`中仅在无正式计划/当前无正式开火职责的空闲时执行，不借正式值班或CQB退出。
- 扩大搜索 `find`：沿真实已保存敌情方向，在重武器当前射程+搜索半径内采样真实地面候选；FOLLOW_SCREEN半径16、STALEMATE半径30，格点沿轴1/3/6/9 extras与横移0/±2/±4/±7/±10；要求真实ground/dry-connected/安全/hazard cool/占用free/与队长指挥范围内/真实`noCollision`/目标仍在真实有效射程内/真实`LongGunStandoff`边界/LOS lane/原版`createPath`可达且节点安全、完整路径 `limits.permitsPath`。有真实掩体肩部（相邻固体）候选优先降cost4；最多试3条真实路径，受限预算。r51式靠近敌突击的低威胁远目标过伸仍被LongGunStandoff拒绝（有测试）。
- 移动：真实预留 `CoverOccupancy.STATION`（TTL20，每次续约），`GunnerBrain.stop`后 `nav.moveTo(path, RUN speed)`，随后 `GunnerBrain.movement(RUN)`，真实看向报告点；不走WALK空转/不瞬移。到达且已经处于有效射程与真实LOS时释放并交回正常战术；每tick续租检查焦点/命令/枪ID/真实路径/掩体占用/LOS/射程/健康/换弹/边界，失效/到达/超时110tick/重伤/换手即撤销并停原nav、释放station。奔跑中通过`LongGunStandoff`和原RUN持久化约束，不独立换弹/不开枪。
- `CoverOccupancy.STATION`专用释放与TTL，`TeamPhaseDirector`接线：update使用自由与静默/来袭/拒绝证据；detachWounded释放；OpenLine部署时让station先动；execute在个人防御后、长枪前先尝试station；`canPeek`排除已成租约者，避免抢掩体/重复FIRE。

## 验证与限制

隔离工作树测试报告：`SupportStationTest` 8项（r53无healthy screen/无需失能角色；首轮有living screen开火前超距；r52死/退突击可用肩部替代；报告过期/真实射击/受伤重置；墙/未加载/无路径/有限预算；r51两退路对近敌报告拒绝；职责/健康/枪种/命令 veto；station不释放替代移动/CQB退出）。代理运行报告158套件/964项，0失败/错误/跳过，JAR950152字节；主线需重新独立强制构建确认。旧测试未改。

尚未实机；关键是真实接线中常见 `OVERWATCH/STATIONARY` 正式值班是否让 `station.run` 的 `order(m.id)==null` 永不成立，以及 `Contact` 的 `free/refused` 条件/指挥范围/路径在r52/r53几何是否真能触发 `SUPPORT_STATION_RUN` 并真实延续到开火。若实机仍无租约，需优先修真实接线/值班冲突而不是宣称已解决；不能把静态8项测试当实机通过。
