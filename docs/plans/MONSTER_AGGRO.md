# 普通怪仇恨隔离与个人自卫（NeoForge 21.1.228 / MC 1.21.1）

## 根因与边界

旧的刷怪过滤只管 NATURAL。小队流弹对普通怪本来就可造成伤害，原版受伤报复、同类呼救和僵尸增援却不认识战术成员标记；反方向的 CombatTarget 只识别玩家和对手小队。这里分离目标、生成和伤害三条路径，不新增 Mixin，不修改正式战术目标。

- 服务端 LivingChangeTargetEvent 在 LOWEST 取消普通 Enemy Mob 指向有 SquadManager.MARKER 的 Pillager 的新目标。核对过 21.1.228 字节码：MOB_TARGET 取消时跳过 Mob.target 赋值，BEHAVIOR_TARGET 取消时 StartAttacking 不写记忆；不覆盖原有玩家目标。EntityTickEvent.Pre 在目标选择器运行前只修复当前怪自己指向战术成员的最后攻击者、目标、HURT_BY_ENTITY 和 ATTACK_TARGET，保留合法目标和导航。没有缓存实体、全图查询、远程 UUID 解析或新增的跨世界注册表。
- 僵尸受伤使用 REINFORCEMENT；测试检查实际 Zombie.hurt 字节码中的枚举和 finalizeSpawn 调用。不能只依赖 PositionCheck：在 FinalizeSpawnEvent 同时 setSpawnCancelled(true) 和取消初始化，另处理 PositionCheck.FAIL。blockMonsterReinforcements 默认 true，复用 monsterSpawnSuppressionRadius（三维，默认 48），只查询生成位置附近已加载存活战术成员，独立于自然生成开关、概率和随机数。范围外、蛋、指令以及刷怪笼不在新过滤内。范围内按生成位置而非受击来源抑制，包含玩家触发的增援；范围外即使生成也不能锁定战术成员。
- 未动 incoming、伤害归属和计分。正常遭遇战和竞技场开战后的子弹可伤普通怪，竞技场未开战的保护及同队同阵营免伤保留。

## 自卫

每个 encounter 只有一个临时自卫瞄准者，按槽位每 5 tick 错峰寻找附近目标，连续跟踪只复核同一 UUID；断帧后重新起瞄。无正式目标时在武器上限和 24 格内要求怪向本人水平接近至少 0.02 格/tick，6 格内可静止。已有交战目标时收缩为 6 格，要求本人无近期正式视野、无正在走的路径。伤重、RUN、危险规避、短枪原流程、个人敌队防御、换弹、撤退、暂停和正式计划优先；竞技场只借用无正式计划的空闲成员，不借 OVERWATCH、不提供保底回执。原 waiting/paused 非活跃守卫不主动开火。未发警告的特殊枪手不跳过原警告规则。

候选必须可攻击、存活、未移除、非隐身、非盟友且为 minecraft 命名空间的 Enemy，排除所有 Pillager、凋灵、末影龙和无敌目标；在本人视锥、已加载区块和真实 LOS 后才观察运动。FireControl.visiblePoint 校验墙、队友及射程，并额外检查可能挡线的其他活体。连续瞄准经过真实武器延迟、TaCZ 状态与最终射线复核，以 TaczGunAdapter.shoot 发射，成功才写 FIRE / intent=MONSTER_DEFENCE；不直接扣血、不改小队击发计数和 TEAM_SHOT，不把自卫当 SupportWindow 或 minimumFire。记录成功扣扳机不代表命中。

## 验证

基线 `caf94e9`，移植 `940a3d4` 后在隔离工作树运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`。MonsterDefenseTest 覆盖类与标记、过滤半径/类型、视线/范围、伤重与枪械状态、伤害权限、事件订阅、僵尸增援原版入口、触发与回执隔离。MonsterIsolationBoundaryTest 独立检查受保护方向和射击权限不能互推、双通道目标事件、记忆清理以及两个生成入口的不同拒绝语义。

未启动游戏；离线测试不是活世界验证。主线实机需在困难难度核对流弹后残留仇恨、刷援、原目标保持、运动/遮挡、TaCZ 实际弹耗、伤害与击杀，并混合正式交火复核保底。第三方私有仇恨存储或绕过 NeoForge 事件的 AI 不作保证。

## 独立审计（基线 `840a1f1`）

- 清掉 ATTACK_TARGET 再停导航仍可能遗漏 WALK_TARGET：MoveToTargetSink 能再次使用其中的实体跟踪器。现仅在发现指向战术成员的攻击或受伤引用时检查行走记忆，只擦除直接跟踪战术成员的 EntityTracker，不按坐标推断，不把单独的走路当作敌意。保有合法攻击目标或其他行走记忆时不停导航。核对本地 21.1.228 字节码：hasMemoryValue 调用 checkMemory，后者在记忆表无该键时返回 false；三个 getMemory 均有同槽位保护。
- 自卫入口在扫描前让位于受击恢复和后撤，忽略跨世界或已移除的射手；同一射手同 tick 重入瞄准时不重新选敌或重置计时。6 格外拒绝非有限接近速度。未更改正式计划、射击回执、伤害和生成逻辑；增援仍按生成点到同世界已加载成员的三维距离过滤，与自然生成概率无关。
- 新增 MonsterRetaliationAuditTest：基线上 5 项中 3 项失败（行走记忆、受击/后撤门禁、无穷速度）；另两项检查未注册槽位的调用保护和非增援类型不查询成员。修复后 `gradlew.bat test build --offline --console=plain --rerun-tasks` 返回 0，7 个任务执行，JUnit XML 共 152 套件、929 项，失败/错误/跳过均 0。该次 JAR 920622 字节，SHA-256 `9ADB41D4BF27755667CC765FFA68ED0301BC4860A1AD99071F7E590C30EF3DD3`。
- 上述为策略测试、字节码检查及静态审查，未启动游戏。仍需实机核查同 tick 内绕过目标事件的直接记忆写入、困难难度增援与 TaCZ 子弹散布/穿透及真实伤害；射线放行并非命中或绝不误伤的保证。

## 二次复核（基线 `cd0f074`）

- 实际依赖的 FinalizeSpawnEvent.setSpawnCancelled 委托 Mob.setSpawnCancelled；后者若 isAddedToLevel 为真则抛 UnsupportedOperationException。增援两入口共用的判断现在先跳过迟到、异世界、已移除或坐标非有限的回调，正常待生成实体仍按原规则处理，不追溯删除入世实体。清理仇恨也跳过已移除怪物。
- 新增 MonsterCallbackPolicyTest，直接验证停止追击的必要条件、合法目标与其他走路任务保留、重复回调、生成生命周期、空目标和玩家/动物/战术与非战术 Pillager 的方向边界。它测试生产策略，不模拟完整事件总线。复核未发现需要改动正式交火、TaCZ 击发或伤害规则的证据。
- 在隔离工作树再次执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，退出码 0，7 个任务执行，153 套件、932 项，失败/错误/跳过均 0。JAR 920940 字节，SHA-256 `5FF896C54AD7B0B642F39102F5A77A5AA01C0FFF02CEDFC2D408382611BCEE39`。仍未启动游戏。

## 主线专服 PATROL 崩溃回归

主线反馈基线 `840a1f1` 普通巡逻遭遇僵尸、骷髅和蜘蛛后，MonsterDefense.tick 在计算瞄准延迟时对空的 m.local 调用 primary。该字段是正式对手的武器情报，巡逻和脱战时为空是合法状态，与本人是否持枪无关。现在缺情报采用 CAUTIOUS_MID，仍经过正常 FireControl.delay、射线复核及 TaCZ；不建立虚假对手。未采到本人装备、快照缺失或枪 ID 无效则放弃本次自卫，无 FIRE 或 TEAM_SHOT。MonsterPatrolRegressionTest 直接调用无情报的瞄准策略与未装备的 tick，修复后需主线专服复测。
