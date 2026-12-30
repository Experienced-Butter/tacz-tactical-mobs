# 怪物互斗 / 竞技场 / 战术流派 独立审查记录

- 审查对象：相对提交 `7ad6646`（单兵/玩家遭遇 alpha）新增的 `core.doctrine`、`core.arena`、PvP/竞技场/自然生成运行时重构。
- 审查子代理：`astra-pvp-review`（21 条有内容助手回复、34 次工具调用；最终汇报前因平台 `INVALID_REQUEST` 中断，但审查意见与 4 个测试类已落盘，主代理核对并运行通过）。
- 主代理最终测试：**22 个测试类、129 项 JUnit 5 测试，0 失败/错误/跳过**；真实专用服务器 5 场 5v5 AI 对局完成（见 [VERIFICATION.md](VERIFICATION.md) 第 8 节）。
- 后续需求变更说明：该记录对应当时的“竞技场外部来源伤害严格拦截”规则；之后已按用户新要求改为战斗期间允许环境/第三方/TNT 等非友军伤害并加入危险规避与行为追踪，最新行为/实机结果见 [LIVE_TEST_SESSION.md](LIVE_TEST_SESSION.md) 与 [LIVE_COMBAT_ANALYSIS.md](LIVE_COMBAT_ANALYSIS.md)。

## 审查发现与修复

| 严重度 | 发现 | 触发/影响 | 处理 |
|---|---|---|---|
| P1 | 竞技场 incoming 归因把爆炸/火焰等 attacker 置 null 后，`attacker != null` 才取消外部伤害，导致外部 TNT/火/无主箭/玩家等可以伤害 arena 成员；arena 来源的爆炸对非 arena 目标可能外溢 | 污染比赛、玩家/第三人可干扰或 arena 误伤外部 | `TacticalEvents.incoming` 重构：arena 受害者只接受**倒计时结束后来自锁定 rival 的有效伤害**，其余全部取消；rawOwner arena 且受害者非 arena 的外溢也取消；Post 仍只做非环境伤害记账，不负责权限 |
| P1 | `allowStampedBullet` 在 `firedSquad == victimRival` 但两阵营 faction 相同时仍放行；`allowDirectDamage` 在 `victimRival == null` 时放行任意 arena 敌手 | 损坏/伪造/异常状态可能绕过白名单或误伤，违背友伤契约 | 纯函数收紧：stamped arena 要求 `firedSquad!=null == victimRival` 且 `firedFaction/victimFaction` 非空且不同；direct arena 要求 `victimRival!=null && equals(shooterId)` |
| P1 | 非 arena 小队互射转 `SQUAD` 后若长期失去视野/无队长，原搜索超时只在 `playerMode` 检查，可能永不 patrol 且玩家语义残留 | 普通遭遇卡死、状态不恢复 | 新增 `Encounter.expireSearch(long now)`：非 arena 且已交战/搜索、`now >= searchUntil` 时 `patrol()` 并恢复 PLAYER 模式；`engage` 对非 arena 任何对手刷新搜索窗口（无队长 180 / 有队长 300 tick）；可见/命中的 `engage` 刷新；arena 的 `searchUntil` 保持 0，不使用该超时，仍由 ArenaRules 结算 |
| P2 | 竞技场伤害裁决埋在 Minecraft 事件中不可离线测 | 难对白名单真值表回归 | 抽取包内静态纯函数 `TacticalEvents.allowStampedBullet(...)`、`allowDirectDamage(...)`，incoming 直接调用；独立 `DamageGateTest` 7 项覆盖 |
| P2 | 运行时审查缺少对账号/存档/命令的独立断言 | 旧存档兼容、arena 不计容量/不存档、重复命令树注册等易回归 | 独立 `SquadSaveIsolationTest` 7、`MatchAndRosterBoundaryTest` 8、`CommandGrammarTest` 4；运行时代理另补 `DoctrineRuntimeTest` 12 |
| P2 | `GunnerBrain.preferredRange` 将 double 偏好距离直接赋 int 编译失败（主代理运行审查测试时发现） | 无法编译 | `(int) Math.round((2.0 * profile.preferredRangeBlocks() + advice.preferredRangeBlocks()) / 3.0)`，四舍五入保留融合语义 |

## 审查确认的契约/行为

1. **玩家专有语义门控**：`playerMode()`（`targetKind==PLAYER && !arena`）才运行玩家 logout/login、下界等待、末地/模组维度、玩家参与者/通知/物资结算；`CombatTarget.resolve/candidates` 对 SQUAD 走敌对小队成员，不查询玩家列表；arena 成员 `SQUAD`、参与者集合为空、不写普通 SavedData、不计 `maxActiveGunners`、`retire` 清理后不产生幽灵；旧 `Encounter` 三参构造器/`engage(UUID,long)`/`hit(...)`/字段语义与旧 NBT 默认值保持兼容。
2. **目标锁定与态势**：`oppose` 不因第二个射手的命中反复重置同目标瞄准/命令；目标阵亡时 `CombatTarget.refresh` 按 roster 顺序锁另一个存活敌方；SQUAD 对手的武器知识来自其主手 TaCZ gunId，非玩家主手；`Perception.scan` 对非玩家目标仍使用视锥/视线/分帧，不隔墙获得位置。
3. **流派**：四流派默认权重 4.0/2.0/2.0/1.5，均可配置为 0 禁用；`DoctrineSelection` 固定种子 38,000 次抽样测试比例合理；`DoctrinePlanner` 保留至少一名普通步枪手、特殊位最多一名、人数档位/地形限制且不生成赏金猎人；运行时选令/距离/预瞄等读取 profile，仍保留“识别近战威胁保持距离”的安全融合。
4. **自然生成**：`NaturalEncounterDirector.Clock` 首 tick 初始化不立刻抽；每 interval 全世界只抽一次 `naturalSpawnChance`；无有效玩家、和平、满普通 gunners、arena 活动、玩家 64 格内已有遭遇时跳过；候选点约在玩家 24—36 格外并采样地表/射界，再用五参 `DoctrinePlanner` 与统一部署；失败不残留。该模块在无玩家专用服务器中不执行，**真实玩家周边长期观察未验证**。
5. **竞技场**：真实 RCON 实机 5 场表明生成、倒计时（期间伤害取消）、自动开火/命中/扣血/换弹、双方存活/生命汇总、ArenaRules 结算、`ARENA_RESULT` 日志/命令查询、清理与普通预算隔离均工作。最终构建实机 log 的 line_infantry vs fire_support 为 152 ticks RED_WIN（3 存活/51 血），无 `ERROR/Exception`。

## 仍未验证 / 风险

- **真人客户端**：本轮仍无真人连接；AI 互打真实链路已验证，但真人视角的武器/掩体反馈、狙击第一枪视听预警、伤害与压迫感、队长阵亡通知/后撤物资、掉线/维度切换等没有实机回归。
- **自然生成实机**：只有纯逻辑/配置/命令/代码审查证据；刷新频率、群系/结构/建筑交互、性能与长期稳定性未实测，且当前只按权重与地表/射界，不按生物群系主题；普通敌对怪生成抑制仍未实现。
- **自迭代闭环**：只提供 `ARENA_RESULT` 结构化结果和可配置权重，未内置批量系列赛/自动换边/自动参数搜索/防过拟合评测；外部脚本可读 RCON/日志实现。5 场样本不足以得出平衡结论（line_infantry/assault 双向均 BLUE_WIN，提示需要换边与更多 seed）。
- **视图隔离边界**：`ArenaDirector` 要求已加载 entity-ticking 且足够开阔（约 45×30）的地表；小场地/有障碍会拒绝启动，正式服建议使用固定竞技场/forceload；未做客户端渲染、专用 HUD 或动画。
- **文件/许可**：TaCZ 仍是外部硬依赖，JAR 已确认不含 TaCZ 条目；未来公开分发前需由作者决定项目许可证与枪包兼容范围。
