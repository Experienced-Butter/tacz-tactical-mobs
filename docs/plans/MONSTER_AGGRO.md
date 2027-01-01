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
