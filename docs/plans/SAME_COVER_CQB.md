# 同掩体僵持：有统筹做有支援 CQB，无统筹直接出击

## r66 证据与根因

`docs/astra/visible-r66-same-cover-stall-bca815.log`：r66 在 tick4471 仍无胜负；红3/蓝3，双方 CAPTAIN 分别在 t1195/t1729 阵亡，之后 `TEAM_DECISION_TRACE status=NOT_RUN reason=NO_COMMANDER`、`TEAM_COMMAND_GAP reason=NO_COMMANDER`、`STRONGPOINT_WAIT=771`、`CQB=0`，FIRE 冻结在红164/蓝47。

终局存活红 ASSAULTER `98c999` 在 `(6.94,56,77.07)`、蓝 ASSAULTER `21e45f` 在 `(7.59,56,80.00)`，位于中央短墙 x7..9,z78 两侧，水平距离约3格（d²≈9.0），双方有弹、fit、ready。旧逻辑有三处缺口：

- `shared()`/`evidence()` 仅接受水平距离≤2格，3格隔墙对侧不会被识别为同掩体冲突；
- `commonObstacle()` 按两脚格±1扫描，脚格 z=77 与 z=80 时循环区间为空，漏掉中间硬墙；
- `CoverConflictDirector.update` 对无队长直接 `command_lost_or_withdraw`；`decide` 也要求存活队长，因而无统筹时没有任何个人出击路径。

## 实现

- 新增 `SameCover`（仅用于移动几何，不生成瞄准点/开火许可）：`nearby`≤3.5格且高度差≤1；`opposite`沿两人连线按墙中面精确采样硬格，区分真隔墙与擦边/相邻；`turningCorner`/`exit`做最多4步BFS（三格宽墙正中两横两绕出），只返回通过真实单格校验的第一步与有限步数，不可回头、不可无限绕圈。
- 新增 `WallSortie` 个人侧出击状态：只在无存活队长且非撤退时启动；仅限健康、有弹、非换弹/空匣/重伤/忙碌/近防冲突的短枪；用真实 `CoverConflictDirector.step`（单格正交干地、可达、占位、无碰撞、不贴脸）和 `CoverCoordinator` 预约，RUN 走完一格（12tick租约、最多4步、退避20tick）；一旦获得真实可见接触/危险/占用变化立即结束并把控制交回原有短枪近战，不写目标/报告/支援回执，不伪造 FIRE/LOS。
- 有统筹路径保持原 `TeamPhasePlanner/decide`：新增 `Contact.oppositeWall`（默认false，旧构造器/旧 `shared/evidence` 阈值不变），只有真实隔墙证据才允许 `closeConflict` 到3.5格；同墙出侧用 `SameCover.exit` 生成可走侧翼候选；`supported`只认真实同扇区、3tick内成功射击；失去支援/无动作计划/无路径时短时退避，不让空计划长期接管全体。
- `SquadManager/GunnerBrain`既有调用顺序使 `conflict.execute` 在个人近战前执行；无统筹本人不占团队紧急标记，其他队员不受影响。

## 验证与边界

- 新增 `SameCoverCqbTest` 10项：r66双向精确坐标识别且旧2格`shared`不扩大；相邻墙/仅距离不算；无统筹双方各自可得单步移动而非开火单；个人授权不可越过撤退/失能；占位或不可达首步否决；不可反向/不无限循环/不冲未破墙；三格宽墙正中需4步真实校验后停；有队长才用真实距离和原规划器且需墙证据；扇区/低弹不能授权FLANK；指派不等于已射击、过期/外扇区回执不算支援。
- 工作树强制离线 `test build --rerun-tasks`：exit 0，**174套件/1056项，0失败/错误/跳过**；JAR 1,036,571字节，SHA-256 `EE2396CE11322135685DD4173238F9E65BBC1F49EAACDF6A3D2C28BC67A17D32`。
- 尚未实机。r67观察：r66同墙两侧是否出现 `CQB_SORTIE`/有限绕角步、获得真实LOS后由原短枪逻辑真实开火；有队长时是否出现 `CQB_PLAN/CQB_CONTACT/CLOSE_FIRE/FLANK` 且只有真实支援射击才放行；是否仍 `NO_COMMANDER` 僵死、是否有人无脑冲墙/穿墙、是否造成新的全队停火。
