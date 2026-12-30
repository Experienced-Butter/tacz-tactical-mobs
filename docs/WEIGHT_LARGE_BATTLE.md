# 大组编制与枪械重量

## 竞技场的编制取舍

`ArenaDirector.start` 先用 `SquadDeployment.roles` 得到受玩家档位约束的两队模板，完成地形评估后，再分别调用 `TacticalRoster.adaptForLargeBattle(template, environment)`。判断依据是**实际编制人数**，不是请求数，也不是战斗中的幸存人数。上限仍是 7 人，不在交战中补员；普通遭遇没有改用这套竞技场编制。

| 实际人数 | CLOSE（近距地形） | OPEN / BROKEN |
| --- | --- | --- |
| ≤5 | 委托原 `adapt`；5 人不强留机枪手 | 委托原 `adapt` |
| 6 | 队长、机枪手、步枪手提供支援，另 3 人近距机动 | 保留队长、机枪手和步枪手，其余按学说及射界调整 |
| 7 | 同样的 3 人支援组，另 4 人近距机动 | 同上；并非一概改成近战编制 |

机枪手的价值在于守住射线、设伏和压制，掩护突击手与霰弹枪手移动。即使在狭窄地形，短暂出现的射界也值得保留一名机枪手，代价是少一个机动或其他专长位置。`StrategicAdvisor` 只把近距角色列入机动组；机枪手留在火力组，正常掩体职责是 `STATION`，不是 `RELAY`，也不承担开路侦察。失去指挥或撤退时仍遵循原有命令有效性和生存规则。

## TaCZ 1.2.0-hotfix2 的数据边界

依据本机已安装版本的公开接口及默认枪包；以下路径均相对 TaCZ 的 `com/tacz/guns/`：

- `resource/pojo/data/gun/GunData.java`：`getWeight()` 是本体重量；`getAimTime()`、`getDrawTime()`、`getSprintTime()` 返回基础时间（秒），不是剩余冷却毫秒。
- `util/AttachmentDataUtils.java`：`getWightWithAttachment(stack, data)` 是此版本的方法原名。它以本体重量为起点，计算专属和通用附件的重量修正。AI 读取实际主手栈，不按角色或枪 ID 查重量表。
- `config/sync/SyncConfig.java` 与 `entity/shooter/LivingEntitySpeedModifier.java`：`WeightSpeedMultiplier` 默认 0.015；`updateSpeedModifier()` 按缓存的重量向移动速度属性添加基础值乘法修正。默认 8 kg 对应约 −12% 基础速度，不能直接当作最终行走速度。配置、其他属性和附件都可能改变效果。模组不写速度属性，也不把这个系数再乘进寻路速度。
- `client/gameplay/LocalPlayerAim.java`：本地玩家开镜参考 `aim_time`，有缓存时采用 `AdsModifier`。这里不模拟客户端进度，不把枪包开镜秒数再完整换算成一轮额外等待。实枪拔枪、冲刺恢复、换弹、射速和弹道仍由 TaCZ 控制。

下表是默认枪包样本及 `WeaponHandling.settleBonusTicks()` 的预期值，**不是运行时查表配置**。

| 枪械 | 基础重量 kg | 基础开镜 s | 额外稳定 tick | 当前用途 |
| --- | ---: | ---: | ---: | --- |
| Glock 17 | 1.0 | 0.16 | 0 | 突击手候选 |
| MP5A5 | 2.5 | 0.18 | 0 | 突击手候选 |
| M4A1 | 3.5 | 0.20 | 1 | 步枪手、队长 |
| M1014 | 3.8 | 0.18 | 1 | 霰弹枪手 |
| RPK | 4.5 | 0.17 | 1 | 已归类，非默认装备 |
| M700 | 6.5 | 0.30 | 3 | 狙击手、赏金猎人 |
| M249 | 8.0 | 0.30 | 4 | 机枪手，当前固定默认枪型 |

## 运行时接线

1. `TaczGunAdapter.snapshot` 在现有 `State` 末尾提供含附件的 `weightKg` 和三个基础时间。来自枪包的负数或非有限提示值按字段归零，不改真实枪械状态。`SquadDeployment.deploy` 在整队实体均加入后采样，恢复的成员由 `GunnerBrain.tick` 在首次移动前补采；`FireControl.service` 在处理换弹、拉栓和射击前刷新。不是每 tick 轮询换枪；外部修改在下次采样时生效。
2. `Encounter.Member.handling()` 返回不写入存档的不可变快照。尚无样本或重量与开镜时间均为零时，额外等待为零。`FireControl.delay` 只在原基准上加一次 0–5 tick：普通 10、谨慎探头 14，谨慎学说在非压制且无预警要求时再加 3；压制 7；需要预警的角色优先取 24。M249 压制是 11 tick，M700 预警是 27 tick。触发前还会复核服务阶段刚刷新的等待值，防止换重枪沿用旧的短窗口。没有改命中模型、伤害、压制强度或连射上限。
3. `PeekController` 在藏身位就按该等待预瞄；达到等待值只是必要条件，仍须姿态匹配、枪械就绪、真实视线及射线安全。11/27 tick 均小于连续未就绪超时 120 tick。`PeekCycle` 出掩体时才开始计时；机枪手仍最多暴露 24 tick / 10 发，狙击手 6 tick / 1 发。
4. 仅 `MACHINE_GUNNER` 且实际重量至少 6 kg 时，`deliberateSupport` 才成立。`GunnerBrain.tacticalMovement` 将常规追踪、转移和撤退的冲刺请求降为步行；有视线时机枪手原本就停稳开火。无接触搜索、必要的小步调整仍允许，避免钉死在出生点。探头出掩体本来就是步行。抢占安全藏身位、暴露后退回、掩体失效疏散及 `HazardSensor` 紧急逃生仍可跑动，不应把每条 `RUN` 都判作突击。

## 验证与限制

离线执行 `./gradlew.bat test build --offline --console=plain`。`LargeBattleWeightRuntimeTest` 用构造的适配器快照和真实运行时对象检验换枪、附件变化、无效数据、重复采样、基准等待、隐蔽预瞄、移动模式，以及四种学说在三种环境下的 6/7 人编制、火力组和掩体职责；另测请求 7 人但档位限制为 5 人的回退。它不启动 `ServerLevel`，不能替代实机验证。

实机验收时启用战术追踪，按世界目录 `tacztactical/tactical-trace.log` 中的 `squad`、`member` 关联事件：

- `STRATEGY_ROSTER` 对照模板与最终角色；`ARENA_START` 两边的 `redRoles` / `blueRoles` 在 6、7 人时应各含一名 `CAPTAIN` 和一名 `MACHINE_GUNNER`。用 5 人 CLOSE 作对照。
- `LOADOUT_HANDLING` 在首次有效采样和枪型或处理参数改变时输出；只消耗弹药不会重复刷。字段为 `weapon`、`weightKg`、`aimSeconds`、`drawSeconds`、`sprintSeconds`、`band`、`settleBonus`、`deliberateSupport`。默认机枪手预期为 `tacz:m249`、`8.00`、`0.30`、`HEAVY`、`4`、`true`（拔枪和冲刺时间以实读为准）。部署采样可能早于 `ARENA_START`。
- 对照 `AIM_WAIT`、`AIM_READY` 的 `delay`、`PEEK_START`、`FIRE` 与 `MOVE_MODE`，检查视线中断、压制掩护、撤退和危险逃生。实际开火可因换弹、冷却和遮挡而更晚。仍需在游戏内验证大组交战、移速体感、换枪及带附件栈的真实读数；枪包替换和同步配置可能改变结果。

本实现仅调用已安装 TaCZ 的公开 API，不复制、分发其源码或枪包资产，不增加前置依赖。

## 实机验收：极密林 7v7（2026-12-30 晚）

- 构建：主代理串行执行 `.\gradlew.bat test build --offline --console=plain`，exitCode 0；**44 个套件、374/374 通过**，0 失败/错误/跳过；JAR **401,799 字节**，SHA-256 `6D504706242699137C7B6DE28B35F2A6B0B8ED41447FB061B449D9CD764B4115`。
- 场地：同一自然密林中心 `(80,74,-48)`，无人工掩体；`TERRAIN_PLAN` 实测 `environment=CLOSE,occlusion=0.837,cover=0.259,blocked=0.135,lane_false`。真实专用服务器 + 真实 NeoForge 客户端旁观，`Dev` 仅作 spectator，不参与 AI 目标。
- 对局：`/tacztactical arena start fire_support assault 4 7`，红 7 人 `fire_support`，蓝 7 人 `assault`。
  - 红模板 `[RIFLEMAN, ASSAULTER, RIFLEMAN, SHOTGUNNER, MACHINE_GUNNER, RIFLEMAN, RIFLEMAN]` → 最终 `[RIFLEMAN, ASSAULTER, CAPTAIN, ASSAULTER, SHOTGUNNER, MACHINE_GUNNER, ASSAULTER]`。
  - 蓝模板原本无 MG：`[RIFLEMAN, ASSAULTER, CAPTAIN, SHOTGUNNER, ASSAULTER, RIFLEMAN, ASSAULTER]` → 最终 `[RIFLEMAN, ASSAULTER, CAPTAIN, SHOTGUNNER, ASSAULTER, MACHINE_GUNNER, ASSAULTER]`。
  - 两队均为 **1 CAPTAIN + 1 MACHINE_GUNNER + 1 RIFLEMAN 支援组 + 4 名近距机动组（3 ASSAULTER + 1 SHOTGUNNER）**，证明 `CLOSE`/无可靠长射界的 7 人队仍保留 MG，而蓝队无 MG 模板也被补入一名。
- 实际枪重（部署阶段各 14 条 `LOADOUT_HANDLING`，后续换弹不刷屏）：两名 MACHINE_GUNNER 均读到 `weapon=tacz:m249 weightKg=8.00 aimSeconds=0.30 drawSeconds=1.00 sprintSeconds=0.25 band=HEAVY settleBonus=4 deliberateSupport=true`；MP5A5 为 2.50 kg/LIGHT/+0，Glock17 1.00 kg/LIGHT/+0，M4A1 3.50 kg/STANDARD/+1，M1014 3.80 kg/STANDARD/+1。不是按角色硬编码的假重量。
- 指挥：全场 **28 条 ORDER**，双方队长首拍为 `CLOSE_BOUNDING/SUPPRESS/close_cover`，随后 `FLANK/close_bound`，循环并在受压/失联时进入 `incoming_hits`/`stalled`/`sweep_contact`。每一条分组均明确 `maneuverRoles=[ASSAULTER, SHOTGUNNER]`，`baseOfFireRoles=[RIFLEMAN, CAPTAIN, MACHINE_GUNNER]`；大组保留 MG 后仍由 CQB 担任机动组，MG 不进入突击/中继。
- 战果：**RED_WIN，773 tick，红 5 人存活/95.5 血，蓝 0 人**；`redShots=33, blueShots=24, redHits=21, blueHits=11`。事件 `FIRE=57`，按实际持枪者/枪型：ASSAULTER+MP5A5 20 发、CAPTAIN+M4A1 15、RIFLEMAN+M4A1 10、**MACHINE_GUNNER+M249 8 发**、SHOTGUNNER+M1014 4。全部为 `movement=WALK`；没有奔跑压制或冲锋射击。
- 机枪手实战行为：蓝方 M249 机枪手 `10f74d` 在约 **17.1 → 14.1 格**距离以 `suppress=true` 分三轮短点射，共 8 次真实成功开火（首轮 FLANK/后续 HOLD，稳定步行/驻守）；其长点射为蓝方近距组提供持续压制窗口。红方机枪手被部署并保持支援组，队伍获胜，本身本轮未产生 FIRE 事件（不把“保留角色”写成“每名都开火”）。
- 其它运行观测：`RELAY=35, CONTACT_SWEEP=28, SUPPORT_STEP=4, TERRAIN_RECOVER=26, TERRAIN_STUCK=0, TERRAIN_WADE=0`，9 次死亡。密林 7v7 仍是移动频繁的短程交火，但大组 MG 真正参与了压制并贡献了可观火力；`PEEK_FIRE=0` 不影响上述实弹与战果。
- 原始 1,693 行事件已归档：[live-large-7v7-weight-trace.log](live-large-7v7-weight-trace.log)。

**限制**：这是单场 7v7、默认枪包、无附件替换的实机样本，不能证明胜率或最终平衡；红方 5 人存活的结果可能受位置/随机影响。默认 `MACHINE_GUNNER` 目前固定选 M249，尚未为 RPK/其他轻机枪设置单独角色或随机装备；枪包若改变重量/时间/附件，运行时读取值会变，但上述档位与追加等待只是启发式战术规则，不是 TaCZ 弹道/后坐/伤害计算的一部分。真实玩家对枪的主观体感（重枪抬举、移速差是否明显）仍待用户手动试玩。

## 追加：十场 7v7 系列实测摘要

之后在同一构建追加 **9 场**（8 密林 CLOSE +2 湖岸 OPEN，连同本页首场共10场），每场正常结算。20/20 支队伍均保留并实装 MACHINE_GUNNER；MG 在 **6 场**产生实弹，合计 **81 / 473 次 FIRE（17.1%）**，全部 FIRE 仍为 WALK。十场红5:蓝5；fire_support 对 assault 两场均由 fire_support 胜，line_infantry 对 overwatch 两场均由 line_infantry 胜，但交叉局红方 assault/fire_support 又分别击败 line_infantry，样本不足以给稳定流派排名。

系列还暴露了比枪重更重要的平衡问题：**6/10 场由整队撤离直接决定胜者**，其中3场撤离方结果时人数与总血都更高；另有一场 OPEN 红方 7 人全活、零损失便因 `breach` 令全队撤退（下令时人数与蓝方相同、己方满7人零损失，完全不是崩溃状态）。这是后续优先修复项，不应把本次胜负全部当作火力/编制优劣。完整逐场表、机枪开火明细、撤离证据与所有原始日志链接见 [LIVE_7V7_SERIES.md](LIVE_7V7_SERIES.md)。
